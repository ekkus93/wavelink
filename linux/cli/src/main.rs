use std::io;
use std::os::unix::net::UnixStream;
use std::time::Duration;
use wavelink_core::ipc::{read_line, request, socket_path, write_line, MAX_REPLY};
use wavelink_core::json::{parse, quote};

fn run(args: &[String]) -> Result<bool, Box<dyn std::error::Error>> {
    let (command, arg) = match args {
        [cmd]
            if [
                "status",
                "diagnostics",
                "disconnect",
                "shutdown",
                "scan",
                "list",
                "test_sound",
            ]
            .contains(&cmd.as_str()) =>
        {
            (cmd.as_str(), None)
        }
        [cmd, value]
            if [
                "profile",
                "connect",
                "pair",
                "authorize",
                "forget",
                "route",
                "scan",
            ]
            .contains(&cmd.as_str()) =>
        {
            (cmd.as_str(), Some(quote(value)))
        }
        [cmd, value]
            if ["auto_route", "reconnect", "autostart", "mute"].contains(&cmd.as_str())
                && ["true", "false"].contains(&value.as_str()) =>
        {
            (cmd.as_str(), Some(value.clone()))
        }
        [cmd, value] if cmd == "volume" && value.parse::<u8>().is_ok_and(|n| n <= 100) => {
            (cmd.as_str(), Some(value.clone()))
        }
        [cmd, bitrate, frame, buffer] if cmd == "custom" => {
            let b: u16 = bitrate.parse()?;
            let f: u16 = frame.parse()?;
            let q: u16 = buffer.parse()?;
            (
                "custom",
                Some(format!(
                    "{{\"bitrate_kbps\":{b},\"frame_ms\":{f},\"buffer_ms\":{q}}}"
                )),
            )
        }
        _ => return Err("invalid command; use --help".into()),
    };
    let mut socket = UnixStream::connect(socket_path()?)?;
    socket.set_read_timeout(Some(Duration::from_secs(3)))?;
    socket.set_write_timeout(Some(Duration::from_secs(3)))?;
    write_line(&mut socket, &request(1, command, arg.as_deref()))?;
    let bytes = read_line(&mut socket, MAX_REPLY)?;
    let response =
        parse(&bytes, MAX_REPLY).map_err(|_| io::Error::from(io::ErrorKind::InvalidData))?;
    let o = response
        .object()
        .map_err(|_| io::Error::from(io::ErrorKind::InvalidData))?;
    let invalid = || io::Error::from(io::ErrorKind::InvalidData);
    if o.get("id")
        .ok_or_else(invalid)?
        .int()
        .map_err(|_| invalid())?
        != 1
        || o.get("version")
            .ok_or_else(invalid)?
            .int()
            .map_err(|_| invalid())?
            != 1
    {
        return Err(invalid().into());
    }
    let ok = o
        .get("ok")
        .ok_or_else(invalid)?
        .boolean()
        .map_err(|_| invalid())?;
    println!("{}", std::str::from_utf8(&bytes)?);
    Ok(ok)
}

fn main() {
    let args: Vec<String> = std::env::args().skip(1).collect();
    match args.first().map(String::as_str) {
        Some("--version") => println!("wavelinkctl {}", env!("CARGO_PKG_VERSION")),
        Some("--help") | None => println!("Usage: wavelinkctl status|diagnostics|disconnect|shutdown|profile NAME|custom KBPS FRAME_MS BUFFER_MS|auto_route BOOL|reconnect BOOL|autostart BOOL|scan [ADAPTER_MAC]|list|pair ADAPTER_MAC/PHONE_MAC|authorize ID|connect ID|forget ID|route ID|mute BOOL|volume PERCENT|test_sound\nOutput: versioned JSON. Device commands queue work; status reports operation outcome. Physical connection remains security-gated."),
        _ => match run(&args) {
            Ok(true) => {}
            Ok(false) => std::process::exit(3),
            Err(e) => {
                eprintln!("wavelinkctl: {e}");
                std::process::exit(2);
            }
        },
    }
}
