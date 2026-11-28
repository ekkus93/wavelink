//! Linux native adapters. Connection candidate is not application approval.
#![deny(unsafe_op_in_unsafe_fn)]
pub mod audio_control;
pub mod audio_worker;
pub mod live;

use std::ffi::{c_char, c_int, c_void, CStr, CString};
use std::fs::File;
use std::os::fd::FromRawFd;
use std::ptr::NonNull;
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::Arc;
use wavelink_core::pcm_ring::{stereo_ring, Consumer, Producer};

extern "C" {
    fn wl_sink_start(
        cb: extern "C" fn(*mut c_void, *const i16, usize),
        user: *mut c_void,
    ) -> *mut c_void;
    fn wl_sink_state(handle: *mut c_void) -> c_int;
    fn wl_sink_stop(handle: *mut c_void);
    fn wl_rfcomm_candidate(local: *const c_char, remote: *const c_char) -> c_int;
    fn wl_adapters(
        cb: extern "C" fn(*mut c_void, *const c_char, *const c_char, bool),
        user: *mut c_void,
    ) -> c_int;
    fn wl_scan(local: *const c_char, duration_ms: u32) -> c_int;
    fn wl_pair(local: *const c_char, remote: *const c_char) -> c_int;
    fn wl_devices(
        cb: extern "C" fn(*mut c_void, *const c_char, *const c_char, *const c_char, bool, bool),
        user: *mut c_void,
    ) -> c_int;
}

struct Capture {
    producer: Producer,
    dropped: Arc<AtomicU64>,
}

extern "C" fn on_pcm(user: *mut c_void, pcm: *const i16, count: usize) {
    // SAFETY: native callback guarantees valid aligned slice and one RT
    // producer, while Sink owns Capture until native stream is destroyed.
    let capture = unsafe { &mut *user.cast::<Capture>() };
    let samples = unsafe { std::slice::from_raw_parts(pcm, count) };
    let accepted = capture.producer.push(samples).unwrap_or(0);
    capture
        .dropped
        .fetch_add((count / 2 - accepted) as u64, Ordering::Relaxed);
}

pub struct Sink {
    handle: NonNull<c_void>,
    _capture: Box<Capture>,
    dropped: Arc<AtomicU64>,
}

impl Sink {
    /// Call only after secure connection and explicit application approval.
    /// Worker reads from the ring; overflow must trigger discontinuity reset.
    pub fn start(capacity_frames: usize) -> Result<(Self, Consumer), &'static str> {
        let (producer, consumer) =
            stereo_ring(capacity_frames).ok_or("invalid PCM ring capacity")?;
        let dropped = Arc::new(AtomicU64::new(0));
        let mut capture = Box::new(Capture {
            producer,
            dropped: Arc::clone(&dropped),
        });
        // SAFETY: stable boxed context; native stop synchronizes teardown.
        let handle = unsafe { wl_sink_start(on_pcm, (&mut *capture as *mut Capture).cast()) };
        let handle = NonNull::new(handle).ok_or("PipeWire sink creation failed")?;
        Ok((
            Self {
                handle,
                _capture: capture,
                dropped,
            },
            consumer,
        ))
    }

    /// 0 connecting, 1 paused/ready, 2 streaming, negative error.
    pub fn state(&self) -> i32 {
        // SAFETY: handle remains live while borrowed.
        unsafe { wl_sink_state(self.handle.as_ptr()) }
    }

    pub fn dropped_frames(&self) -> u64 {
        self.dropped.load(Ordering::Relaxed)
    }
}

impl Drop for Sink {
    fn drop(&mut self) {
        // SAFETY: stop destroys stream and joins native loop before Capture drops.
        unsafe { wl_sink_stop(self.handle.as_ptr()) }
    }
}

#[derive(Debug)]
pub struct Device {
    pub address: String,
    pub adapter_path: String,
    pub alias: String,
    pub paired: bool,
    pub bonded: bool,
}

