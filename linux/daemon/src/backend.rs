//! Dedicated backend owner. BlueZ calls never block the local IPC thread.
//! Physical streaming is gated until the shared contract and security proof
//! have been validated. The session loop is compiled, not a fake success.
use std::fs::File;
use std::io::{Read, Write};
use std::sync::mpsc::{self, Receiver, SyncSender, TrySendError};
use std::sync::Arc;
use std::time::{Duration, Instant};
use wavelink_core::adaptive::{Adaptive, Sample};
use wavelink_core::host_wire::Event;
use wavelink_core::identity::{Address, Peer};
use wavelink_core::json::quote;
use wavelink_core::policy::AudioConfig;
use wavelink_core::recovery::{Attempt, Phase, Recovery};
use wavelink_core::session::State;
use wavelink_engine::Engine;
use wavelink_platform::audio_worker::{Command as AudioCommand, Worker as AudioWorker};
use wavelink_platform::live::{Error as LiveError, LiveSession};

pub enum Action {
    Refresh,
    Scan(Option<Address>),
    Pair(Peer),
    Connect(Peer, AudioConfig, bool, bool, bool),
    Configure(AudioConfig, bool),
    Reconnect(bool),
    Audio(AudioCommand),
    Authorize(Peer),
    Forget(Peer),
    Disconnect,
}

struct ResultUpdate {
    devices: Option<String>,
    phase: &'static str,
    error: Option<&'static str>,
    sink: bool,
    rtt: Option<u64>,
    volume: Option<u8>,
    muted: Option<bool>,
}

impl ResultUpdate {
    fn phase(phase: &'static str, error: Option<&'static str>) -> Self {
        Self {
            devices: None,
            phase,
            error,
            sink: false,
            rtt: None,
            volume: None,
            muted: None,
        }
    }
}

pub struct Backend {
    tx: SyncSender<Action>,
    rx: Receiver<ResultUpdate>,
    join: Option<std::thread::JoinHandle<()>>,
    pub devices: String,
    pub phase: &'static str,
    pub error: Option<&'static str>,
    pub sink: bool,
    pub rtt: Option<u64>,
    pub volume: Option<u8>,
    pub muted: Option<bool>,
}

impl Backend {
    pub fn start() -> Self {
        let (tx, commands) = mpsc::sync_channel(8);
        let (updates, rx) = mpsc::sync_channel(8);
        let join = std::thread::spawn(move || worker(commands, updates, open_verified));
        Self {
            tx,
            rx,
            join: Some(join),
            devices: "[]".into(),
            phase: "disconnected",
            error: None,
            sink: false,
            rtt: None,
            volume: None,
            muted: None,
        }
    }

    pub fn refresh(&mut self) {
        for update in self.rx.try_iter() {
            if let Some(devices) = update.devices {
                self.devices = devices;
            }
            self.phase = update.phase;
            self.error = update.error;
            self.sink = update.sink;
            self.rtt = update.rtt;
            self.volume = update.volume;
            self.muted = update.muted;
        }
    }

    pub fn send(&mut self, action: Action) -> Result<(), &'static str> {
        self.refresh();
        self.tx.try_send(action).map_err(|e| match e {
            TrySendError::Full(_) => "backend_busy",
            TrySendError::Disconnected(_) => "backend_unavailable",
        })
    }
}

impl Drop for Backend {
    fn drop(&mut self) {
        // Close the command channel, then allow the owner to retire its
        // session and restore any owned default before the process exits.
        let (dummy, _) = mpsc::sync_channel(1);
        drop(std::mem::replace(&mut self.tx, dummy));
        if let Some(join) = self.join.take() {
            let deadline = Instant::now() + Duration::from_secs(5);
            while !join.is_finished() && Instant::now() < deadline {
                std::thread::sleep(Duration::from_millis(10));
            }
            if join.is_finished() {
                let _ = join.join();
            }
        }
    }
}

