//! Serialized host link/audio worker, transport independent. Supply an
//! already verified authenticated transport; no automatic consent.
use std::collections::VecDeque;
use std::io::{self, Read, Write};
use wavelink_core::audio_queue::AudioQueue;
use wavelink_core::decoder::Decoder;
use wavelink_core::host_wire::{Event, HostWire, Message};
use wavelink_core::policy::AudioConfig;
use wavelink_core::session::State;
use wavelink_core::writer::{FrameWriter, Progress};
use wavelink_opus::{Encoder, MAX_PACKET};

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Failure {
    Protocol,
    Transport,
    Codec,
    Queue,
    Closed,
}

#[derive(Default, Debug, Clone, Copy)]
pub struct Counters {
    pub encoded_frames: u64,
    pub dropped_frames: u64,
    pub written_frames: u64,
    pub rtt_ms: Option<u64>,
}

pub struct Engine<T> {
    io: T,
    host: HostWire,
    decoder: Decoder,
    writer: FrameWriter,
    controls: VecDeque<Message>,
    queue: Option<AudioQueue>,
    encoder: Option<Encoder>,
    active_audio: bool,
    failed: bool,
    counters: Counters,
}

impl<T: Read + Write> Engine<T> {
    /// io must have nonblocking read/write semantics. verified_link must be
    /// based on actual OS link and identity evidence, not the peer name.
    pub fn new(
        io: T,
        verified_link: bool,
        name: &str,
        nonce: &str,
        now: u64,
    ) -> Result<Self, Failure> {
        let mut host = HostWire::new(verified_link, now).map_err(|_| Failure::Protocol)?;
        let hello = host.hello(name, nonce).map_err(|_| Failure::Protocol)?;
        let mut controls = VecDeque::with_capacity(16);
        controls.push_back(hello);
        Ok(Self {
            io,
            host,
            decoder: Decoder::default(),
            writer: FrameWriter::default(),
            controls,
            queue: None,
            encoder: None,
            active_audio: false,
            failed: false,
            counters: Counters::default(),
        })
    }

    pub fn state(&self) -> State {
        if self.failed {
            State::Closed
        } else {
            self.host.state()
        }
    }

    pub fn config(&self) -> Option<AudioConfig> {
        self.host.config()
    }

    pub fn queue_age_ms(&self, now: u64) -> u64 {
        self.queue.as_ref().map_or(0, |q| q.oldest_age_ms(now))
    }

    pub fn counters(&self) -> Counters {
        self.counters
    }

    fn fail<U>(&mut self, error: Failure) -> Result<U, Failure> {
        self.failed = true;
        self.queue = None;
        self.encoder = None;
        self.controls.clear();
        Err(error)
    }

    fn enqueue(&mut self, message: Message) -> Result<(), Failure> {
        if self.failed {
            return Err(Failure::Closed);
        }
        if self.controls.len() >= 16 {
            return self.fail(Failure::Queue);
        }
        self.controls.push_back(message);
        Ok(())
    }

    pub fn authorize(&mut self, approved: bool, now: u64) -> Result<(), Failure> {
        let m = self
            .host
            .authorize(approved, now)
            .map_err(|_| Failure::Protocol)?;
        self.enqueue(m)
    }

    pub fn select(&mut self, config: AudioConfig, now: u64) -> Result<(), Failure> {
        let m = self
            .host
            .select(config, now)
            .map_err(|_| Failure::Protocol)?;
        self.enqueue(m)
    }

    pub fn start(&mut self, now: u64) -> Result<(), Failure> {
        let m = self.host.start(now).map_err(|_| Failure::Protocol)?;
        self.enqueue(m)
    }

    pub fn stop(&mut self, reason: &str, now: u64) -> Result<(), Failure> {
        let m = self.host.stop(reason, now).map_err(|_| Failure::Protocol)?;
        if let Some(q) = self.queue.take() {
            self.counters.dropped_frames = q.dropped().saturating_add(q.len() as u64);
        }
        self.encoder = None;
        self.enqueue(m)
    }

    pub fn bitrate(&mut self, kbps: u16, now: u64) -> Result<(), Failure> {
        let m = self
            .host
            .bitrate(kbps, now)
            .map_err(|_| Failure::Protocol)?;
        self.enqueue(m)
    }

