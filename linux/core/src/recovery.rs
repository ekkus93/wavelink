//! Generation-aware retry policy; the caller owns actual transport teardown.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Phase {
    Idle,
    Connecting,
    Active,
    RetryWait,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct Attempt {
    pub generation: u64,
}

#[derive(Debug)]
pub struct Recovery {
    phase: Phase,
    generation: u64,
    enabled: bool,
    failures: u32,
    since_active: Option<u64>,
    retry_at: Option<u64>,
    unusable_since: Option<u64>,
}

impl Default for Recovery {
    fn default() -> Self {
        Self {
            phase: Phase::Idle,
            generation: 0,
            enabled: false,
            failures: 0,
            since_active: None,
            retry_at: None,
            unusable_since: None,
        }
    }
}

impl Recovery {
    pub fn phase(&self) -> Phase {
        self.phase
    }

    fn next(&mut self) -> Attempt {
        self.generation = self.generation.wrapping_add(1);
        Attempt {
            generation: self.generation,
        }
    }

    pub fn begin(&mut self, auto_retry: bool, now: u64) -> Attempt {
        self.enabled = auto_retry;
        self.failures = 0;
        self.retry_at = None;
        self.since_active = None;
        self.unusable_since = Some(now);
        self.phase = Phase::Connecting;
        self.next()
    }

    pub fn current(&self, attempt: Attempt) -> bool {
        self.generation == attempt.generation
            && matches!(self.phase, Phase::Connecting | Phase::Active)
    }

    pub fn active(&mut self, attempt: Attempt, now: u64) -> bool {
        if !self.current(attempt) || self.phase != Phase::Connecting {
            return false;
        }
        self.phase = Phase::Active;
        self.since_active = Some(now);
        self.unusable_since = None;
        true
    }

    pub fn fail(&mut self, attempt: Attempt, transient: bool, now: u64, entropy: u32) -> bool {
        if !self.current(attempt) {
            return false;
        }
        if self
            .since_active
            .is_some_and(|start| now.saturating_sub(start) >= 30_000)
        {
            self.failures = 0;
        }
        self.since_active = None;
        self.unusable_since.get_or_insert(now);
        self.next();
        if !transient || !self.enabled {
            self.phase = Phase::Idle;
            self.retry_at = None;
            return true;
        }
        let base = (500u64 << self.failures.min(5)).min(15_000);
        self.failures = self.failures.saturating_add(1);
        // Uniform bounded +/-10% jitter; supplied by caller, not wall clock.
        let width = base / 10;
        let delay = (base - width + u64::from(entropy) % (2 * width + 1)).min(15_000);
        self.retry_at = Some(now.saturating_add(delay));
        self.phase = Phase::RetryWait;
        true
    }

    pub fn poll(&mut self, now: u64) -> Option<Attempt> {
        if self.phase != Phase::RetryWait || self.retry_at.is_none_or(|at| now < at) {
            return None;
        }
        self.retry_at = None;
        self.phase = Phase::Connecting;
        Some(self.next())
    }

    pub fn retry_at(&self) -> Option<u64> {
        self.retry_at
    }

    pub fn fallback_due(&self, now: u64) -> bool {
        self.unusable_since
            .is_some_and(|start| now.saturating_sub(start) >= 10_000)
    }

    pub fn set_enabled(&mut self, enabled: bool) {
        self.enabled = enabled;
        if !enabled && self.phase == Phase::RetryWait {
            self.cancel();
        }
    }

    pub fn cancel(&mut self) {
        self.next();
        self.phase = Phase::Idle;
        self.enabled = false;
        self.retry_at = None;
        self.since_active = None;
        self.unusable_since = None;
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn retry_schedule_and_stale_completion() {
        let mut r = Recovery::default();
        let mut a = r.begin(true, 0);
        let mut now = 0;
        for base in [500, 1000, 2000, 4000, 8000, 15000, 15000] {
            assert!(r.fail(a, true, now, 0));
            assert!(!r.active(a, now));
            let due = now + base - base / 10;
            assert_eq!(r.retry_at(), Some(due));
            assert_eq!(r.poll(due - 1), None);
            a = r.poll(due).unwrap();
            now = due;
        }
        assert!(r.fallback_due(now));
        assert!(r.active(a, now));
        assert!(!r.fallback_due(now));
        assert!(r.fail(a, true, now + 30_000, 50));
        assert_eq!(r.retry_at(), Some(now + 30_500));
    }

    #[test]
    fn cancellation_and_terminal_denial() {
        let mut r = Recovery::default();
        let a = r.begin(true, 0);
        r.fail(a, true, 1, 0);
        r.cancel();
        assert_eq!(r.poll(u64::MAX), None);
        assert!(!r.active(a, 1000));
        let b = r.begin(true, 1000);
        r.fail(b, false, 1001, 0);
        assert_eq!(r.phase(), Phase::Idle);
        assert_eq!(r.poll(u64::MAX), None);
        let c = r.begin(false, 2000);
        r.fail(c, true, 2001, 0);
        assert_eq!(r.phase(), Phase::Idle);
    }
}
