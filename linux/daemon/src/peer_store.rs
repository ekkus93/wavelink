//! Restrictive atomic persistence for already verified approvals.
use std::fs::{self, File, OpenOptions};
use std::io::{self, Write};
use std::os::unix::fs::{MetadataExt, OpenOptionsExt};
use std::path::{Path, PathBuf};
use wavelink_core::identity::Peer;
#[cfg(test)]
use wavelink_core::peers::Approval;
use wavelink_core::peers::{Peers, MAX_STORE_BYTES};

pub struct Store {
    path: PathBuf,
    peers: Peers,
}

impl Store {
    pub fn load(dir: &Path) -> io::Result<Self> {
        crate::local::private_dir(dir)?;
        let path = dir.join("approved-peers.json");
        let peers = match fs::symlink_metadata(&path) {
            Ok(m) => {
                if !m.is_file()
                    || m.uid() != crate::local::uid()
                    || m.mode() & 0o077 != 0
                    || m.len() > MAX_STORE_BYTES as u64
                {
                    return Err(io::ErrorKind::PermissionDenied.into());
                }
                Peers::decode(&fs::read(&path)?).map_err(|_| io::ErrorKind::InvalidData)?
            }
            Err(e) if e.kind() == io::ErrorKind::NotFound => Peers::default(),
            Err(e) => return Err(e),
        };
        Ok(Self { path, peers })
    }

    fn replace(&mut self, next: Peers) -> io::Result<()> {
        let tmp = self
            .path
            .with_extension(format!("tmp-{}", std::process::id()));
        let mut file = OpenOptions::new()
            .write(true)
            .create_new(true)
            .mode(0o600)
            .open(&tmp)?;
        let result = (|| {
            file.write_all(next.encode().as_bytes())?;
            file.sync_all()?;
            fs::rename(&tmp, &self.path)?;
            // Rename is the commit point; update memory even if directory
            // fsync fails. No false rollback of a committed trust mutation.
            self.peers = next;
            File::open(self.path.parent().ok_or(io::ErrorKind::InvalidInput)?)?.sync_all()
        })();
        if result.is_err() {
            let _ = fs::remove_file(tmp);
        }
        result
    }

    pub fn forget(&mut self, peer: &Peer) -> io::Result<bool> {
        let mut next = self.peers.clone();
        if !next.forget(peer) {
            return Ok(false);
        }
        self.replace(next)?;
        Ok(true)
    }

    // Production creation remains disabled until an actual authenticated
    // bond-incarnation verifier is available. Used by regression tests.
    #[cfg(test)]
    fn approve(&mut self, approval: Approval) -> io::Result<()> {
        let mut next = self.peers.clone();
        next.approve(approval)
            .map_err(|_| io::ErrorKind::InvalidData)?;
        self.replace(next)
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::os::unix::fs::PermissionsExt;

    #[test]
    fn private_atomic_store_and_forget() {
        let base = std::env::temp_dir().join(format!("wavelink-peer-test-{}", std::process::id()));
        let _ = fs::remove_dir_all(&base);
        let p = Peer::parse("11:22:33:44:55:66/AA:BB:CC:DD:EE:FF").unwrap();
        let mut store = Store::load(&base).unwrap();
        store
            .approve(Approval {
                peer: p.clone(),
                bond_id: "verified-bond-incarnation-1".into(),
                label: "phone".into(),
            })
            .unwrap();
        let path = base.join("approved-peers.json");
        assert_eq!(
            fs::metadata(&path).unwrap().permissions().mode() & 0o777,
            0o600
        );
        drop(store);
        let mut store = Store::load(&base).unwrap();
        assert!(store.forget(&p).unwrap());
        assert!(!Store::load(&base).unwrap().forget(&p).unwrap());
        fs::remove_dir_all(base).unwrap();
    }
}
