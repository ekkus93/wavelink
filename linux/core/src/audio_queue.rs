//! Bounded encoded-packet queue. Only complete, not-yet-written packets may
//! be discarded; a separate FrameWriter owns any in-progress frame.

use crate::framing::{Header, MAX_OPUS};
use std::collections::VecDeque;

pub const MAX_AGE_MS: u64 = 100;

#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub enum Error {
    InvalidFrame,
    StaleEpoch,
    InvalidTime,
}

pub struct Packet {
    header: Header,
    epoch: u32,
    captured_ms: u64,
    bytes: [u8; MAX_OPUS as usize],
}

impl Packet {
    pub fn new(
        epoch: u32,
        seq: u32,
        timestamp: u64,
        captured_ms: u64,
        payload: &[u8],
    ) -> Result<Self, Error> {
        if epoch == 0 || payload.is_empty() || payload.len() > MAX_OPUS as usize {
            return Err(Error::InvalidFrame);
        }
        let mut bytes = [0; MAX_OPUS as usize];
        bytes[..payload.len()].copy_from_slice(payload);
        Ok(Self {
            header: Header {
                kind: 7,
                stream: 1,
                payload_len: payload.len() as u32,
                seq,
                timestamp,
            },
            epoch,
            captured_ms,
            bytes,
        })
    }

    pub fn header(&self) -> Header {
        self.header
    }

    pub fn epoch(&self) -> u32 {
        self.epoch
    }

    pub fn payload(&self) -> &[u8] {
        &self.bytes[..self.header.payload_len as usize]
    }
}

pub struct AudioQueue {
    packets: VecDeque<Packet>,
    capacity: usize,
    epoch: u32,
    dropped: u64,
}

impl AudioQueue {
    pub fn new(epoch: u32, frame_ms: u16) -> Result<Self, Error> {
        if epoch == 0 || !matches!(frame_ms, 10 | 20) {
            return Err(Error::InvalidFrame);
        }
        let capacity = (MAX_AGE_MS / u64::from(frame_ms)) as usize;
        Ok(Self {
            packets: VecDeque::with_capacity(capacity),
            capacity,
            epoch,
            dropped: 0,
        })
    }

    pub fn oldest_age_ms(&self, now_ms: u64) -> u64 {
        self.packets
            .front()
            .map_or(0, |p| now_ms.saturating_sub(p.captured_ms))
    }

    pub fn dropped(&self) -> u64 {
        self.dropped
    }

    pub fn len(&self) -> usize {
        self.packets.len()
    }

    pub fn is_empty(&self) -> bool {
        self.packets.is_empty()
    }

    fn drop_front(&mut self) {
        if self.packets.pop_front().is_some() {
            self.dropped = self.dropped.saturating_add(1);
        }
    }

    fn expire(&mut self, now_ms: u64) {
        while self
            .packets
            .front()
            .is_some_and(|p| now_ms.saturating_sub(p.captured_ms) > MAX_AGE_MS)
        {
            self.drop_front();
        }
    }

    /// Stale epochs are never enqueued. Sequence and timestamp were assigned
    /// before enqueue, so drops never compress the media timeline.
    pub fn push(&mut self, packet: Packet, now_ms: u64) -> Result<(), Error> {
        if packet.epoch != self.epoch {
            return Err(Error::StaleEpoch);
        }
        if packet.captured_ms > now_ms
            || self
                .packets
                .back()
                .is_some_and(|p| p.captured_ms > packet.captured_ms)
        {
            return Err(Error::InvalidTime);
        }
        self.expire(now_ms);
        if now_ms - packet.captured_ms > MAX_AGE_MS {
            self.dropped = self.dropped.saturating_add(1);
            return Ok(());
        }
        if self.packets.len() == self.capacity {
            self.drop_front();
        }
        self.packets.push_back(packet);
        Ok(())
    }

    pub fn pop(&mut self, now_ms: u64) -> Option<Packet> {
        self.expire(now_ms);
        self.packets.pop_front()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn packet(epoch: u32, seq: u32, captured_ms: u64) -> Packet {
        Packet::new(epoch, seq, u64::from(seq) * 960, captured_ms, &[42]).unwrap()
    }

    #[test]
    fn bounded_capacity_and_age_keep_timeline() {
        let mut q = AudioQueue::new(1, 20).unwrap();
        for seq in 0..=5 {
            q.push(packet(1, seq, u64::from(seq) * 20), u64::from(seq) * 20)
                .unwrap();
        }
        assert_eq!(q.len(), 5);
        assert_eq!(q.dropped(), 1);
        let oldest = q.pop(100).unwrap();
        assert_eq!(oldest.header.seq, 1);
        assert_eq!(oldest.header.timestamp, 960);
        assert_eq!(oldest.payload(), &[42]);
        assert!(q.pop(201).is_none());
        assert_eq!(q.dropped(), 5);
    }

    #[test]
    fn rejects_stale_epoch_and_old_or_future_work() {
        let mut q = AudioQueue::new(2, 10).unwrap();
        assert_eq!(q.push(packet(1, 0, 0), 0), Err(Error::StaleEpoch));
        assert_eq!(q.push(packet(2, 0, 2), 1), Err(Error::InvalidTime));
        q.push(packet(2, 0, 0), 101).unwrap();
        assert!(q.is_empty());
        assert_eq!(q.dropped(), 1);
        q.push(packet(2, 1, 101), 101).unwrap();
        assert_eq!(q.pop(101).unwrap().header.seq, 1);
    }
}
