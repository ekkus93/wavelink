//! Connects the real PipeWire sink to the host engine, owned by one worker.
//! The caller supplies a separately verified transport and explicit local
//! consent. No default route changes or production Bluetooth bypass.
use crate::Sink;
use std::io::{Read, Write};
use wavelink_core::host_wire::Event;
use wavelink_core::pcm_ring::Consumer;
use wavelink_core::policy::AudioConfig;
use wavelink_core::session::State;
use wavelink_engine::{Counters, Engine, Failure};

const CAPACITY: usize = 2880; // 60 ms at 48 kHz
const MAX_POLL_GAP_MS: u64 = 40;

#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub enum Error {
    Link,
    Transport,
    Audio,
    Discontinuity,
}

struct Capture {
    sink: Sink,
    ring: Consumer,
    frame: [i16; 1920],
    used: usize,
    frame_started: u64,
    last_poll: u64,
}

impl Capture {
    fn start(now: u64) -> Result<Self, Error> {
        let (sink, ring) = Sink::start(CAPACITY).map_err(|_| Error::Audio)?;
        Ok(Self {
            sink,
            ring,
            frame: [0; 1920],
            used: 0,
            frame_started: now,
            last_poll: now,
        })
    }

    fn pump<T: Read + Write>(&mut self, engine: &mut Engine<T>, now: u64) -> Result<(), Error> {
        if self.sink.state() < 0 {
            return Err(Error::Audio);
        }
        if self.sink.dropped_frames() != 0 || now.saturating_sub(self.last_poll) > MAX_POLL_GAP_MS {
            return Err(Error::Discontinuity);
        }
        self.last_poll = now;
        let config = engine.config().ok_or(Error::Link)?;
        let needed = config.samples_per_channel() * 2;
        // Drain at most six frames per poll; bounded by ring capacity.
        for _ in 0..6 {
            let count = self
                .ring
                .pop(&mut self.frame[self.used..needed])
                .ok_or(Error::Audio)?;
            if count == 0 {
                break;
            }
            if self.used == 0 {
                // Conservative lower bound for a sample's capture time.
                // Refine with actual per-buffer timestamps in hardware work.
                self.frame_started = now.saturating_sub(60);
            }
            self.used += count * 2;
            if self.used == needed {
                engine
                    .pcm(&self.frame[..needed], self.frame_started, now)
                    .map_err(|_| Error::Link)?;
                self.used = 0;
            }
        }
        Ok(())
    }
}

pub struct LiveSession<T> {
    engine: Engine<T>,
    capture: Option<Capture>,
    failed: bool,
}

impl<T: Read + Write> LiveSession<T> {
    pub fn new(engine: Engine<T>) -> Self {
        Self {
            engine,
            capture: None,
            failed: false,
        }
    }

    pub fn state(&self) -> State {
        if self.failed {
            State::Closed
        } else {
            self.engine.state()
        }
    }

    pub fn config(&self) -> Option<AudioConfig> {
        self.engine.config()
    }

    pub fn queue_age_ms(&self, now: u64) -> u64 {
        self.engine.queue_age_ms(now)
    }

    pub fn counters(&self) -> Counters {
        self.engine.counters()
    }

    pub fn sink_state(&self) -> Option<i32> {
        self.capture.as_ref().map(|c| c.sink.state())
    }

    pub fn authorize(&mut self, approved: bool, now: u64) -> Result<(), Error> {
        self.engine
            .authorize(approved, now)
            .map_err(|_| Error::Link)
    }

    pub fn select(&mut self, config: AudioConfig, now: u64) -> Result<(), Error> {
        self.engine.select(config, now).map_err(|_| Error::Link)
    }

    pub fn start(&mut self, now: u64) -> Result<(), Error> {
        self.engine.start(now).map_err(|_| Error::Link)
    }

    pub fn stop(&mut self, reason: &str, now: u64) -> Result<(), Error> {
        self.capture = None;
        self.engine.stop(reason, now).map_err(|_| Error::Link)
    }

    pub fn bitrate(&mut self, kbps: u16, now: u64) -> Result<(), Error> {
        self.engine.bitrate(kbps, now).map_err(|_| Error::Link)
    }

    /// Poll at a small interval on a dedicated worker. Any failure removes
    /// the sink immediately. Drop self to close the transport.
    pub fn poll(&mut self, now: u64) -> Result<Vec<Event>, Error> {
        if self.failed {
            return Err(Error::Link);
        }
        let result = self.poll_inner(now);
        if result.is_err() {
            self.capture = None;
            self.failed = true;
        }
        result
    }

    fn poll_inner(&mut self, now: u64) -> Result<Vec<Event>, Error> {
        let events = self.engine.poll(now).map_err(|e| match e {
            Failure::Transport => Error::Transport,
            _ => Error::Link,
        })?;
        for event in &events {
            match event {
                Event::Started(true) => self.capture = Some(Capture::start(now)?),
                Event::Stopped | Event::Started(false) => self.capture = None,
                _ => {}
            }
        }
        if let Some(capture) = &mut self.capture {
            capture.pump(&mut self.engine, now)?;
        }
        Ok(events)
    }
}
