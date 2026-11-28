//! Internal host-side session state. Wire payload schema and real link evidence
//! are separate gates; this typed state machine does not authenticate a peer.

use crate::policy::AudioConfig;

const HANDSHAKE_MS: u64 = 3_000;
const APPROVAL_MS: u64 = 60_000;

#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub enum State {
    AwaitHello,
    Authorizing,
    Negotiating,
    Ready,
    Starting,
    Streaming,
    Stopping,
    Closed,
}

#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub enum Error {
    Insecure,
    Unexpected,
    Deadline,
    Denied,
    Config,
    Epoch,
    Overflow,
}

pub struct HostSession {
    state: State,
    deadline: Option<u64>,
    local_approved: bool,
    phone_approved: bool,
    config: Option<AudioConfig>,
    pending_config: Option<AudioConfig>,
    pending_bitrate: Option<u16>,
    epoch: u32,
    seq: u32,
    timestamp: u64,
}

impl HostSession {
    /// Caller must obtain actual link authentication, encryption, bond and
    /// first-use identity proof. A false result never creates a session.
    pub fn new(verified_link: bool, now_ms: u64) -> Result<Self, Error> {
        if !verified_link {
            return Err(Error::Insecure);
        }
        Ok(Self {
            state: State::AwaitHello,
            deadline: Some(now_ms.saturating_add(HANDSHAKE_MS)),
            local_approved: false,
            phone_approved: false,
            config: None,
            pending_config: None,
            pending_bitrate: None,
            epoch: 0,
            seq: 0,
            timestamp: 0,
        })
    }

    pub fn state(&self) -> State {
        self.state
    }

    pub fn close(&mut self) {
        self.state = State::Closed;
        self.deadline = None;
        self.local_approved = false;
        self.phone_approved = false;
        self.config = None;
        self.pending_config = None;
        self.pending_bitrate = None;
    }

    fn fail<T>(&mut self, error: Error) -> Result<T, Error> {
        self.close();
        Err(error)
    }

    pub fn tick(&mut self, now_ms: u64) -> Result<(), Error> {
        if self.deadline.is_some_and(|deadline| now_ms >= deadline) {
            return self.fail(Error::Deadline);
        }
        if self.state == State::Closed {
            return Err(Error::Unexpected);
        }
        Ok(())
    }

    fn require(&mut self, state: State, now_ms: u64) -> Result<(), Error> {
        self.tick(now_ms)?;
        if self.state != state {
            return self.fail(Error::Unexpected);
        }
        Ok(())
    }

    /// Called only after strict HELLO validation (phone role, version,
    /// capability, nonce and bounded name). No approval from display name.
    pub fn hello(&mut self, compatible_phone: bool, now_ms: u64) -> Result<(), Error> {
        self.require(State::AwaitHello, now_ms)?;
        if !compatible_phone {
            return self.fail(Error::Unexpected);
        }
        self.state = State::Authorizing;
        self.deadline = Some(now_ms.saturating_add(APPROVAL_MS));
        Ok(())
    }

    pub fn approve(&mut self, local: bool, approved: bool, now_ms: u64) -> Result<(), Error> {
        self.require(State::Authorizing, now_ms)?;
        if !approved {
            return self.fail(Error::Denied);
        }
        if local {
            self.local_approved = true;
        } else {
            self.phone_approved = true;
        }
        if self.local_approved && self.phone_approved {
            self.state = State::Ready;
            self.deadline = None;
        }
        Ok(())
    }

    pub fn select(&mut self, config: AudioConfig, now_ms: u64) -> Result<(), Error> {
        self.require(State::Ready, now_ms)?;
        if !config.valid() {
            return Err(Error::Config);
        }
        self.pending_config = Some(config);
        self.state = State::Negotiating;
        self.deadline = Some(now_ms.saturating_add(HANDSHAKE_MS));
        Ok(())
    }

