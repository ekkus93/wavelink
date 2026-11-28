//! Minimal RAII wrapper over the system libopus ABI, worker-thread use only.
//! Distro library is provisional until the shared codec version is pinned.
#![deny(unsafe_op_in_unsafe_fn)]

use std::ffi::{c_int, c_uchar, c_void};
use std::ptr::NonNull;

pub const SAMPLE_RATE: c_int = 48_000;
pub const CHANNELS: c_int = 2;
pub const MAX_PACKET: usize = 1275;
const APPLICATION_AUDIO: c_int = 2049;
const SET_BITRATE: c_int = 4002;
const RESET_STATE: c_int = 4028;

#[link(name = "opus")]
extern "C" {
    fn opus_encoder_create(
        fs: c_int,
        channels: c_int,
        application: c_int,
        error: *mut c_int,
    ) -> *mut c_void;
    fn opus_encoder_destroy(st: *mut c_void);
    fn opus_encoder_ctl(st: *mut c_void, request: c_int, ...) -> c_int;
    fn opus_encode(
        st: *mut c_void,
        pcm: *const i16,
        frame_size: c_int,
        data: *mut c_uchar,
        max_data_bytes: c_int,
    ) -> c_int;
    fn opus_decoder_create(fs: c_int, channels: c_int, error: *mut c_int) -> *mut c_void;
    fn opus_decoder_destroy(st: *mut c_void);
    fn opus_decoder_ctl(st: *mut c_void, request: c_int, ...) -> c_int;
    fn opus_decode(
        st: *mut c_void,
        data: *const c_uchar,
        len: c_int,
        pcm: *mut i16,
        frame_size: c_int,
        decode_fec: c_int,
    ) -> c_int;
}

#[derive(Debug, Clone, Copy, Eq, PartialEq)]
pub enum Error {
    InvalidBitrate,
    InvalidFrame,
    InvalidPacket,
    Native(c_int),
}

fn status(code: c_int) -> Result<(), Error> {
    if code == 0 {
        Ok(())
    } else {
        Err(Error::Native(code))
    }
}

pub struct Encoder(NonNull<c_void>);

impl Encoder {
    pub fn new(bitrate_bps: u32) -> Result<Self, Error> {
        let mut error = 0;
        // SAFETY: valid Opus configuration and writable error pointer.
        let ptr =
            unsafe { opus_encoder_create(SAMPLE_RATE, CHANNELS, APPLICATION_AUDIO, &mut error) };
        let encoder = Self(NonNull::new(ptr).ok_or(Error::Native(error))?);
        status(error)?;
        let mut encoder = encoder;
        encoder.set_bitrate(bitrate_bps)?;
        Ok(encoder)
    }

    pub fn set_bitrate(&mut self, bitrate_bps: u32) -> Result<(), Error> {
        if !(32_000..=256_000).contains(&bitrate_bps) {
            return Err(Error::InvalidBitrate);
        }
        // SAFETY: unique live encoder; the documented variadic argument is int.
        status(unsafe { opus_encoder_ctl(self.0.as_ptr(), SET_BITRATE, bitrate_bps as c_int) })
    }

    /// Encode one 10 or 20 ms 48 kHz interleaved stereo frame.
    pub fn encode(&mut self, pcm: &[i16], output: &mut [u8; MAX_PACKET]) -> Result<usize, Error> {
        if !matches!(pcm.len(), 960 | 1920) {
            return Err(Error::InvalidFrame);
        }
        // SAFETY: input contains exactly frame_size * 2 samples; output is
        // writable for max_data_bytes, and encoder access is exclusive.
        let result = unsafe {
            opus_encode(
                self.0.as_ptr(),
                pcm.as_ptr(),
                (pcm.len() / 2) as c_int,
                output.as_mut_ptr(),
                MAX_PACKET as c_int,
            )
        };
        if result <= 0 {
            Err(Error::Native(result))
        } else if result as usize > MAX_PACKET {
            Err(Error::InvalidPacket)
        } else {
            Ok(result as usize)
        }
    }

    pub fn reset(&mut self) -> Result<(), Error> {
        // SAFETY: documented argument-free ctl on unique live encoder.
        status(unsafe { opus_encoder_ctl(self.0.as_ptr(), RESET_STATE) })
    }
}

impl Drop for Encoder {
    fn drop(&mut self) {
        // SAFETY: exactly one owner destroys the live native handle.
        unsafe { opus_encoder_destroy(self.0.as_ptr()) };
    }
}

/// Bench/reference decoder. No microphone or receiver production path.
pub struct BenchDecoder(NonNull<c_void>);

impl BenchDecoder {
    pub fn new() -> Result<Self, Error> {
        let mut error = 0;
        // SAFETY: valid configuration and writable error pointer.
        let ptr = unsafe { opus_decoder_create(SAMPLE_RATE, CHANNELS, &mut error) };
        let decoder = Self(NonNull::new(ptr).ok_or(Error::Native(error))?);
        status(error)?;
        Ok(decoder)
    }

    pub fn decode(&mut self, packet: &[u8], pcm: &mut [i16]) -> Result<usize, Error> {
        if packet.is_empty() || packet.len() > MAX_PACKET {
            return Err(Error::InvalidPacket);
        }
        if !matches!(pcm.len(), 960 | 1920) {
            return Err(Error::InvalidFrame);
        }
        // SAFETY: pointers live across call, writable PCM holds frame_size * 2
        // samples, packet length bounded and decoder access is exclusive.
        let result = unsafe {
            opus_decode(
                self.0.as_ptr(),
                packet.as_ptr(),
                packet.len() as c_int,
                pcm.as_mut_ptr(),
                (pcm.len() / 2) as c_int,
                0,
            )
        };
        if result < 0 {
            Err(Error::Native(result))
        } else if result as usize != pcm.len() / 2 {
            Err(Error::InvalidFrame)
        } else {
            Ok(result as usize)
        }
    }

    pub fn reset(&mut self) -> Result<(), Error> {
        // SAFETY: documented argument-free ctl on unique live decoder.
        status(unsafe { opus_decoder_ctl(self.0.as_ptr(), RESET_STATE) })
    }
}

impl Drop for BenchDecoder {
    fn drop(&mut self) {
        // SAFETY: exactly one owner destroys the live native handle.
        unsafe { opus_decoder_destroy(self.0.as_ptr()) };
    }
}
