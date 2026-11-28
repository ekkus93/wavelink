//! Conservative Automatic-profile adaptation. Inputs are measured queue age
//! and receiver counters, never RSSI. At most one proposal per cooldown.
use crate::policy::AudioConfig;

#[derive(Clone, Copy, Debug)]
pub struct Sample {
    pub now_ms: u64,
    pub sender_age_ms: u64,
    pub sender_drops: u64,
    pub underruns: u64,
    pub receiver_buffer_ms: u64,
}

#[derive(Default, Debug)]
pub struct Adaptive {
    previous: Option<Sample>,
    bad: u8,
    healthy: u8,
    cooldown_until: u64,
}

impl Adaptive {
    pub fn reset(&mut self, now: u64) {
        *self = Self {
            cooldown_until: now.saturating_add(5000),
            ..Self::default()
        };
    }

    pub fn observe(&mut self, current: AudioConfig, sample: Sample) -> Option<AudioConfig> {
        let Some(previous) = self.previous else {
            self.previous = Some(sample);
            return None;
        };
        if sample.now_ms.saturating_sub(previous.now_ms) < 1000 {
            return None;
        }
        self.previous = Some(sample);
        if sample.sender_drops < previous.sender_drops || sample.underruns < previous.underruns {
            self.reset(sample.now_ms);
            self.previous = Some(sample);
            return None;
        }
        let congested = sample.sender_age_ms >= 85
            || sample.sender_drops > previous.sender_drops
            || sample.receiver_buffer_ms >= 200;
        let starved = sample.underruns > previous.underruns;
        if congested || starved {
            self.bad = self.bad.saturating_add(1);
            self.healthy = 0;
        } else {
            self.bad = 0;
            self.healthy = self.healthy.saturating_add(1);
        }
        if sample.now_ms < self.cooldown_until {
            return None;
        }
        let mut next = current;
        if self.bad >= 2 {
            if congested || current.bitrate_kbps > 64 {
                next.bitrate_kbps = current.bitrate_kbps.saturating_sub(32).max(64);
            }
            // Only increase jitter target for starvation without backlog.
            // Changing the buffer requires a STOP/SELECT/START exchange.
            if starved && !congested {
                next.buffer_ms = current.buffer_ms.saturating_add(10).min(150);
            }
        } else if self.healthy >= 15 {
            if current.bitrate_kbps < 192 {
                next.bitrate_kbps = current.bitrate_kbps.saturating_add(32).min(192);
            } else if current.buffer_ms > 40 {
                next.buffer_ms = current.buffer_ms.saturating_sub(10).max(40);
            }
        }
        if next == current || !next.valid() {
            return None;
        }
        self.bad = 0;
        self.healthy = 0;
        self.cooldown_until = sample.now_ms.saturating_add(5000);
        Some(next)
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::policy::Profile;

    #[test]
    fn congestion_needs_hysteresis_and_bounds() {
        let mut a = Adaptive::default();
        let mut c = Profile::Automatic.config();
        for i in 0..20 {
            if let Some(next) = a.observe(
                c,
                Sample {
                    now_ms: i * 1000,
                    sender_age_ms: 95,
                    sender_drops: i,
                    underruns: 0,
                    receiver_buffer_ms: 90,
                },
            ) {
                assert!(i >= 2);
                assert!(next.bitrate_kbps >= 64);
                assert_eq!(next.buffer_ms, c.buffer_ms);
                c = next;
            }
        }
        assert_eq!(c.bitrate_kbps, 64);
        for i in 20..120 {
            if let Some(next) = a.observe(
                c,
                Sample {
                    now_ms: i * 1000,
                    sender_age_ms: 0,
                    sender_drops: 19,
                    underruns: 0,
                    receiver_buffer_ms: 60,
                },
            ) {
                c = next;
            }
        }
        assert_eq!(c.bitrate_kbps, 192);
        assert_eq!(c.buffer_ms, 40);
    }

    #[test]
    fn starvation_adjusts_buffer_and_epoch_reset_discards_counters() {
        let mut a = Adaptive::default();
        let c = Profile::Automatic.config();
        let sample = |now, underruns| Sample {
            now_ms: now,
            sender_age_ms: 20,
            sender_drops: 0,
            underruns,
            receiver_buffer_ms: 10,
        };
        assert_eq!(a.observe(c, sample(0, 0)), None);
        assert_eq!(a.observe(c, sample(1000, 1)), None);
        let next = a.observe(c, sample(2000, 2)).unwrap();
        assert_eq!(next.buffer_ms, 70);
        assert_eq!(next.bitrate_kbps, 96);
        assert_eq!(a.observe(next, sample(3000, 0)), None);
    }
}
