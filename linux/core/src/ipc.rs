//! Versioned bounded newline-delimited JSON over a per-user Unix socket.
//! Each connection serves one request; clients poll snapshots for now.
use crate::identity::{Address, Peer};
use crate::json::{parse, quote, Invalid};
use crate::policy::{AudioConfig, Profile};
use std::io::{self, Read, Write};
use std::os::unix::net::UnixStream;
use std::path::PathBuf;
use std::time::{Duration, Instant};

pub const MAX_REQUEST: usize = 4096;
pub const MAX_REPLY: usize = 16384;

pub fn socket_path() -> io::Result<PathBuf> {
    let root = std::env::var_os("XDG_RUNTIME_DIR")
        .map(PathBuf::from)
        .filter(|p| p.is_absolute())
        .ok_or_else(|| io::Error::new(io::ErrorKind::NotFound, "XDG_RUNTIME_DIR unavailable"))?;
    Ok(root.join("wavelink").join("daemon.sock"))
}

pub fn read_line(io: &mut impl Read, limit: usize) -> io::Result<Vec<u8>> {
    let mut bytes = Vec::new();
    let mut b = [0];
    loop {
        io.read_exact(&mut b)?;
        if b[0] == b'\n' {
            return Ok(bytes);
        }
        if bytes.len() >= limit {
            return Err(io::ErrorKind::InvalidData.into());
        }
        bytes.push(b[0]);
    }
}

/// A total per-request deadline, not a timeout refreshed by every byte.
/// Prevents a slow same-user client from occupying the single IPC owner.
pub fn read_socket_line(
    stream: &mut UnixStream,
    limit: usize,
    timeout: Duration,
) -> io::Result<Vec<u8>> {
    let deadline = Instant::now() + timeout;
    let mut bytes = Vec::new();
    let mut chunk = [0; 512];
    loop {
        let remaining = deadline.saturating_duration_since(Instant::now());
        if remaining.is_zero() {
            return Err(io::ErrorKind::TimedOut.into());
        }
        stream.set_read_timeout(Some(remaining))?;
        let n = match stream.read(&mut chunk) {
            Ok(0) => return Err(io::ErrorKind::UnexpectedEof.into()),
            Ok(n) => n,
            Err(e) if e.kind() == io::ErrorKind::Interrupted => continue,
            Err(e) => return Err(e),
        };
        if let Some(end) = chunk[..n].iter().position(|b| *b == b'\n') {
            if bytes.len() + end > limit || end + 1 != n {
                return Err(io::ErrorKind::InvalidData.into());
            }
            bytes.extend_from_slice(&chunk[..end]);
            return Ok(bytes);
        }
        if bytes.len() + n > limit {
            return Err(io::ErrorKind::InvalidData.into());
        }
        bytes.extend_from_slice(&chunk[..n]);
    }
}

