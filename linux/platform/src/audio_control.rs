//! Control plane via PipeWire's PulseAudio compatibility server.
//! Never invoke these blocking functions on the capture/transport worker.
use std::ffi::{c_char, c_int, c_void, CStr, CString};
use std::sync::atomic::{AtomicBool, Ordering};

pub const SINK: &str = "wavelink.speaker";

#[repr(C)]
struct NativeInfo {
    current: [c_char; 256],
    present: c_int,
    volume: c_int,
    muted: c_int,
}

extern "C" {
    fn wl_audio_info(out: *mut NativeInfo) -> c_int;
    fn wl_audio_default(expected: *const c_char, target: *const c_char) -> c_int;
    fn wl_audio_volume(percent: u32) -> c_int;
    fn wl_audio_mute(muted: c_int) -> c_int;
    fn wl_audio_tone(
        cancelled: extern "C" fn(*const c_void) -> c_int,
        user: *const c_void,
    ) -> c_int;
}

#[derive(Clone, Debug, Default)]
pub struct Info {
    pub current: String,
    pub present: bool,
    pub volume: Option<u8>,
    pub muted: Option<bool>,
}

fn result(rc: c_int) -> Result<(), &'static str> {
    if rc == 0 {
        Ok(())
    } else {
        Err("audio_control_unavailable")
    }
}

pub fn info() -> Result<Info, &'static str> {
    let mut native = NativeInfo {
        current: [0; 256],
        present: 0,
        volume: 0,
        muted: 0,
    };
    // SAFETY: native writes a bounded, NUL terminated struct.
    result(unsafe { wl_audio_info(&mut native) })?;
    let current = unsafe { CStr::from_ptr(native.current.as_ptr()) }
        .to_str()
        .map_err(|_| "invalid_sink_name")?
        .to_owned();
    let present = native.present != 0;
    Ok(Info {
        current,
        present,
        volume: present.then_some(native.volume.clamp(0, 100) as u8),
        muted: present.then_some(native.muted != 0),
    })
}

pub fn default_if_current(expected: &str, target: &str) -> Result<(), &'static str> {
    let expected = CString::new(expected).map_err(|_| "invalid_sink_name")?;
    let target = CString::new(target).map_err(|_| "invalid_sink_name")?;
    // SAFETY: both strings remain valid throughout the synchronous call.
    result(unsafe { wl_audio_default(expected.as_ptr(), target.as_ptr()) })
}

pub fn volume(percent: u8) -> Result<(), &'static str> {
    if percent > 100 {
        return Err("invalid_volume");
    }
    // SAFETY: primitive argument.
    result(unsafe { wl_audio_volume(u32::from(percent)) })
}

pub fn mute(muted: bool) -> Result<(), &'static str> {
    // SAFETY: primitive argument.
    result(unsafe { wl_audio_mute(i32::from(muted)) })
}

extern "C" fn cancelled(user: *const c_void) -> c_int {
    // SAFETY: caller holds the AtomicBool through the synchronous call.
    i32::from(unsafe { &*user.cast::<AtomicBool>() }.load(Ordering::Acquire))
}

pub fn tone(cancel: &AtomicBool) -> Result<(), &'static str> {
    // SAFETY: callback context remains valid until the native call returns.
    result(unsafe { wl_audio_tone(cancelled, (cancel as *const AtomicBool).cast()) })
}
