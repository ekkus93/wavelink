//! WaveLink v1.0 fixed wire header, independent of native struct layout.
//! JSON schema validation and session authorization are separate required gates.

pub const HEADER_LEN: usize = 32;
pub const MAX_CONTROL: u32 = 4096;
pub const MAX_OPUS: u32 = 1275;

#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub struct Header {
    pub kind: u8,
    pub payload_len: u32,
    pub stream: u32,
    pub seq: u32,
    pub timestamp: u64,
}

#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub enum Error {
    Magic,
    Version,
    Reserved,
    Kind,
    Length,
    Stream,
    Timestamp,
}

impl Header {
    pub fn validate(self) -> Result<(), Error> {
        if !(1..=16).contains(&self.kind) {
            return Err(Error::Kind);
        }
        let audio = self.kind == 7;
        let limit = if audio { MAX_OPUS } else { MAX_CONTROL };
        if self.payload_len == 0 || self.payload_len > limit {
            return Err(Error::Length);
        }
        if self.stream != u32::from(audio) {
            return Err(Error::Stream);
        }
        if !audio && self.timestamp != 0 {
            return Err(Error::Timestamp);
        }
        Ok(())
    }

    pub fn encode(self) -> Result<[u8; HEADER_LEN], Error> {
        self.validate()?;
        let mut out = [0; HEADER_LEN];
        out[..4].copy_from_slice(b"WVLK");
        out[4] = 1;
        out[6] = self.kind;
        out[8..12].copy_from_slice(&self.payload_len.to_be_bytes());
        out[12..16].copy_from_slice(&self.stream.to_be_bytes());
        out[16..20].copy_from_slice(&self.seq.to_be_bytes());
        out[20..28].copy_from_slice(&self.timestamp.to_be_bytes());
        Ok(out)
    }

    pub fn decode(bytes: &[u8; HEADER_LEN]) -> Result<Self, Error> {
        if &bytes[..4] != b"WVLK" {
            return Err(Error::Magic);
        }
        if bytes[4..6] != [1, 0] {
            return Err(Error::Version);
        }
        if bytes[7] != 0 || bytes[28..32] != [0; 4] {
            return Err(Error::Reserved);
        }
        let header = Self {
            kind: bytes[6],
            payload_len: u32::from_be_bytes(bytes[8..12].try_into().unwrap()),
            stream: u32::from_be_bytes(bytes[12..16].try_into().unwrap()),
            seq: u32::from_be_bytes(bytes[16..20].try_into().unwrap()),
            timestamp: u64::from_be_bytes(bytes[20..28].try_into().unwrap()),
        };
        header.validate()?;
        Ok(header)
    }
}

/// Strict half-range modular ordering. Half a cycle is ambiguous.
pub fn is_forward(previous: u32, next: u32) -> bool {
    let delta = next.wrapping_sub(previous);
    delta != 0 && delta < (1 << 31)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn audio() -> Header {
        Header {
            kind: 7,
            payload_len: 1275,
            stream: 1,
            seq: 0x01020304,
            timestamp: 960,
        }
    }

    #[test]
    fn golden_header() {
        let expected = [
            87, 86, 76, 75, 1, 0, 7, 0, 0, 0, 4, 251, 0, 0, 0, 1, 1, 2, 3, 4, 0, 0, 0, 0, 0, 0, 3,
            192, 0, 0, 0, 0,
        ];
        assert_eq!(audio().encode(), Ok(expected));
        assert_eq!(Header::decode(&expected), Ok(audio()));
    }

    #[test]
    fn rejects_invalid_headers() {
        let valid = audio().encode().unwrap();
        for (offset, value, error) in [
            (0, 0, Error::Magic),
            (4, 2, Error::Version),
            (5, 1, Error::Version),
            (6, 17, Error::Kind),
            (7, 1, Error::Reserved),
            (8, 255, Error::Length),
            (15, 2, Error::Stream),
            (31, 1, Error::Reserved),
        ] {
            let mut input = valid;
            input[offset] = value;
            assert_eq!(Header::decode(&input), Err(error));
        }
        assert_eq!(
            Header {
                payload_len: 1276,
                ..audio()
            }
            .encode(),
            Err(Error::Length)
        );
    }

    #[test]
    fn control_limits_and_registry() {
        for kind in (1..=16).filter(|kind| *kind != 7) {
            let header = Header {
                kind,
                payload_len: 4096,
                stream: 0,
                seq: 0,
                timestamp: 0,
            };
            assert_eq!(Header::decode(&header.encode().unwrap()), Ok(header));
            for invalid in [0, 4097] {
                assert_eq!(
                    Header {
                        payload_len: invalid,
                        ..header
                    }
                    .validate(),
                    Err(Error::Length)
                );
            }
            assert_eq!(
                Header {
                    timestamp: 1,
                    ..header
                }
                .validate(),
                Err(Error::Timestamp)
            );
        }
    }

    #[test]
    fn modular_order() {
        assert!(is_forward(u32::MAX, 0));
        assert!(!is_forward(0, u32::MAX));
        assert!(!is_forward(0, 0));
        assert!(!is_forward(0, 1 << 31));
    }
}
