//! Authorization records are bound to an OS-verified bond incarnation, not
//! just an address. No key material is stored. The platform must supply an
//! opaque, non-secret stable evidence identifier or refuse persisted approval.
use crate::identity::Peer;
use crate::json::{parse, quote, Invalid, Value};
use std::collections::BTreeMap;

const MAX_PEERS: usize = 32;
pub const MAX_STORE_BYTES: usize = 16384;

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Approval {
    pub peer: Peer,
    pub bond_id: String,
    pub label: String,
}

#[derive(Clone, Default, Debug)]
pub struct Peers {
    records: BTreeMap<Peer, Approval>,
}

fn valid_bond_id(s: &str) -> bool {
    // Not a Bluetooth link key, PIN, name, or MAC. Only the trusted OS
    // verifier supplies this opaque incarnation ID.
    (16..=128).contains(&s.len())
        && s.bytes()
            .all(|b| b.is_ascii_alphanumeric() || matches!(b, b'-' | b'_'))
}

fn valid_label(s: &str) -> bool {
    s.len() <= 64 && !s.chars().any(char::is_control)
}

impl Peers {
    /// The caller must have verified the current secure OS bond and obtained
    /// explicit application approval. A pending or unauthenticated peer must
    /// never reach this method.
    pub fn approve(&mut self, record: Approval) -> Result<(), Invalid> {
        if !valid_bond_id(&record.bond_id)
            || !valid_label(&record.label)
            || (self.records.len() >= MAX_PEERS && !self.records.contains_key(&record.peer))
        {
            return Err(Invalid);
        }
        self.records.insert(record.peer.clone(), record);
        Ok(())
    }

    pub fn authorized(&self, peer: &Peer, current_bond_id: Option<&str>) -> bool {
        self.records
            .get(peer)
            .is_some_and(|r| current_bond_id == Some(r.bond_id.as_str()))
    }

    pub fn forget(&mut self, peer: &Peer) -> bool {
        self.records.remove(peer).is_some()
    }

    /// Reconcile only with authoritative OS evidence. A missing/changed bond
    /// revokes stale trust. On transient DBus failure do NOT pass None here;
    /// suspend and fail closed until the evidence can be read.
    pub fn reconcile(&mut self, peer: &Peer, current_bond_id: Option<&str>) -> bool {
        if self.authorized(peer, current_bond_id) {
            return false;
        }
        self.forget(peer)
    }

    pub fn rename(&mut self, peer: &Peer, label: &str) -> Result<(), Invalid> {
        if !valid_label(label) {
            return Err(Invalid);
        }
        self.records.get_mut(peer).ok_or(Invalid)?.label = label.to_owned();
        Ok(())
    }

    pub fn encode(&self) -> String {
        let entries: Vec<_> = self
            .records
            .values()
            .map(|r| {
                format!(
                    "{{\"peer\":{},\"bond_id\":{},\"label\":{}}}",
                    quote(&r.peer.id()),
                    quote(&r.bond_id),
                    quote(&r.label)
                )
            })
            .collect();
        format!("{{\"version\":1,\"peers\":[{}]}}", entries.join(","))
    }

    pub fn decode(bytes: &[u8]) -> Result<Self, Invalid> {
        let value = parse(bytes, MAX_STORE_BYTES)?;
        let root = value.object()?;
        if root.len() != 2 || root.get("version").ok_or(Invalid)?.int()? != 1 {
            return Err(Invalid);
        }
        let Value::Array(entries) = root.get("peers").ok_or(Invalid)? else {
            return Err(Invalid);
        };
        if entries.len() > MAX_PEERS {
            return Err(Invalid);
        }
        let mut result = Self::default();
        for item in entries {
            let o = item.object()?;
            if o.len() != 3 {
                return Err(Invalid);
            }
            let peer = Peer::parse(o.get("peer").ok_or(Invalid)?.string()?)?;
            if result.records.contains_key(&peer) {
                return Err(Invalid);
            }
            result.approve(Approval {
                peer,
                bond_id: o.get("bond_id").ok_or(Invalid)?.string()?.into(),
                label: o.get("label").ok_or(Invalid)?.string()?.into(),
            })?;
        }
        Ok(result)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn record() -> Approval {
        Approval {
            peer: Peer::parse("11:22:33:44:55:66/AA:BB:CC:DD:EE:FF").unwrap(),
            bond_id: "verified-bond-incarnation-1".into(),
            label: "Phone".into(),
        }
    }

    #[test]
    fn round_trip_and_revoke_changed_bond() {
        let a = record();
        let mut p = Peers::default();
        assert!(!p.authorized(&a.peer, Some(&a.bond_id)));
        p.approve(a.clone()).unwrap();
        p.rename(&a.peer, "Renamed phone").unwrap();
        let mut decoded = Peers::decode(p.encode().as_bytes()).unwrap();
        assert!(decoded.authorized(&a.peer, Some(&a.bond_id)));
        assert!(!decoded.authorized(&a.peer, None));
        assert!(decoded.reconcile(&a.peer, Some("verified-bond-incarnation-2")));
        assert!(!decoded.authorized(&a.peer, Some(&a.bond_id)));
        assert!(!decoded.forget(&a.peer));
    }

    #[test]
    fn malformed_and_duplicate_fail_closed() {
        let mut p = Peers::default();
        let mut a = record();
        a.bond_id = "weak".into();
        assert!(p.approve(a).is_err());
        p.approve(record()).unwrap();
        let encoded = p.encode();
        let entry = encoded
            .split_once('[')
            .unwrap()
            .1
            .split_once(']')
            .unwrap()
            .0;
        let duplicated = format!("{{\"version\":1,\"peers\":[{entry},{entry}]}}");
        assert!(Peers::decode(duplicated.as_bytes()).is_err());
        assert!(Peers::decode(br#"{"version":2,"peers":[]}"#).is_err());
        assert!(Peers::decode(br#"{"version":1,"peers":[],"extra":1}"#).is_err());
    }
}
