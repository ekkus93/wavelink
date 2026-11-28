//! Single active frame writer for a nonblocking ordered byte stream.
//! No new control or audio frame can replace partially written bytes.

use crate::framing::{Header, HEADER_LEN, MAX_CONTROL};
use std::io::{self, Write};

pub const STALL_MS: u64 = 500;

#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub enum WriteError {
    Busy,
    InvalidFrame,
    Closed,
    Stall,
    Io,
}

#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub enum Progress {
    Idle,
    Pending,
    Complete,
}

pub struct FrameWriter {
    bytes: [u8; HEADER_LEN + MAX_CONTROL as usize],
    length: usize,
    offset: usize,
    last_progress_ms: u64,
    failed: bool,
}

impl Default for FrameWriter {
    fn default() -> Self {
        Self {
            bytes: [0; HEADER_LEN + MAX_CONTROL as usize],
            length: 0,
            offset: 0,
            last_progress_ms: 0,
            failed: false,
        }
    }
}

impl FrameWriter {
    pub fn start(
        &mut self,
        header: Header,
        payload: &[u8],
        now_ms: u64,
    ) -> Result<(), WriteError> {
        if self.failed {
            return Err(WriteError::Closed);
        }
        if self.length != 0 {
            return Err(WriteError::Busy);
        }
        let encoded = header.encode().map_err(|_| WriteError::InvalidFrame)?;
        if payload.len() != header.payload_len as usize {
            return Err(WriteError::InvalidFrame);
        }
        self.bytes[..HEADER_LEN].copy_from_slice(&encoded);
        self.length = HEADER_LEN + payload.len();
        self.bytes[HEADER_LEN..self.length].copy_from_slice(payload);
        self.offset = 0;
        self.last_progress_ms = now_ms;
        Ok(())
    }

    /// Call with a nonblocking writer and monotonic local time. A stalled or
    /// failed writer is poisoned: close the transport, never resend a suffix.
    pub fn step(&mut self, io: &mut impl Write, now_ms: u64) -> Result<Progress, WriteError> {
        if self.failed {
            return Err(WriteError::Closed);
        }
        if self.length == 0 {
            return Ok(Progress::Idle);
        }
        if now_ms.saturating_sub(self.last_progress_ms) >= STALL_MS {
            self.failed = true;
            return Err(WriteError::Stall);
        }
        let remaining = &self.bytes[self.offset..self.length];
        match io.write(remaining) {
            Ok(0) => {
                self.failed = true;
                Err(WriteError::Closed)
            }
            Ok(count) if count <= remaining.len() => {
                self.offset += count;
                self.last_progress_ms = now_ms;
                if self.offset == self.length {
                    self.length = 0;
                    self.offset = 0;
                    Ok(Progress::Complete)
                } else {
                    Ok(Progress::Pending)
                }
            }
            Err(e)
                if matches!(
                    e.kind(),
                    io::ErrorKind::WouldBlock | io::ErrorKind::Interrupted
                ) =>
            {
                Ok(Progress::Pending)
            }
            _ => {
                self.failed = true;
                Err(WriteError::Io)
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    struct ShortWriter {
        limit: usize,
        bytes: Vec<u8>,
    }

    impl Write for ShortWriter {
        fn write(&mut self, bytes: &[u8]) -> io::Result<usize> {
            if self.limit == 0 {
                return Err(io::ErrorKind::WouldBlock.into());
            }
            let count = self.limit.min(bytes.len());
            self.bytes.extend_from_slice(&bytes[..count]);
            Ok(count)
        }

        fn flush(&mut self) -> io::Result<()> {
            Ok(())
        }
    }

    fn ping() -> Header {
        Header {
            kind: 10,
            stream: 0,
            seq: 0,
            timestamp: 0,
            payload_len: 11,
        }
    }

    #[test]
    fn short_writes_preserve_exact_frame() {
        let payload = b"{\"token\":1}";
        let mut writer = FrameWriter::default();
        writer.start(ping(), payload, 0).unwrap();
        let mut io = ShortWriter {
            limit: 3,
            bytes: Vec::new(),
        };
        assert_eq!(writer.step(&mut io, 1), Ok(Progress::Pending));
        assert_eq!(writer.start(ping(), payload, 2), Err(WriteError::Busy));
        while writer.step(&mut io, 2).unwrap() == Progress::Pending {}
        let expected = [ping().encode().unwrap().as_slice(), payload].concat();
        assert_eq!(io.bytes, expected);
        assert_eq!(writer.step(&mut io, 3), Ok(Progress::Idle));
    }

    #[test]
    fn partial_stall_poisoned_until_transport_replaced() {
        let payload = b"{\"token\":1}";
        let mut writer = FrameWriter::default();
        let mut io = ShortWriter {
            limit: 1,
            bytes: Vec::new(),
        };
        writer.start(ping(), payload, 0).unwrap();
        assert_eq!(writer.step(&mut io, 1), Ok(Progress::Pending));
        io.limit = 0;
        assert_eq!(writer.step(&mut io, 500), Ok(Progress::Pending));
        assert_eq!(writer.step(&mut io, 501), Err(WriteError::Stall));
        assert_eq!(writer.start(ping(), payload, 502), Err(WriteError::Closed));
        assert_eq!(io.bytes.len(), 1);
    }
}
