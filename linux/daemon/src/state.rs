//! Persist only non-secret preferences; backend status is deliberately honest.
use crate::backend::{Action, Backend};
use std::fs::{self, OpenOptions};
use std::io::{self, Write};
use std::os::unix::fs::{MetadataExt, OpenOptionsExt};
use std::path::PathBuf;
use wavelink_core::ipc::{error, reply, Command, Request};
use wavelink_core::json::{parse, quote};
use wavelink_core::policy::{AudioConfig, Profile};
use wavelink_platform::audio_worker::Command as AudioCommand;

pub struct State {
    path: PathBuf,
    profile: String,
    config: AudioConfig,
    auto_route: bool,
    reconnect: bool,
    autostart: bool,
    backend: Backend,
    peer_store: crate::peer_store::Store,
}

impl State {
    pub fn load() -> io::Result<Self> {
        let root = std::env::var_os("XDG_CONFIG_HOME")
            .map(PathBuf::from)
            .or_else(|| std::env::var_os("HOME").map(|h| PathBuf::from(h).join(".config")))
            .filter(|p| p.is_absolute())
            .ok_or(io::ErrorKind::NotFound)?;
        fs::create_dir_all(&root)?;
        let dir = root.join("wavelink");
        crate::local::private_dir(&dir)?;
        let path = dir.join("preferences.json");
        let mut state = Self {
            path,
            profile: "balanced".into(),
            config: Profile::Balanced.config(),
            auto_route: false,
            reconnect: false,
            autostart: false,
            backend: Backend::start(),
            peer_store: crate::peer_store::Store::load(&dir)?,
        };
        match fs::symlink_metadata(&state.path) {
            Ok(m) => {
                if !m.is_file()
                    || m.uid() != crate::local::uid()
                    || m.mode() & 0o077 != 0
                    || m.len() > 4096
                {
                    return Err(io::ErrorKind::PermissionDenied.into());
                }
                let bytes = fs::read(&state.path)?;
                if state.restore(&bytes).is_err() {
                    eprintln!("Invalid preferences; retaining safe defaults");
                }
            }
            Err(e) if e.kind() == io::ErrorKind::NotFound => {}
            Err(e) => return Err(e),
        }
        // Reconcile actual unit state; never enable automatically from a file.
        state.autostart = crate::autostart::enabled().unwrap_or(false);
        let _ = state.backend.send(Action::Refresh);
        Ok(state)
    }

    fn restore(&mut self, bytes: &[u8]) -> Result<(), wavelink_core::json::Invalid> {
        use wavelink_core::json::Invalid;
        let v = parse(bytes, 4096)?;
        let o = v.object()?;
        let get = |k| o.get(k).ok_or(Invalid);
        if get("version")?.int()? != 1 || o.len() != 8 {
            return Err(Invalid);
        }
        let profile = get("profile")?.string()?;
        let config = AudioConfig {
            bitrate_kbps: u16::try_from(get("bitrate_kbps")?.int()?).map_err(|_| Invalid)?,
            frame_ms: u16::try_from(get("frame_ms")?.int()?).map_err(|_| Invalid)?,
            buffer_ms: u16::try_from(get("buffer_ms")?.int()?).map_err(|_| Invalid)?,
        };
        if !config.valid()
            || ![
                "economy",
                "balanced",
                "high",
                "low_latency",
                "automatic",
                "custom",
            ]
            .contains(&profile)
        {
            return Err(Invalid);
        }
        let auto_route = get("auto_route")?.boolean()?;
        let reconnect = get("reconnect")?.boolean()?;
        let autostart = get("autostart")?.boolean()?;
        self.config = config;
        self.profile = profile.into();
        self.auto_route = auto_route;
        self.reconnect = reconnect;
        self.autostart = autostart;
        Ok(())
    }

    fn preferences(&self) -> String {
        format!("{{\"version\":1,\"profile\":{},\"bitrate_kbps\":{},\"frame_ms\":{},\"buffer_ms\":{},\"auto_route\":{},\"reconnect\":{},\"autostart\":{}}}",
            quote(&self.profile), self.config.bitrate_kbps, self.config.frame_ms,
            self.config.buffer_ms, self.auto_route, self.reconnect, self.autostart)
    }

    fn save(&self) -> io::Result<()> {
        let tmp = self
            .path
            .with_extension(format!("tmp-{}", std::process::id()));
        let mut f = OpenOptions::new()
            .write(true)
            .create_new(true)
            .mode(0o600)
            .open(&tmp)?;
        let result = (|| {
            f.write_all(self.preferences().as_bytes())?;
            f.sync_all()?;
            fs::rename(&tmp, &self.path)?;
            Ok(())
        })();
        if result.is_err() {
            let _ = fs::remove_file(tmp);
        }
        result
    }