    /// Worker input, not real-time callback. Exactly one negotiated stereo
    /// frame, capture timestamp from the same local monotonic clock as poll.
    pub fn pcm(&mut self, samples: &[i16], captured_ms: u64, now: u64) -> Result<(), Failure> {
        if self.state() != State::Streaming {
            return Err(Failure::Closed);
        }
        let config = self.host.config().ok_or(Failure::Protocol)?;
        if samples.len() != config.samples_per_channel() * 2 || captured_ms > now {
            return Err(Failure::Codec);
        }
        let mut bytes = [0; MAX_PACKET];
        let Some(encoder) = self.encoder.as_mut() else {
            return self.fail(Failure::Codec);
        };
        let n = encoder
            .encode(samples, &mut bytes)
            .map_err(|_| Failure::Codec)?;
        let packet = self
            .host
            .audio(&bytes[..n], captured_ms, now)
            .map_err(|_| Failure::Protocol)?;
        if self.queue.is_none() {
            self.queue =
                Some(AudioQueue::new(packet.epoch(), config.frame_ms).map_err(|_| Failure::Queue)?);
        }
        let q = self.queue.as_mut().ok_or(Failure::Queue)?;
        q.push(packet, now).map_err(|_| Failure::Queue)?;
        self.counters.encoded_frames = self.counters.encoded_frames.saturating_add(1);
        self.counters.dropped_frames = q.dropped();
        Ok(())
    }

    fn event(&mut self, event: Event) -> Result<Option<Event>, Failure> {
        match event {
            Event::Reply(m) => {
                self.enqueue(m)?;
                Ok(None)
            }
            Event::Started(true) => {
                let config = self.host.config().ok_or(Failure::Protocol)?;
                self.encoder = Some(
                    Encoder::new(u32::from(config.bitrate_kbps) * 1000)
                        .map_err(|_| Failure::Codec)?,
                );
                self.queue = None;
                self.counters.dropped_frames = 0;
                Ok(Some(Event::Started(true)))
            }
            Event::Bitrate(true) => {
                let config = self.host.config().ok_or(Failure::Protocol)?;
                self.encoder
                    .as_mut()
                    .ok_or(Failure::Codec)?
                    .set_bitrate(u32::from(config.bitrate_kbps) * 1000)
                    .map_err(|_| Failure::Codec)?;
                Ok(Some(Event::Bitrate(true)))
            }
            Event::Pong(ms) => {
                self.counters.rtt_ms = Some(ms);
                Ok(Some(Event::Pong(ms)))
            }
            other => Ok(Some(other)),
        }
    }

    /// One bounded nonblocking iteration. Returns events to the control owner.
    /// Close/drop the transport on any failure. No unbounded channel or queue.
    pub fn poll(&mut self, now: u64) -> Result<Vec<Event>, Failure> {
        if self.failed {
            return Err(Failure::Closed);
        }
        let result = self.poll_inner(now);
        if let Err(e) = result {
            return self.fail(e);
        }
        result
    }

    fn poll_inner(&mut self, now: u64) -> Result<Vec<Event>, Failure> {
        let mut events = Vec::new();
        let mut input = [0; 4096];
        match self.io.read(&mut input) {
            Ok(0) => return Err(Failure::Transport),
            Ok(n) => {
                let mut parsed = Vec::new();
                let mut invalid = false;
                self.decoder
                    .feed(&input[..n], |f| {
                        if invalid {
                            return;
                        }
                        match self.host.receive(f.header, f.payload, now) {
                            Ok(e) => parsed.push(e),
                            Err(_) => invalid = true,
                        }
                    })
                    .map_err(|_| Failure::Protocol)?;
                if invalid {
                    return Err(Failure::Protocol);
                }
                for event in parsed {
                    if let Some(e) = self.event(event)? {
                        events.push(e);
                    }
                }
            }
            Err(e)
                if matches!(
                    e.kind(),
                    io::ErrorKind::WouldBlock | io::ErrorKind::Interrupted
                ) => {}
            Err(_) => return Err(Failure::Transport),
        }
        if let Some(m) = self.host.tick(now).map_err(|_| Failure::Protocol)? {
            self.enqueue(m)?;
        }
        // Only one write call per poll. Control priority is between frames.
        let progress = self
            .writer
            .step(&mut self.io, now)
            .map_err(|_| Failure::Transport)?;
        match progress {
            Progress::Pending => return Ok(events),
            Progress::Complete => {
                if self.active_audio {
                    self.counters.written_frames = self.counters.written_frames.saturating_add(1);
                }
                self.active_audio = false;
                return Ok(events);
            }
            Progress::Idle => {}
        }
        if let Some(m) = self.controls.pop_front() {
            self.writer
                .start(m.header, m.payload.as_bytes(), now)
                .map_err(|_| Failure::Protocol)?;
        } else if let Some(q) = self.queue.as_mut() {
            let packet = q.pop(now);
            self.counters.dropped_frames = q.dropped();
            if let Some(packet) = packet {
                self.writer
                    .start(packet.header(), packet.payload(), now)
                    .map_err(|_| Failure::Protocol)?;
                self.active_audio = true;
            }
        }
        Ok(events)
    }

    pub fn into_transport(self) -> T {
        self.io
    }
}
