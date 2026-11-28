//! Fixed-capacity single-producer/single-consumer interleaved stereo PCM ring.
//! Allocate once off the real-time thread. Push/pop do not allocate or lock.
//! Full ring returns a short count; worker must account for discontinuity.

use std::sync::atomic::{AtomicI16, AtomicUsize, Ordering};
use std::sync::Arc;

struct Shared {
    samples: Box<[AtomicI16]>,
    capacity: usize,
    written: AtomicUsize,
    read: AtomicUsize,
}

pub struct Producer(Arc<Shared>);
pub struct Consumer(Arc<Shared>);

/// Capacity in stereo frames, not scalar samples. Bounded to 100 ms at 48k.
pub fn stereo_ring(capacity: usize) -> Option<(Producer, Consumer)> {
    if !(1..=4800).contains(&capacity) {
        return None;
    }
    let shared = Arc::new(Shared {
        samples: (0..capacity * 2).map(|_| AtomicI16::new(0)).collect(),
        capacity,
        written: AtomicUsize::new(0),
        read: AtomicUsize::new(0),
    });
    Some((Producer(Arc::clone(&shared)), Consumer(shared)))
}

impl Producer {
    /// Returns accepted stereo frame count. Odd sample counts rejected.
    /// Full ring never overwrites unread data. No allocation or locks.
    pub fn push(&mut self, stereo: &[i16]) -> Option<usize> {
        if stereo.len() % 2 != 0 {
            return None;
        }
        let s = &self.0;
        let w = s.written.load(Ordering::Relaxed);
        let r = s.read.load(Ordering::Acquire);
        // Indexes range 0..2*capacity; distance never exceeds capacity.
        let modulus = 2 * s.capacity;
        let used = (w + modulus - r) % modulus;
        let count = (stereo.len() / 2).min(s.capacity - used);
        for (i, frame) in stereo.chunks_exact(2).take(count).enumerate() {
            let index = ((w + i) % s.capacity) * 2;
            s.samples[index].store(frame[0], Ordering::Relaxed);
            s.samples[index + 1].store(frame[1], Ordering::Relaxed);
        }
        s.written.store((w + count) % modulus, Ordering::Release);
        Some(count)
    }
}

impl Consumer {
    /// Return whole stereo frames in order, without exposing unwritten samples.
    pub fn pop(&mut self, stereo: &mut [i16]) -> Option<usize> {
        if stereo.len() % 2 != 0 {
            return None;
        }
        let s = &self.0;
        let r = s.read.load(Ordering::Relaxed);
        let w = s.written.load(Ordering::Acquire);
        let modulus = 2 * s.capacity;
        let used = (w + modulus - r) % modulus;
        let count = (stereo.len() / 2).min(used);
        for (i, frame) in stereo.chunks_exact_mut(2).take(count).enumerate() {
            let index = ((r + i) % s.capacity) * 2;
            frame[0] = s.samples[index].load(Ordering::Relaxed);
            frame[1] = s.samples[index + 1].load(Ordering::Relaxed);
        }
        s.read.store((r + count) % modulus, Ordering::Release);
        Some(count)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn wrap_full_empty_and_channel_order() {
        assert!(stereo_ring(0).is_none());
        assert!(stereo_ring(4801).is_none());
        let (mut p, mut c) = stereo_ring(3).unwrap();
        assert_eq!(p.push(&[1]), None);
        assert_eq!(p.push(&[1, -1, 2, -2, 3, -3, 4, -4]), Some(3));
        assert_eq!(p.push(&[4, -4]), Some(0));
        let mut out = [0; 4];
        assert_eq!(c.pop(&mut out), Some(2));
        assert_eq!(out, [1, -1, 2, -2]);
        assert_eq!(p.push(&[4, -4, 5, -5]), Some(2));
        assert_eq!(c.pop(&mut out), Some(2));
        assert_eq!(out, [3, -3, 4, -4]);
        assert_eq!(c.pop(&mut out), Some(1));
        assert_eq!(&out[..2], &[5, -5]);
        assert_eq!(c.pop(&mut out), Some(0));
    }

    #[test]
    fn threaded_stereo_order_across_wraps() {
        let (mut p, mut c) = stereo_ring(47).unwrap();
        let writer = std::thread::spawn(move || {
            for i in 1..=10000_i16 {
                while p.push(&[i, -i]) == Some(0) {
                    std::thread::yield_now();
                }
            }
        });
        let mut out = [0; 2];
        for i in 1..=10000_i16 {
            while c.pop(&mut out) == Some(0) {
                std::thread::yield_now();
            }
            assert_eq!(out, [i, -i]);
        }
        writer.join().unwrap();
    }
}
