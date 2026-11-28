//! Phase 1 host primitives.
#![forbid(unsafe_code)]

pub mod adaptive;
pub mod audio_queue;
pub mod decoder;
pub mod framing;
pub mod host_wire;
pub mod identity;
pub mod ipc;
pub mod json;
pub mod pcm_ring;
pub mod peers;
pub mod policy;
pub mod recovery;
pub mod session;
pub mod wire;
pub mod writer;