    /// Accepted config must exactly match the outstanding selection.
    pub fn select_ack(
        &mut self,
        accepted_config: Option<AudioConfig>,
        now_ms: u64,
    ) -> Result<(), Error> {
        self.require(State::Negotiating, now_ms)?;
        let pending = self.pending_config.take();
        if accepted_config.is_some() && accepted_config != pending {
            return self.fail(Error::Config);
        }
        if let Some(config) = accepted_config {
            self.config = Some(config);
        }
        self.state = State::Ready;
        self.deadline = None;
        Ok(())
    }

    pub fn start(&mut self, now_ms: u64) -> Result<u32, Error> {
        self.require(State::Ready, now_ms)?;
        if self.config.is_none() {
            return Err(Error::Config);
        }
        let Some(epoch) = self.epoch.checked_add(1) else {
            return self.fail(Error::Overflow);
        };
        self.epoch = epoch;
        self.seq = 0;
        self.timestamp = 0;
        self.state = State::Starting;
        self.deadline = Some(now_ms.saturating_add(HANDSHAKE_MS));
        Ok(epoch)
    }

    pub fn start_ack(&mut self, epoch: u32, accepted: bool, now_ms: u64) -> Result<(), Error> {
        self.require(State::Starting, now_ms)?;
        if epoch != self.epoch {
            return self.fail(Error::Epoch);
        }
        self.state = if accepted {
            State::Streaming
        } else {
            State::Ready
        };
        self.deadline = None;
        Ok(())
    }

    /// Reserve media sequence/timestamp at frame assembly (also for frames
    /// deliberately dropped before writing). Caller associates epoch locally.
    pub fn next_audio(&mut self, now_ms: u64) -> Result<(u32, u32, u64), Error> {
        self.require(State::Streaming, now_ms)?;
        let config = self.config.ok_or(Error::Config)?;
        let result = (self.epoch, self.seq, self.timestamp);
        let Some(timestamp) = self
            .timestamp
            .checked_add(config.samples_per_channel() as u64)
        else {
            return self.fail(Error::Overflow);
        };
        self.timestamp = timestamp;
        self.seq = self.seq.wrapping_add(1);
        Ok(result)
    }

    pub fn set_bitrate(&mut self, bitrate_kbps: u16, now_ms: u64) -> Result<(), Error> {
        self.require(State::Streaming, now_ms)?;
        if !(32..=256).contains(&bitrate_kbps) || self.pending_bitrate.is_some() {
            return Err(Error::Config);
        }
        self.pending_bitrate = Some(bitrate_kbps);
        self.deadline = Some(now_ms.saturating_add(HANDSHAKE_MS));
        Ok(())
    }

    pub fn bitrate_ack(
        &mut self,
        epoch: u32,
        accepted: bool,
        bitrate_kbps: u16,
        now_ms: u64,
    ) -> Result<(), Error> {
        self.require(State::Streaming, now_ms)?;
        if epoch != self.epoch {
            return self.fail(Error::Epoch);
        }
        let Some(pending) = self.pending_bitrate.take() else {
            return self.fail(Error::Unexpected);
        };
        let config = self.config.ok_or(Error::Config)?;
        let expected = if accepted {
            pending
        } else {
            config.bitrate_kbps
        };
        if bitrate_kbps != expected {
            return self.fail(Error::Config);
        }
        self.config = Some(AudioConfig {
            bitrate_kbps: expected,
            ..config
        });
        self.deadline = None;
        Ok(())
    }

    pub fn config(&self) -> Option<AudioConfig> {
        self.config
    }

    pub fn stop(&mut self, now_ms: u64) -> Result<u32, Error> {
        self.require(State::Streaming, now_ms)?;
        if self.pending_bitrate.is_some() {
            return self.fail(Error::Unexpected);
        }
        self.state = State::Stopping;
        self.deadline = Some(now_ms.saturating_add(HANDSHAKE_MS));
        Ok(self.epoch)
    }