/// Only construct after fresh OS link/bond verification and authenticated
/// first-use identity proof. The actual verifier is a hardware release gate.
struct Verified<T>(T);

fn open_verified(_peer: &Peer) -> Result<Verified<File>, &'static str> {
    // No protocol freeze or physical pairing security evidence yet.
    // Claude Code: obtain candidate fd with platform::rfcomm_candidate,
    // confirm actual authenticated/encrypted bond + peer binding, then return
    // Verified(fd). Never use display name or a UI click alone as evidence.
    Err("security_validation_required")
}

fn nonce() -> std::io::Result<String> {
    let mut bytes = [0u8; 16];
    File::open("/dev/urandom")?.read_exact(&mut bytes)?;
    Ok(bytes.iter().map(|b| format!("{b:02x}")).collect())
}

struct Session<T> {
    peer: Peer,
    // Drop control worker (and restore owned default) before removing sink.
    audio: Option<AudioWorker>,
    live: LiveSession<T>,
    auto_route: bool,
    config: AudioConfig,
    approved: bool,
    selected: bool,
    starting: bool,
    automatic: bool,
    adapt: Adaptive,
    bitrate_pending: bool,
    suspended: bool,
}

impl<T: Read + Write> Session<T> {
    fn new(
        peer: Peer,
        verified: Verified<T>,
        config: AudioConfig,
        auto_route: bool,
        automatic: bool,
        now: u64,
    ) -> Result<Self, &'static str> {
        let nonce = nonce().map_err(|_| "entropy_unavailable")?;
        let engine = Engine::new(verified.0, true, "WaveLink Linux", &nonce, now)
            .map_err(|_| "protocol_error")?;
        Ok(Self {
            peer,
            audio: None,
            live: LiveSession::new(engine),
            auto_route,
            config,
            approved: false,
            selected: false,
            starting: false,
            automatic,
            adapt: Adaptive::default(),
            bitrate_pending: false,
            suspended: false,
        })
    }

    fn authorize(&mut self, peer: &Peer, now: u64) -> Result<(), &'static str> {
        if peer != &self.peer || self.approved || self.live.state() != State::Authorizing {
            return Err("approval_not_pending");
        }
        self.live
            .authorize(true, now)
            .map_err(|_| "authorization_failed")?;
        self.approved = true;
        Ok(())
    }

    fn configure(&mut self, config: AudioConfig, automatic: bool, now: u64) {
        self.config = config;
        self.automatic = automatic;
        self.adapt.reset(now);
        if self.suspended {
            self.suspended = false;
            self.selected = false;
            self.starting = false;
        }
    }

    fn audio_command(&mut self, command: AudioCommand) -> Result<(), &'static str> {
        if let AudioCommand::AutoRoute(value) = &command {
            self.auto_route = *value;
        }
        if let Some(worker) = &self.audio {
            worker.send(command)
        } else if matches!(command, AudioCommand::AutoRoute(_)) {
            Ok(())
        } else {
            Err("audio_not_ready")
        }
    }

    fn poll(&mut self, now: u64) -> Result<ResultUpdate, &'static str> {
        let events = self.live.poll(now).map_err(|e| match e {
            LiveError::Transport => "transport_lost",
            LiveError::Audio | LiveError::Discontinuity => "audio_interrupted",
            LiveError::Link => "session_failed",
        })?;
        for event in events {
            match event {
                Event::Selected(false) => return Err("selection_rejected"),
                Event::Started(false) => return Err("start_rejected"),
                Event::Started(true) => self.adapt.reset(now),
                Event::Bitrate(accepted) => {
                    self.bitrate_pending = false;
                    if !accepted {
                        self.config = self.live.config().ok_or("config_unavailable")?;
                        self.adapt.reset(now);
                    }
                }
                Event::Stopped if !self.suspended => {
                    self.selected = false;
                    self.starting = false;
                }
                Event::Stats(stats) => {
                    if let Ok(o) = stats.object() {
                        let focus = o.get("focus_state").and_then(|v| v.string().ok());
                        if matches!(focus, Some("lost" | "lost_transient" | "unavailable"))
                            && self.live.state() == State::Streaming
                        {
                            self.suspended = true;
                            self.auto_route = false;
                            self.audio = None;
                            self.live
                                .stop("focus_lost", now)
                                .map_err(|_| "stop_failed")?;
                        } else if self.automatic
                            && !self.bitrate_pending
                            && self.live.state() == State::Streaming
                        {
                            let number = |k: &str| {
                                o.get(k)
                                    .and_then(|v| v.int().ok())
                                    .and_then(|n| u64::try_from(n).ok())
                            };
                            if let (Some(current), Some(underruns), Some(buffer)) = (
                                self.live.config(),
                                number("underruns"),
                                number("buffered_ms"),
                            ) {
                                if current == self.config {
                                    if let Some(next) = self.adapt.observe(
                                        current,
                                        Sample {
                                            now_ms: now,
                                            sender_age_ms: self.live.queue_age_ms(now),
                                            sender_drops: self.live.counters().dropped_frames,
                                            underruns,
                                            receiver_buffer_ms: buffer,
                                        },
                                    ) {
                                        self.config = next;
                                    }
                                }
                            }
                        }
                    }
                }
                _ => {}
            }
        }
        if self.live.state() == State::Streaming && !self.bitrate_pending && !self.suspended {
            let current = self.live.config().ok_or("config_unavailable")?;
            if current.frame_ms != self.config.frame_ms
                || current.buffer_ms != self.config.buffer_ms
            {
                // The old epoch must stop and ACK before fresh SELECT/START.
                self.auto_route = false; // do not reclaim after manual routing
                self.audio = None;
                self.live
                    .stop("reconfigure", now)
                    .map_err(|_| "stop_failed")?;
            } else if current.bitrate_kbps != self.config.bitrate_kbps {
                self.live
                    .bitrate(self.config.bitrate_kbps, now)
                    .map_err(|_| "bitrate_failed")?;
                self.bitrate_pending = true;
            }
        }
        if self.live.state() == State::Ready && self.approved && !self.suspended {
            if !self.selected {
                self.live
                    .select(self.config, now)
                    .map_err(|_| "select_failed")?;
                self.selected = true;
            } else if !self.starting {
                self.live.start(now).map_err(|_| "start_failed")?;
                self.starting = true;
            }
        }
        let phase = match self.live.state() {
            State::AwaitHello => "hello",
            State::Authorizing => "authorizing",
            State::Negotiating => "negotiating",
            State::Ready if self.suspended => "suspended",
            State::Ready => "ready",
            State::Starting => "starting",
            State::Streaming => "streaming",
            State::Stopping => "stopping",
            State::Closed => return Err("session_closed"),
        };
        let sink = self.live.sink_state().is_some_and(|s| s >= 1);
        if sink && self.audio.is_none() {
            self.audio = Some(AudioWorker::start(self.auto_route));
        }
        let audio = self
            .audio
            .as_ref()
            .map(AudioWorker::snapshot)
            .unwrap_or_default();
        Ok(ResultUpdate {
            devices: None,
            phase,
            error: audio.error,
            sink,
            rtt: self.live.counters().rtt_ms,
            volume: audio.info.as_ref().and_then(|i| i.volume),
            muted: audio.info.as_ref().and_then(|i| i.muted),
        })
    }
}

