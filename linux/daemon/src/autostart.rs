//! Explicitly requested per-user systemd unit enable/disable.
//! No shell, sudo, service start or global system mutation.
use std::io;
use std::process::{Command, ExitStatus, Stdio};
use std::time::{Duration, Instant};

const UNIT: &str = "wavelinkd.service";

fn invoke(action: &str) -> io::Result<ExitStatus> {
    debug_assert!(matches!(action, "enable" | "disable" | "is-enabled"));
    let mut child = Command::new("/usr/bin/systemctl")
        .args(["--user", "--no-pager", "--quiet", action, UNIT])
        .stdin(Stdio::null())
        .stdout(Stdio::null())
        .stderr(Stdio::null())
        .spawn()?;
    let deadline = Instant::now() + Duration::from_secs(2);
    loop {
        match child.try_wait() {
            Ok(Some(status)) => return Ok(status),
            Ok(None) if Instant::now() < deadline => std::thread::sleep(Duration::from_millis(10)),
            _ => {
                let _ = child.kill();
                let _ = child.wait();
                return Err(io::ErrorKind::TimedOut.into());
            }
        }
    }
}

pub fn enabled() -> io::Result<bool> {
    Ok(invoke("is-enabled")?.success())
}

pub fn set(value: bool) -> io::Result<()> {
    if !invoke(if value { "enable" } else { "disable" })?.success() {
        return Err(io::Error::other("systemd user unit operation failed"));
    }
    if enabled()? != value {
        return Err(io::Error::other("systemd user unit state mismatch"));
    }
    Ok(())
}