    /// Caller must flush sender work on STOP and serialize after prior bytes.
    /// The phone's ACK means the old epoch can no longer play.
    pub fn stop_ack(&mut self, epoch: u32, now_ms: u64) -> Result<(), Error> {
        self.require(State::Stopping, now_ms)?;
        if epoch != self.epoch {
            return self.fail(Error::Epoch);
        }
        self.state = State::Ready;
        self.deadline = None;
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::policy::Profile;

    fn ready() -> HostSession {
        let mut host = HostSession::new(true, 0).unwrap();
        host.hello(true, 1).unwrap();
        host.approve(true, true, 2).unwrap();
        assert_eq!(host.state(), State::Authorizing);
        host.approve(false, true, 3).unwrap();
        let config = Profile::Balanced.config();
        host.select(config, 4).unwrap();
        host.select_ack(Some(config), 5).unwrap();
        host
    }

    #[test]
    fn explicit_dual_approval_and_start_ack() {
        assert!(matches!(HostSession::new(false, 0), Err(Error::Insecure)));
        let mut host = HostSession::new(true, 0).unwrap();
        host.hello(true, 1).unwrap();
        host.approve(true, true, 2).unwrap();
        assert_eq!(host.next_audio(3), Err(Error::Unexpected));
        assert_eq!(host.state(), State::Closed);

        let mut host = ready();
        host.start(6).unwrap();
        assert_eq!(host.next_audio(7), Err(Error::Unexpected));
        assert_eq!(host.state(), State::Closed);
    }

    #[test]
    fn sequence_and_stop_restart() {
        let mut host = ready();
        let epoch = host.start(6).unwrap();
        host.start_ack(epoch, true, 7).unwrap();
        assert_eq!(host.next_audio(8), Ok((1, 0, 0)));
        assert_eq!(host.next_audio(9), Ok((1, 1, 960)));
        // Frame 1 could be discarded; sequence/time are still advanced.
        assert_eq!(host.next_audio(10), Ok((1, 2, 1920)));
        assert_eq!(host.stop(11), Ok(1));
        host.stop_ack(1, 12).unwrap();
        assert_eq!(host.start(13), Ok(2));
        host.start_ack(2, true, 14).unwrap();
        assert_eq!(host.next_audio(15), Ok((2, 0, 0)));
        assert_eq!(host.stop(16), Ok(2));
        assert_eq!(host.stop_ack(1, 17), Err(Error::Epoch));
        assert_eq!(host.state(), State::Closed);
    }

    #[test]
    fn deadlines_and_denial() {
        let mut host = HostSession::new(true, 0).unwrap();
        assert_eq!(host.hello(true, 3000), Err(Error::Deadline));
        let mut host = HostSession::new(true, 0).unwrap();
        host.hello(true, 1).unwrap();
        host.approve(false, true, 2).unwrap();
        assert_eq!(host.approve(true, true, 60_001), Err(Error::Deadline));
        let mut host = HostSession::new(true, 0).unwrap();
        host.hello(true, 1).unwrap();
        assert_eq!(host.approve(true, false, 2), Err(Error::Denied));
        let mut host = ready();
        host.start(10).unwrap();
        assert_eq!(host.tick(3010), Err(Error::Deadline));
    }

    #[test]
    fn configuration_requires_exact_ack() {
        let mut host = ready();
        host.select(Profile::High.config(), 6).unwrap();
        assert_eq!(
            host.select_ack(Some(Profile::LowLatency.config()), 7),
            Err(Error::Config)
        );
        let mut host = ready();
        let epoch = host.start(6).unwrap();
        host.start_ack(epoch, true, 7).unwrap();
        host.set_bitrate(96, 8).unwrap();
        assert_eq!(host.config().unwrap().bitrate_kbps, 128);
        host.bitrate_ack(epoch, false, 128, 9).unwrap();
        assert_eq!(host.config().unwrap().bitrate_kbps, 128);
        host.set_bitrate(96, 10).unwrap();
        host.bitrate_ack(epoch, true, 96, 11).unwrap();
        assert_eq!(host.config().unwrap().bitrate_kbps, 96);
    }
}
