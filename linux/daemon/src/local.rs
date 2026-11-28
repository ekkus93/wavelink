//! Linux-only local socket ownership, single instance lock and SO_PEERCRED.
use std::ffi::{c_int, c_uint, c_void};
use std::fs::{self, File, OpenOptions};
use std::io;
use std::os::fd::AsRawFd;
use std::os::unix::fs::{DirBuilderExt, FileTypeExt, MetadataExt, OpenOptionsExt, PermissionsExt};
use std::os::unix::net::{UnixListener, UnixStream};
use std::path::PathBuf;

const SOL_SOCKET: c_int = 1;
const SO_PEERCRED: c_int = 17;
const LOCK_EX: c_int = 2;
const LOCK_NB: c_int = 4;
const O_NOFOLLOW: c_int = 0x20000;

#[repr(C)]
struct Cred {
    pid: c_int,
    uid: c_uint,
    gid: c_uint,
}

extern "C" {
    fn geteuid() -> c_uint;
    fn getsockopt(
        fd: c_int,
        level: c_int,
        name: c_int,
        value: *mut c_void,
        len: *mut c_uint,
    ) -> c_int;
    fn flock(fd: c_int, operation: c_int) -> c_int;
}

pub fn uid() -> u32 {
    // SAFETY: no arguments or side effects.
    unsafe { geteuid() }
}

pub fn verify_peer(stream: &UnixStream) -> io::Result<()> {
    let mut cred = Cred {
        pid: 0,
        uid: 0,
        gid: 0,
    };
    let mut len = std::mem::size_of::<Cred>() as c_uint;
    // SAFETY: live fd, initialized writable credential buffer and length.
    let rc = unsafe {
        getsockopt(
            stream.as_raw_fd(),
            SOL_SOCKET,
            SO_PEERCRED,
            (&mut cred as *mut Cred).cast(),
            &mut len,
        )
    };
    if rc < 0 {
        return Err(io::Error::last_os_error());
    }
    if len as usize != std::mem::size_of::<Cred>() || cred.uid != uid() {
        return Err(io::ErrorKind::PermissionDenied.into());
    }
    Ok(())
}

pub fn private_dir(path: &std::path::Path) -> io::Result<()> {
    match fs::DirBuilder::new().mode(0o700).create(path) {
        Ok(()) => {}
        Err(e) if e.kind() == io::ErrorKind::AlreadyExists => {}
        Err(e) => return Err(e),
    }
    let m = fs::symlink_metadata(path)?;
    if !m.is_dir() || m.uid() != uid() || m.mode() & 0o077 != 0 {
        return Err(io::ErrorKind::PermissionDenied.into());
    }
    Ok(())
}

pub struct Endpoint {
    pub listener: UnixListener,
    path: PathBuf,
    _lock: File,
}

impl Endpoint {
    pub fn bind() -> io::Result<Self> {
        let path = wavelink_core::ipc::socket_path()?;
        let dir = path.parent().ok_or(io::ErrorKind::InvalidInput)?;
        let root = dir.parent().ok_or(io::ErrorKind::InvalidInput)?;
        let m = fs::symlink_metadata(root)?;
        if !m.is_dir() || m.uid() != uid() || m.mode() & 0o077 != 0 || uid() == 0 {
            return Err(io::ErrorKind::PermissionDenied.into());
        }
        private_dir(dir)?;
        let lock = OpenOptions::new()
            .read(true)
            .write(true)
            .create(true)
            .truncate(false)
            .mode(0o600)
            .custom_flags(O_NOFOLLOW)
            .open(dir.join("daemon.lock"))?;
        let m = lock.metadata()?;
        if !m.is_file() || m.uid() != uid() || m.mode() & 0o077 != 0 {
            return Err(io::ErrorKind::PermissionDenied.into());
        }
        // SAFETY: live lock fd; held until Endpoint is dropped.
        if unsafe { flock(lock.as_raw_fd(), LOCK_EX | LOCK_NB) } < 0 {
            return Err(io::Error::last_os_error());
        }
        match fs::symlink_metadata(&path) {
            Ok(m) if m.file_type().is_socket() && m.uid() == uid() => fs::remove_file(&path)?,
            Ok(_) => return Err(io::ErrorKind::PermissionDenied.into()),
            Err(e) if e.kind() == io::ErrorKind::NotFound => {}
            Err(e) => return Err(e),
        }
        let listener = UnixListener::bind(&path)?;
        if let Err(e) = fs::set_permissions(&path, fs::Permissions::from_mode(0o600)) {
            let _ = fs::remove_file(&path);
            return Err(e);
        }
        Ok(Self {
            listener,
            path,
            _lock: lock,
        })
    }
}

impl Drop for Endpoint {
    fn drop(&mut self) {
        let _ = fs::remove_file(&self.path);
    }
}