extern "C" fn device(
    user: *mut c_void,
    address: *const c_char,
    adapter: *const c_char,
    alias: *const c_char,
    paired: bool,
    bonded: bool,
) {
    // SAFETY: native caller supplies NUL-terminated strings and the synchronous
    // callback is the sole mutable owner of the Vec during this call.
    let out = unsafe { &mut *user.cast::<Vec<Device>>() };
    let read = |p| unsafe { CStr::from_ptr(p) }.to_string_lossy().into_owned();
    out.push(Device {
        address: read(address),
        adapter_path: read(adapter),
        alias: read(alias),
        paired,
        bonded,
    });
}

/// Existing BlueZ devices, bounded snapshot; does not initiate discovery.
pub fn devices() -> Result<Vec<Device>, i32> {
    let mut out = Vec::new();
    // SAFETY: context lives for synchronous C call.
    let result = unsafe { wl_devices(device, (&mut out as *mut Vec<Device>).cast()) };
    if result < 0 {
        Err(result)
    } else {
        Ok(out)
    }
}

/// Returns a high-security, bonded RFCOMM socket candidate, NOT proof of
/// first-use identity or application authorization. Blocking SDP: invoke on
/// a dedicated worker. No insecure fallback. Caller owns/ closes the fd.
pub fn rfcomm_candidate(local: &str, phone: &str) -> Result<File, i32> {
    let local = CString::new(local).map_err(|_| -2)?;
    let phone = CString::new(phone).map_err(|_| -2)?;
    // SAFETY: NUL terminated strings live across call; successful fd is owned.
    let fd = unsafe { wl_rfcomm_candidate(local.as_ptr(), phone.as_ptr()) };
    if fd < 0 {
        Err(fd)
    } else {
        Ok(unsafe { File::from_raw_fd(fd) })
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn rejects_invalid_addresses_without_hardware() {
        assert_eq!(
            rfcomm_candidate("bad", "00:00:00:00:00:00").unwrap_err(),
            -2
        );
        assert_eq!(
            rfcomm_candidate("00:00:00:00:00:00", "bad").unwrap_err(),
            -2
        );
    }
}

#[derive(Debug)]
pub struct Adapter {
    pub address: String,
    pub path: String,
    pub powered: bool,
}

extern "C" fn adapter(user: *mut c_void, addr: *const c_char, path: *const c_char, powered: bool) {
    // SAFETY: synchronous callback, valid borrowed C strings and Vec.
    let out = unsafe { &mut *user.cast::<Vec<Adapter>>() };
    let read = |p| unsafe { CStr::from_ptr(p) }.to_string_lossy().into_owned();
    out.push(Adapter {
        address: read(addr),
        path: read(path),
        powered,
    });
}

pub fn adapters() -> Result<Vec<Adapter>, i32> {
    let mut out = Vec::new();
    // SAFETY: callback completes before this call returns.
    let result = unsafe { wl_adapters(adapter, (&mut out as *mut Vec<Adapter>).cast()) };
    if result < 0 {
        Err(result)
    } else {
        Ok(out)
    }
}

/// Blocking bounded discovery lease; call on a worker.
pub fn scan(local: &wavelink_core::identity::Address, duration_ms: u32) -> Result<(), i32> {
    let local = CString::new(local.as_str()).map_err(|_| -2)?;
    // SAFETY: C string remains valid for entire call.
    let result = unsafe { wl_scan(local.as_ptr(), duration_ms) };
    if result < 0 {
        Err(result)
    } else {
        Ok(())
    }
}

/// Explicit OS pairing only, not evidence of MITM-protected first use.
pub fn pair(peer: &wavelink_core::identity::Peer) -> Result<(), i32> {
    let local = CString::new(peer.adapter.as_str()).map_err(|_| -2)?;
    let remote = CString::new(peer.phone.as_str()).map_err(|_| -2)?;
    // SAFETY: both C strings remain valid for entire call.
    let result = unsafe { wl_pair(local.as_ptr(), remote.as_ptr()) };
    if result < 0 {
        Err(result)
    } else {
        Ok(())
    }
}
