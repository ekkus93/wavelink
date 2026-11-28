//! Per-user daemon control plane. Audio/BT backends are not yet attached.
mod backend;
mod local;
mod peer_store;
mod state;

use std::io;
use std::os::unix::net::UnixStream;
use std::time::Duration;
use wavelink_core::ipc::{decode, error, read_line, write_line, MAX_REQUEST};

fn serve(stream: &mut UnixStream, state: &mut state::State) -> io::Result<bool> {
    local::verify_peer(stream)?;
    stream.set_read_timeout(Some(Duration::from_secs(2)))?;
    stream.set_write_timeout(Some(Duration::from_secs(2)))?;
    let bytes = read_line(stream, MAX_REQUEST)?;
    let (reply, shutdown) = match decode(&bytes) {
        Ok(req) => state.handle(req),
        Err(_) => (error(0, "invalid_request"), false),
    };
    write_line(stream, &reply)?;
    Ok(shutdown)
}

fn run() -> io::Result<()> {
    let endpoint = local::Endpoint::bind()?;
    let mut state = state::State::load()?;
    for connection in endpoint.listener.incoming() {
        match connection {
            Ok(mut stream) => match serve(&mut stream, &mut state) {
                Ok(true) => break,
                Ok(false) => {}
                Err(e) => eprintln!("IPC connection rejected: {:?}", e.kind()),
            },
            Err(e) if e.kind() == io::ErrorKind::Interrupted => continue,
            Err(e) => return Err(e),
        }
    }
    Ok(())
}

fn main() {
    if let Err(e) = run() {
        eprintln!("wavelinkd: {e}");
        std::process::exit(1);
    }
}