fn inventory() -> Result<String, &'static str> {
    let adapters = wavelink_platform::adapters().map_err(|_| "bluez_unavailable")?;
    let devices = wavelink_platform::devices().map_err(|_| "bluez_unavailable")?;
    let mut records = Vec::new();
    for d in devices.into_iter().take(32) {
        let Some(a) = adapters.iter().find(|a| a.path == d.adapter_path) else {
            continue;
        };
        let Ok(peer) = Peer::parse(&format!("{}/{}", a.address, d.address)) else {
            continue;
        };
        let name: String = d
            .alias
            .chars()
            .filter(|c| !c.is_control())
            .take(64)
            .collect();
        records.push(format!(
            "{{\"id\":{},\"name\":{},\"suffix\":{},\"paired\":{},\"bonded\":{},\"adapter_powered\":{}}}",
            quote(&peer.id()), quote(&name), quote(peer.phone.suffix()), d.paired, d.bonded, a.powered
        ));
    }
    Ok(format!("[{}]", records.join(",")))
}

fn scan(adapter: Option<Address>) -> Result<(), &'static str> {
    let adapters = wavelink_platform::adapters().map_err(|_| "bluez_unavailable")?;
    let powered: Vec<_> = adapters.iter().filter(|a| a.powered).collect();
    let address = match adapter {
        Some(a) => a,
        None if powered.len() == 1 => {
            Address::parse(&powered[0].address).map_err(|_| "invalid_adapter")?
        }
        None => return Err("select_powered_adapter"),
    };
    wavelink_platform::scan(&address, 5000).map_err(|_| "scan_failed")
}

