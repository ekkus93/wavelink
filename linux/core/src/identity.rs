//! Normalized adapter + peer address identity, never a display name.
use crate::json::Invalid;

#[derive(Clone, Debug, Eq, Ord, PartialEq, PartialOrd)]
pub struct Address(String);

impl Address {
    pub fn parse(s: &str) -> Result<Self, Invalid> {
        if s.len() != 17
            || !s.bytes().enumerate().all(|(i, b)| {
                if i % 3 == 2 {
                    b == b':'
                } else {
                    b.is_ascii_hexdigit()
                }
            })
        {
            return Err(Invalid);
        }
        let normalized = s.to_ascii_uppercase();
        if normalized == "00:00:00:00:00:00" || normalized == "FF:FF:FF:FF:FF:FF" {
            return Err(Invalid);
        }
        Ok(Self(normalized))
    }

    pub fn as_str(&self) -> &str {
        &self.0
    }

    pub fn suffix(&self) -> &str {
        &self.0[12..]
    }
}

#[derive(Clone, Debug, Eq, Ord, PartialEq, PartialOrd)]
pub struct Peer {
    pub adapter: Address,
    pub phone: Address,
}

impl Peer {
    pub fn parse(id: &str) -> Result<Self, Invalid> {
        let (adapter, phone) = id.split_once('/').ok_or(Invalid)?;
        let adapter = Address::parse(adapter)?;
        let phone = Address::parse(phone)?;
        if adapter == phone {
            return Err(Invalid);
        }
        Ok(Self { adapter, phone })
    }

    pub fn id(&self) -> String {
        format!("{}/{}", self.adapter.as_str(), self.phone.as_str())
    }

    pub fn redacted(&self) -> String {
        format!("…/…:{}", self.phone.suffix())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn stable_identity() {
        let p = Peer::parse("11:22:33:44:55:66/aa:bb:cc:dd:ee:ff").unwrap();
        assert_eq!(p.id(), "11:22:33:44:55:66/AA:BB:CC:DD:EE:FF");
        assert_eq!(p.redacted(), "…/…:EE:FF");
        assert!(Peer::parse("phone").is_err());
        assert!(Peer::parse("11:22:33:44:55:66/11:22:33:44:55:66").is_err());
    }
}
