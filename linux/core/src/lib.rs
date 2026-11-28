//! Phase 1 host primitives. No hardware or authorization claims.
#![forbid(unsafe_code)]

pub mod audio_queue;
pub mod decoder;
pub mod framing;
pub mod policy;
pub mod pcm_ring;
pub mod session;
pub mod writer;