fn publish(tx: &SyncSender<ResultUpdate>, update: ResultUpdate) {
    // Snapshot is best effort; no blocking the audio owner on slow GUI.
    let _ = tx.try_send(update);
}

#[derive(Clone)]
struct Target {
    peer: Peer,
    config: AudioConfig,
    auto_route: bool,
    automatic: bool,
}

type Pending<T> = (Attempt, Receiver<Result<Verified<T>, &'static str>>);

fn launch<T: Send + 'static>(
    connector: Arc<impl Fn(&Peer) -> Result<Verified<T>, &'static str> + Send + Sync + 'static>,
    peer: Peer,
    attempt: Attempt,
) -> Pending<T> {
    let (tx, rx) = mpsc::sync_channel(1);
    // Blocking SDP cannot occupy the session owner. At most one outstanding
    // connector; a cancelled result is dropped before it can send HELLO.
    std::thread::spawn(move || {
        let _ = tx.send(connector(&peer));
    });
    (attempt, rx)
}

fn entropy() -> u32 {
    let mut bytes = [0u8; 4];
    if File::open("/dev/urandom")
        .and_then(|mut f| f.read_exact(&mut bytes))
        .is_ok()
    {
        u32::from_ne_bytes(bytes)
    } else {
        0
    }
}

fn worker<T: Read + Write + Send + 'static>(
    rx: Receiver<Action>,
    tx: SyncSender<ResultUpdate>,
    connector: impl Fn(&Peer) -> Result<Verified<T>, &'static str> + Send + Sync + 'static,
) {
    let connector = Arc::new(connector);
    let clock = Instant::now();
    let mut session: Option<Session<T>> = None;
    let mut recovery = Recovery::default();
    let mut target: Option<Target> = None;
    let mut pending: Option<Pending<T>> = None;
    let mut attempt: Option<Attempt> = None;
    let mut previously_streamed = false;
    let mut last_publish = 0;
    loop {
        let now = clock.elapsed().as_millis() as u64;
        match rx.recv_timeout(Duration::from_millis(
            if session.is_some() || pending.is_some() {
                2
            } else {
                50
            },
        )) {
            Ok(Action::Disconnect) => {
                recovery.cancel();
                session = None;
                target = None;
                previously_streamed = false;
                publish(&tx, ResultUpdate::phase("disconnected", None));
            }
            Ok(Action::Reconnect(enabled)) => {
                recovery.set_enabled(enabled);
                if recovery.phase() == Phase::Idle && session.is_none() && pending.is_none() {
                    target = None;
                    publish(&tx, ResultUpdate::phase("disconnected", None));
                }
            }
            Ok(Action::Connect(peer, config, auto_route, reconnect, automatic)) => {
                if session.is_some() || pending.is_some() {
                    publish(&tx, ResultUpdate::phase("busy", Some("disconnect_first")));
                    continue;
                }
                previously_streamed = false;
                let a = recovery.begin(reconnect, now);
                target = Some(Target {
                    peer: peer.clone(),
                    config,
                    auto_route,
                    automatic,
                });
                attempt = Some(a);
                pending = Some(launch(Arc::clone(&connector), peer, a));
                publish(&tx, ResultUpdate::phase("connecting", None));
            }
            Ok(Action::Configure(config, automatic)) => {
                if let Some(t) = &mut target {
                    t.config = config;
                    t.automatic = automatic;
                }
                if let Some(s) = &mut session {
                    s.configure(config, automatic, now);
                }
            }
            Ok(Action::Audio(command)) => {
                if let AudioCommand::AutoRoute(value) = &command {
                    if let Some(t) = &mut target {
                        t.auto_route = *value;
                    }
                }
                if let Some(s) = &mut session {
                    if let Err(e) = s.audio_command(command) {
                        let mut update = ResultUpdate::phase("streaming", Some(e));
                        update.sink = s.live.sink_state().is_some_and(|s| s >= 1);
                        publish(&tx, update);
                    }
                } else if !matches!(command, AudioCommand::AutoRoute(_)) {
                    publish(
                        &tx,
                        ResultUpdate::phase("disconnected", Some("audio_not_ready")),
                    );
                }
            }
            Ok(Action::Authorize(peer)) => {
                if let Some(s) = &mut session {
                    if let Err(e) = s.authorize(&peer, now) {
                        session = None;
                        recovery.cancel();
                        target = None;
                        publish(&tx, ResultUpdate::phase("disconnected", Some(e)));
                    }
                } else {
                    publish(
                        &tx,
                        ResultUpdate::phase("disconnected", Some("approval_not_pending")),
                    );
                }
            }
            Ok(Action::Forget(peer)) => {
                if target.as_ref().is_some_and(|t| t.peer == peer) {
                    recovery.cancel();
                    session = None;
                    target = None;
                    previously_streamed = false;
                    publish(&tx, ResultUpdate::phase("disconnected", None));
                }
            }
            Ok(action) => {
                if session.is_some() || pending.is_some() || recovery.phase() == Phase::RetryWait {
                    publish(&tx, ResultUpdate::phase("busy", Some("disconnect_first")));
                    continue;
                }
                let result = match action {
                    Action::Refresh => Ok(()),
                    Action::Scan(adapter) => {
                        publish(&tx, ResultUpdate::phase("scanning", None));
                        scan(adapter)
                    }
                    Action::Pair(peer) => {
                        publish(&tx, ResultUpdate::phase("pairing", None));
                        wavelink_platform::pair(&peer).map_err(|_| "pair_failed")
                    }
                    _ => unreachable!(),
                };
                let list = inventory();
                let error = result.err().or_else(|| list.as_ref().err().copied());
                let mut update = ResultUpdate::phase("disconnected", error);
                update.devices = list.ok();
                publish(&tx, update);
            }
            Err(mpsc::RecvTimeoutError::Disconnected) => break,
            Err(mpsc::RecvTimeoutError::Timeout) => {}
        }
        let now = clock.elapsed().as_millis() as u64;
        let completion = pending
            .as_ref()
            .and_then(|(a, result)| match result.try_recv() {
                Ok(v) => Some((*a, v)),
                Err(mpsc::TryRecvError::Disconnected) => Some((*a, Err("connector_failed"))),
                Err(mpsc::TryRecvError::Empty) => None,
            });
        if let Some((a, result)) = completion {
            pending = None;
            if recovery.current(a) {
                if let Some(t) = &target {
                    match result.and_then(|v| {
                        Session::new(t.peer.clone(), v, t.config, t.auto_route, t.automatic, now)
                    }) {
                        Ok(s) => session = Some(s),
                        Err(e) => {
                            recovery.fail(
                                a,
                                previously_streamed && e == "transport_unavailable",
                                now,
                                entropy(),
                            );
                            let phase = if recovery.phase() == Phase::RetryWait {
                                "retry_wait"
                            } else {
                                "disconnected"
                            };
                            publish(&tx, ResultUpdate::phase(phase, Some(e)));
                        }
                    }
                }
            }
        }
        if let Some(s) = &mut session {
            match s.poll(now) {
                Ok(update) => {
                    if update.phase == "streaming" {
                        if let Some(a) = attempt {
                            recovery.active(a, now);
                        }
                        previously_streamed = true;
                    }
                    if now.saturating_sub(last_publish) >= 100 {
                        publish(&tx, update);
                        last_publish = now;
                    }
                }
                Err(e) => {
                    session = None;
                    if let Some(a) = attempt {
                        recovery.fail(
                            a,
                            previously_streamed
                                && matches!(e, "transport_lost" | "audio_interrupted"),
                            now,
                            entropy(),
                        );
                    }
                    let phase = if recovery.phase() == Phase::RetryWait {
                        "retry_wait"
                    } else {
                        "disconnected"
                    };
                    publish(&tx, ResultUpdate::phase(phase, Some(e)));
                }
            }
        }
        if session.is_none() && pending.is_none() {
            if let Some(a) = recovery.poll(now) {
                if let Some(t) = &mut target {
                    // Retry always re-verifies the link and requires fresh
                    // explicit approval until bond-incarnation persistence is
                    // supported. Never reclaim an output after a user change.
                    t.auto_route = false;
                    pending = Some(launch(Arc::clone(&connector), t.peer.clone(), a));
                    attempt = Some(a);
                    publish(&tx, ResultUpdate::phase("connecting", None));
                }
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use wavelink_core::policy::Profile;

    #[test]
    fn worker_requires_explicit_matching_approval_before_select() {
        use std::os::unix::net::UnixStream;
        use wavelink_core::framing::{Header, HEADER_LEN};

        let p = Peer::parse("11:22:33:44:55:66/AA:BB:CC:DD:EE:FF").unwrap();
        let (host, mut phone) = UnixStream::pair().unwrap();
        host.set_nonblocking(true).unwrap();
        phone
            .set_read_timeout(Some(Duration::from_secs(2)))
            .unwrap();
        let slot = std::sync::Mutex::new(Some(host));
        let (tx, rx) = mpsc::sync_channel(8);
        let (updates, results) = mpsc::sync_channel(8);
        let join = std::thread::spawn(move || {
            worker(rx, updates, move |_| {
                slot.lock()
                    .unwrap()
                    .take()
                    .map(Verified)
                    .ok_or("test_closed")
            });
        });
        tx.send(Action::Connect(
            p.clone(),
            Profile::Balanced.config(),
            false,
            false,
            false,
        ))
        .unwrap();

        fn receive(phone: &mut UnixStream) -> (Header, String) {
            let mut raw = [0u8; HEADER_LEN];
            phone.read_exact(&mut raw).unwrap();
            let header = Header::decode(&raw).unwrap();
            let mut payload = vec![0; header.payload_len as usize];
            phone.read_exact(&mut payload).unwrap();
            (header, String::from_utf8(payload).unwrap())
        }

        fn send(phone: &mut UnixStream, kind: u8, seq: u32, text: &str) {
            let h = Header {
                kind,
                seq,
                stream: 0,
                timestamp: 0,
                payload_len: text.len() as u32,
            };
            phone.write_all(&h.encode().unwrap()).unwrap();
            phone.write_all(text.as_bytes()).unwrap();
        }

        assert_eq!(receive(&mut phone).0.kind, 1);
        send(
            &mut phone,
            1,
            0,
            r#"{"role":"phone","versions":["1.0"],"capabilities":["speaker.opus"],"nonce":"0123456789abcdef0123456789abcdef","name":"test"}"#,
        );
        send(&mut phone, 2, 1, r#"{"status":"approved"}"#);
        loop {
            let update = results.recv_timeout(Duration::from_secs(2)).unwrap();
            if update.phase == "authorizing" {
                break;
            }
        }
        tx.send(Action::Authorize(p)).unwrap();
        let (h, text) = receive(&mut phone);
        assert_eq!(h.kind, 2);
        assert!(text.contains("approved"));
        let (h, text) = receive(&mut phone);
        assert_eq!(h.kind, 3);
        assert!(text.contains("128000"));
        // Do not acknowledge SELECT; disconnect must tear down socket.
        tx.send(Action::Disconnect).unwrap();
        loop {
            if results.recv_timeout(Duration::from_secs(2)).unwrap().phase == "disconnected" {
                break;
            }
        }
        assert_eq!(phone.read(&mut [0]).unwrap(), 0);
        drop(tx);
        join.join().unwrap();
    }

    #[test]
    fn late_connector_result_is_dropped_after_disconnect() {
        use std::os::unix::net::UnixStream;

        let peer = Peer::parse("11:22:33:44:55:66/AA:BB:CC:DD:EE:FF").unwrap();
        let (host, mut phone) = UnixStream::pair().unwrap();
        host.set_nonblocking(true).unwrap();
        phone
            .set_read_timeout(Some(Duration::from_secs(2)))
            .unwrap();
        let slot = std::sync::Mutex::new(Some(host));
        let (release_tx, release_rx) = mpsc::sync_channel(1);
        let release_rx = std::sync::Mutex::new(release_rx);
        let (tx, rx) = mpsc::sync_channel(8);
        let (updates, results) = mpsc::sync_channel(8);
        let join = std::thread::spawn(move || {
            worker(rx, updates, move |_| {
                release_rx
                    .lock()
                    .unwrap()
                    .recv()
                    .map_err(|_| "test_closed")?;
                slot.lock()
                    .unwrap()
                    .take()
                    .map(Verified)
                    .ok_or("test_closed")
            });
        });
        tx.send(Action::Connect(
            peer,
            Profile::Balanced.config(),
            false,
            true,
            false,
        ))
        .unwrap();
        assert_eq!(
            results.recv_timeout(Duration::from_secs(1)).unwrap().phase,
            "connecting"
        );
        tx.send(Action::Disconnect).unwrap();
        assert_eq!(
            results.recv_timeout(Duration::from_secs(1)).unwrap().phase,
            "disconnected"
        );
        release_tx.send(()).unwrap();
        // EOF, not a HELLO from a superseded connection generation.
        assert_eq!(phone.read(&mut [0]).unwrap(), 0);
        drop(tx);
        join.join().unwrap();
    }

    #[test]
    fn physical_connector_fails_closed() {
        let p = Peer::parse("11:22:33:44:55:66/AA:BB:CC:DD:EE:FF").unwrap();
        assert!(matches!(
            open_verified(&p),
            Err("security_validation_required")
        ));
        let (tx, rx) = mpsc::sync_channel(8);
        let (updates, results) = mpsc::sync_channel(8);
        let join = std::thread::spawn(move || worker(rx, updates, open_verified));
        tx.send(Action::Connect(
            p,
            Profile::Balanced.config(),
            false,
            false,
            false,
        ))
        .unwrap();
        assert_eq!(
            results.recv_timeout(Duration::from_secs(1)).unwrap().phase,
            "connecting"
        );
        assert_eq!(
            results.recv_timeout(Duration::from_secs(1)).unwrap().error,
            Some("security_validation_required")
        );
        drop(tx);
        join.join().unwrap();
    }
}