    fn snapshot(&self, include_devices: bool) -> String {
        format!("{{\"state\":{},\"backend_ready\":false,\"sink_available\":{},\"phone\":null,\"rtt_ms\":{},\"level\":null,\"volume\":{},\"muted\":{},\"preferences\":{},\"devices\":{},\"notice\":{}}}",
            quote(self.backend.phase), self.backend.sink,
            self.backend.rtt.map_or("null".into(), |n| n.to_string()),
            self.backend.volume.map_or("null".into(), |n| n.to_string()),
            self.backend.muted.map_or("null".into(), |v| v.to_string()),
            self.preferences(), if include_devices { &self.backend.devices } else { "[]" },
            quote(self.backend.error.unwrap_or("Physical link security and shared contract validation pending")))
    }

    fn submit(&mut self, id: u32, action: Action) -> (String, bool) {
        match self.backend.send(action) {
            Ok(()) => (reply(id, true, r#"{"queued":true}"#), false),
            Err(e) => (error(id, e), false),
        }
    }

    pub fn handle(&mut self, req: Request) -> (String, bool) {
        let id = req.id;
        self.backend.refresh();
        let before = self.preferences();
        let prior_route = self.auto_route;
        let prior_reconnect = self.reconnect;
        let prior_config = self.config;
        let prior_automatic = self.profile == "automatic";
        match req.command {
            Command::Status => return (reply(id, true, &self.snapshot(true)), false),
            Command::Diagnostics => return (reply(id, true, &self.snapshot(false)), false),
            Command::Shutdown => return (reply(id, true, "null"), true),
            Command::List => {
                return (reply(id, true, &self.backend.devices), false);
            }
            Command::Scan(adapter) => return self.submit(id, Action::Scan(adapter)),
            Command::Pair(peer) => return self.submit(id, Action::Pair(peer)),
            Command::Connect(peer) => {
                return self.submit(
                    id,
                    Action::Connect(
                        peer,
                        self.config,
                        self.auto_route,
                        self.reconnect,
                        self.profile == "automatic",
                    ),
                )
            }
            Command::Authorize(peer) => return self.submit(id, Action::Authorize(peer)),
            Command::Forget(peer) => {
                if self.peer_store.forget(&peer).is_err() {
                    return (error(id, "peer_store_write_failed"), false);
                }
                return self.submit(id, Action::Forget(peer));
            }
            Command::Disconnect => return self.submit(id, Action::Disconnect),
            Command::Mute(v) => return self.submit(id, Action::Audio(AudioCommand::Mute(v))),
            Command::Volume(v) => return self.submit(id, Action::Audio(AudioCommand::Volume(v))),
            Command::TestSound => return self.submit(id, Action::Audio(AudioCommand::Tone)),
            Command::Route(v) => return self.submit(id, Action::Audio(AudioCommand::Route(v))),
            Command::SetAutostart(value) => {
                if crate::autostart::set(value).is_err() {
                    return (error(id, "autostart_unavailable"), false);
                }
                self.autostart = value;
            }
            Command::SetAutoRoute(v) => self.auto_route = v,
            Command::SetReconnect(v) => self.reconnect = v,
            Command::SetCustom(c) => {
                self.profile = "custom".into();
                self.config = c;
            }
            Command::SetProfile(p) => {
                self.profile = match p {
                    Profile::Economy => "economy",
                    Profile::Balanced => "balanced",
                    Profile::High => "high",
                    Profile::LowLatency => "low_latency",
                    Profile::Automatic => "automatic",
                }
                .into();
                self.config = p.config();
            }
        }
        if self.save().is_err() {
            let actual_autostart = self.autostart;
            let _ = self.restore(before.as_bytes());
            // Systemd is authoritative even when the preference file fails.
            self.autostart = actual_autostart;
            return (error(id, "preferences_write_failed"), false);
        }
        if prior_config != self.config || prior_automatic != (self.profile == "automatic") {
            let _ = self
                .backend
                .send(Action::Configure(self.config, self.profile == "automatic"));
        }
        if prior_reconnect != self.reconnect {
            let _ = self.backend.send(Action::Reconnect(self.reconnect));
        }
        if prior_route != self.auto_route {
            let _ = self
                .backend
                .send(Action::Audio(AudioCommand::AutoRoute(self.auto_route)));
        }
        (reply(id, true, &self.snapshot(true)), false)
    }
}
