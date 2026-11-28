//! Incremental framing. A malformed header poisons the stream permanently.
//! The caller must validate payload semantics and authorization before use.

use crate::framing::{Error, Header, HEADER_LEN, MAX_CONTROL};

pub struct Frame<'a> {
    pub header: Header,
    pub payload: &'a [u8],
}

pub struct Decoder {
    header_bytes: [u8; HEADER_LEN],
    header_used: usize,
    header: Option<Header>,
    payload: [u8; MAX_CONTROL as usize],
    payload_used: usize,
    failed: Option<Error>,
}

impl Default for Decoder {
    fn default() -> Self {
        Self {
            header_bytes: [0; HEADER_LEN],
            header_used: 0,
            header: None,
            payload: [0; MAX_CONTROL as usize],
            payload_used: 0,
            failed: None,
        }
    }
}

impl Decoder {
    /// Consume arbitrary fragments. Emit one borrowed frame at a time, without
    /// growing an output queue or allocating from a peer-supplied length.
    pub fn feed(
        &mut self,
        mut bytes: &[u8],
        mut emit: impl FnMut(Frame<'_>),
    ) -> Result<(), Error> {
        if let Some(error) = self.failed {
            return Err(error);
        }
        while !bytes.is_empty() {
            if self.header.is_none() {
                let count = bytes.len().min(HEADER_LEN - self.header_used);
                let end = self.header_used + count;
                self.header_bytes[self.header_used..end].copy_from_slice(&bytes[..count]);
                self.header_used = end;
                bytes = &bytes[count..];
                if end != HEADER_LEN {
                    continue;
                }
                match Header::decode(&self.header_bytes) {
                    Ok(header) => self.header = Some(header),
                    Err(error) => {
                        self.failed = Some(error);
                        return Err(error);
                    }
                }
            }
            if let Some(header) = self.header {
                let length = header.payload_len as usize;
                let count = bytes.len().min(length - self.payload_used);
                let end = self.payload_used + count;
                self.payload[self.payload_used..end].copy_from_slice(&bytes[..count]);
                self.payload_used = end;
                bytes = &bytes[count..];
                if end == length {
                    emit(Frame {
                        header,
                        payload: &self.payload[..length],
                    });
                    self.header = None;
                    self.header_used = 0;
                    self.payload_used = 0;
                }
            }
        }
        Ok(())
    }

    pub fn at_frame_boundary(&self) -> bool {
        self.header_used == 0 && self.header.is_none() && self.failed.is_none()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn wire(payload: &[u8], seq: u32) -> Vec<u8> {
        let header = Header {
            kind: 10,
            stream: 0,
            payload_len: payload.len() as u32,
            seq,
            timestamp: 0,
        };
        let mut bytes = header.encode().unwrap().to_vec();
        bytes.extend_from_slice(payload);
        bytes
    }

    #[test]
    fn all_splits_and_coalescing() {
        let first = wire(b"hello", 0);
        let second = wire(b"world", 1);
        let bytes = [first, second].concat();
        for split in 0..=bytes.len() {
            let mut decoder = Decoder::default();
            let mut frames = Vec::new();
            let mut emit = |frame: Frame<'_>| {
                frames.push((frame.header.seq, frame.payload.to_vec()));
            };
            decoder.feed(&bytes[..split], &mut emit).unwrap();
            decoder.feed(&bytes[split..], &mut emit).unwrap();
            assert_eq!(frames, vec![(0, b"hello".to_vec()), (1, b"world".to_vec())]);
            assert!(decoder.at_frame_boundary());
        }
    }

    #[test]
    fn maximum_payload_bytewise() {
        let bytes = wire(&[42; 4096], 0);
        let mut decoder = Decoder::default();
        let mut emitted = 0;
        for byte in bytes {
            decoder
                .feed(&[byte], |frame| {
                    emitted += 1;
                    assert_eq!(frame.payload, &[42; 4096]);
                })
                .unwrap();
        }
        assert_eq!(emitted, 1);
        assert!(decoder.at_frame_boundary());
    }

    #[test]
    fn rejects_oversize_before_payload_and_never_resyncs() {
        let mut bad = wire(b"{}", 0);
        bad[8..12].copy_from_slice(&4097_u32.to_be_bytes());
        let mut decoder = Decoder::default();
        assert_eq!(decoder.feed(&bad, |_| panic!()), Err(Error::Length));
        assert_eq!(
            decoder.feed(&wire(b"{}", 1), |_| panic!()),
            Err(Error::Length)
        );
        assert!(!decoder.at_frame_boundary());
    }
}