pub fn write_line(io: &mut impl Write, line: &str) -> io::Result<()> {
    if line.contains('\n') || line.len() > MAX_REPLY {
        return Err(io::ErrorKind::InvalidData.into());
    }
    io.write_all(line.as_bytes())?;
    io.write_all(b"\n")?;
    io.flush()
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum Command {
    Status,
    SetProfile(Profile),
    SetCustom(AudioConfig),
    SetAutoRoute(bool),
    SetReconnect(bool),
    SetAutostart(bool),
    Disconnect,
    Diagnostics,
    Shutdown,
    List,
    Scan(Option<Address>),
    Pair(Peer),
    Connect(Peer),
    Authorize(Peer),
    Forget(Peer),
    Mute(bool),
    Volume(u8),
    TestSound,
    Route(String),
}

pub struct Request {
    pub id: u32,
    pub command: Command,
}

fn profile(name: &str) -> Result<Profile, Invalid> {
    match name {
        "economy" => Ok(Profile::Economy),
        "balanced" => Ok(Profile::Balanced),
        "high" => Ok(Profile::High),
        "low_latency" => Ok(Profile::LowLatency),
        "automatic" => Ok(Profile::Automatic),
        _ => Err(Invalid),
    }
}

pub fn decode(bytes: &[u8]) -> Result<Request, Invalid> {
    let value = parse(bytes, MAX_REQUEST)?;
    let o = value.object()?;
    if o.keys()
        .any(|k| !["version", "id", "command", "arg"].contains(&k.as_str()))
        || o.get("version").ok_or(Invalid)?.int()? != 1
    {
        return Err(Invalid);
    }
    let id = u32::try_from(o.get("id").ok_or(Invalid)?.int()?).map_err(|_| Invalid)?;
    let name = o.get("command").ok_or(Invalid)?.string()?;
    let arg = o.get("arg");
    let command = match name {
        "status" if arg.is_none() => Command::Status,
        "disconnect" if arg.is_none() => Command::Disconnect,
        "diagnostics" if arg.is_none() => Command::Diagnostics,
        "shutdown" if arg.is_none() => Command::Shutdown,
        "profile" => Command::SetProfile(profile(arg.ok_or(Invalid)?.string()?)?),
        "auto_route" => Command::SetAutoRoute(arg.ok_or(Invalid)?.boolean()?),
        "reconnect" => Command::SetReconnect(arg.ok_or(Invalid)?.boolean()?),
        "autostart" => Command::SetAutostart(arg.ok_or(Invalid)?.boolean()?),
        "custom" => {
            let a = arg.ok_or(Invalid)?.object()?;
            if a.len() != 3 {
                return Err(Invalid);
            }
            let integer = |k| -> Result<u16, Invalid> {
                u16::try_from(a.get(k).ok_or(Invalid)?.int()?).map_err(|_| Invalid)
            };
            let config = AudioConfig {
                bitrate_kbps: integer("bitrate_kbps")?,
                frame_ms: integer("frame_ms")?,
                buffer_ms: integer("buffer_ms")?,
            };
            if !config.valid() {
                return Err(Invalid);
            }
            Command::SetCustom(config)
        }
        "list" if arg.is_none() => Command::List,
        "scan" => Command::Scan(arg.map(|v| Address::parse(v.string()?)).transpose()?),
        "pair" => Command::Pair(Peer::parse(arg.ok_or(Invalid)?.string()?)?),
        "connect" => Command::Connect(Peer::parse(arg.ok_or(Invalid)?.string()?)?),
        "authorize" => Command::Authorize(Peer::parse(arg.ok_or(Invalid)?.string()?)?),
        "forget" => Command::Forget(Peer::parse(arg.ok_or(Invalid)?.string()?)?),
        "mute" => Command::Mute(arg.ok_or(Invalid)?.boolean()?),
        "volume" => {
            let value = u8::try_from(arg.ok_or(Invalid)?.int()?).map_err(|_| Invalid)?;
            if value > 100 {
                return Err(Invalid);
            }
            Command::Volume(value)
        }
        "test_sound" if arg.is_none() => Command::TestSound,
        "route" => {
            let value = arg.ok_or(Invalid)?.string()?;
            if value.is_empty() || value.len() > 128 || value.chars().any(char::is_control) {
                return Err(Invalid);
            }
            Command::Route(value.into())
        }
        _ => return Err(Invalid),
    };
    Ok(Request { id, command })
}

pub fn request(id: u32, command: &str, arg: Option<&str>) -> String {
    let arg = arg.map_or(String::new(), |v| format!(",\"arg\":{v}"));
    format!(
        "{{\"version\":1,\"id\":{id},\"command\":{}{arg}}}",
        quote(command)
    )
}

pub fn reply(id: u32, ok: bool, body: &str) -> String {
    format!("{{\"version\":1,\"id\":{id},\"ok\":{ok},\"result\":{body}}}")
}

pub fn error(id: u32, code: &str) -> String {
    reply(id, false, &format!("{{\"code\":{}}}", quote(code)))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn total_read_deadline() {
        let (mut client, mut server) = UnixStream::pair().unwrap();
        let sender = std::thread::spawn(move || {
            for _ in 0..20 {
                if client.write_all(b"x").is_err() {
                    break;
                }
                std::thread::sleep(Duration::from_millis(20));
            }
        });
        let start = Instant::now();
        let err = read_socket_line(&mut server, 4096, Duration::from_millis(100)).unwrap_err();
        assert!(matches!(
            err.kind(),
            io::ErrorKind::TimedOut | io::ErrorKind::WouldBlock
        ));
        assert!(start.elapsed() < Duration::from_millis(350));
        drop(server);
        sender.join().unwrap();
    }

    #[test]
    fn commands_and_bounds() {
        let r = decode(request(7, "profile", Some("\"balanced\"")).as_bytes()).unwrap();
        assert_eq!(r.id, 7);
        assert_eq!(r.command, Command::SetProfile(Profile::Balanced));
        assert!(decode(br#"{"version":2,"id":1,"command":"status"}"#).is_err());
        assert!(decode(br#"{"version":1,"id":1,"command":"status","arg":null}"#).is_err());
        assert!(decode(br#"{"version":1,"id":1,"command":"custom","arg":{"bitrate_kbps":32,"frame_ms":15,"buffer_ms":60}}"#).is_err());
        assert!(read_line(&mut &b"12345\n"[..], 4).is_err());
        assert_eq!(read_line(&mut &b"1234\n"[..], 4).unwrap(), b"1234");
    }
}
