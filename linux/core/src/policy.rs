//! Pure policy primitives. Actual PipeWire/BlueZ state must be supplied by
//! platform adapters; these functions do not manipulate the system.

#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub struct AudioConfig {
    pub bitrate_kbps: u16,
    pub frame_ms: u16,
    pub buffer_ms: u16,
}

impl AudioConfig {
    pub fn valid(self) -> bool {
        (32..=256).contains(&self.bitrate_kbps)
            && matches!(self.frame_ms, 10 | 20)
            && (30..=150).contains(&self.buffer_ms)
    }

    pub fn samples_per_channel(self) -> usize {
        usize::from(self.frame_ms) * 48
    }
}

#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub enum Profile {
    Economy,
    Balanced,
    High,
    LowLatency,
    Automatic,
}

impl Profile {
    pub fn config(self) -> AudioConfig {
        let (bitrate_kbps, frame_ms, buffer_ms) = match self {
            Self::Economy => (64, 20, 80),
            Self::Balanced | Self::Automatic => (128, 20, 60),
            Self::High => (192, 20, 80),
            Self::LowLatency => (96, 10, 30),
        };
        AudioConfig {
            bitrate_kbps,
            frame_ms,
            buffer_ms,
        }
    }
}

/// Ownership is lost permanently for this claim when an external default
/// change is observed, even if the user later chooses WaveLink manually.
#[derive(Default, Debug)]
pub struct RouteClaim {
    previous: Option<String>,
    owned: bool,
}

impl RouteClaim {
    pub fn claim(&mut self, consent: bool, current: Option<&str>, sink: &str) -> bool {
        if !consent || self.owned || current == Some(sink) {
            return false;
        }
        self.previous = current.map(str::to_owned);
        self.owned = true;
        true
    }

    pub fn observe(&mut self, current: Option<&str>, sink: &str) {
        if current != Some(sink) {
            self.owned = false;
        }
    }

    pub fn release(
        &mut self,
        current: Option<&str>,
        sink: &str,
        available: impl FnOnce(&str) -> bool,
    ) -> Option<String> {
        let was_owned = std::mem::take(&mut self.owned);
        let previous = self.previous.take();
        if was_owned && current == Some(sink) {
            previous.filter(|id| available(id))
        } else {
            None
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn profiles_match_spec() {
        for (profile, expected) in [
            (Profile::Economy, (64, 20, 80)),
            (Profile::Balanced, (128, 20, 60)),
            (Profile::High, (192, 20, 80)),
            (Profile::LowLatency, (96, 10, 30)),
            (Profile::Automatic, (128, 20, 60)),
        ] {
            let config = profile.config();
            assert!(config.valid());
            assert_eq!(
                (config.bitrate_kbps, config.frame_ms, config.buffer_ms),
                expected
            );
            assert_eq!(config.samples_per_channel(), usize::from(expected.1) * 48);
        }
    }

    #[test]
    fn restore_only_when_owned_and_available() {
        let mut claim = RouteClaim::default();
        assert!(!claim.claim(false, Some("old"), "wave"));
        assert!(claim.claim(true, Some("old"), "wave"));
        assert_eq!(
            claim.release(Some("wave"), "wave", |id| id == "old"),
            Some("old".into())
        );
        assert!(claim.claim(true, Some("old"), "wave"));
        claim.observe(Some("manual"), "wave");
        assert_eq!(claim.release(Some("wave"), "wave", |_| true), None);
        assert!(claim.claim(true, Some("old"), "wave"));
        assert_eq!(claim.release(Some("wave"), "wave", |_| false), None);
        assert!(claim.claim(true, None, "wave"));
        assert_eq!(claim.release(Some("wave"), "wave", |_| true), None);
        assert!(!claim.claim(true, Some("wave"), "wave"));
    }
}
