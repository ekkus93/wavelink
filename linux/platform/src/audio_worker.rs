//! Dedicated non-RT control owner. One worker per active audio epoch.
//! The default is claimed once per explicit opt-in, never repeatedly after
//! manual override. Drop restores only when still owned and available.
use crate::audio_control::{self as api, Info, SINK};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::mpsc::{self, SyncSender, TrySendError};
use std::sync::{Arc, Mutex};
use std::thread::{self, JoinHandle};
use std::time::Duration;
use wavelink_core::policy::RouteClaim;

pub enum Command {
    AutoRoute(bool),
    Volume(u8),
    Mute(bool),
    Tone,
    Route(String),
}

#[derive(Clone, Default, Debug)]
pub struct Snapshot {
    pub info: Option<Info>,
    pub error: Option<&'static str>,
}

pub struct Worker {
    tx: SyncSender<Command>,
    stop: Arc<AtomicBool>,
    snapshot: Arc<Mutex<Snapshot>>,
    join: Option<JoinHandle<()>>,
}

fn release(claim: &mut RouteClaim, info: &Info) -> Result<(), &'static str> {
    // Native setter rechecks that prior target exists and current is still
    // WaveLink immediately before setting. No fallback to a guessed target.
    if let Some(previous) = claim.release(Some(&info.current), SINK, |_| true) {
        api::default_if_current(SINK, &previous)?;
    }
    Ok(())
}

impl Worker {
    pub fn start(auto_route: bool) -> Self {
        let (tx, rx) = mpsc::sync_channel(8);
        let stop = Arc::new(AtomicBool::new(false));
        let snapshot = Arc::new(Mutex::new(Snapshot::default()));
        let worker_stop = Arc::clone(&stop);
        let worker_snapshot = Arc::clone(&snapshot);
        let join = thread::spawn(move || {
            let mut consent = auto_route;
            let mut attempted = false;
            let mut claim = RouteClaim::default();
            let mut error = None;
            while !worker_stop.load(Ordering::Acquire) {
                let command = match rx.recv_timeout(Duration::from_millis(200)) {
                    Ok(c) => Some(c),
                    Err(mpsc::RecvTimeoutError::Timeout) => None,
                    Err(mpsc::RecvTimeoutError::Disconnected) => break,
                };
                if worker_stop.load(Ordering::Acquire) {
                    break;
                }
                let result = match command {
                    Some(Command::AutoRoute(value)) => {
                        if value != consent {
                            consent = value;
                            attempted = false;
                            if !value {
                                match api::info() {
                                    Ok(info) => release(&mut claim, &info),
                                    Err(e) => Err(e),
                                }
                            } else {
                                Ok(())
                            }
                        } else {
                            Ok(())
                        }
                    }
                    Some(Command::Volume(v)) => api::volume(v),
                    Some(Command::Mute(v)) => api::mute(v),
                    Some(Command::Tone) => api::tone(&worker_stop),
                    Some(Command::Route(target)) => {
                        attempted = true;
                        match api::info() {
                            Ok(info) => {
                                // Explicit manual choice transfers ownership
                                // to the user, including choosing WaveLink.
                                claim = RouteClaim::default();
                                api::default_if_current(&info.current, &target)
                            }
                            Err(e) => Err(e),
                        }
                    }
                    None => Ok(()),
                };
                if let Err(e) = result {
                    error = Some(e);
                }
                let info = match api::info() {
                    Ok(info) => {
                        if consent && !attempted && info.present {
                            attempted = true;
                            if claim.claim(true, Some(&info.current), SINK) {
                                if let Err(e) = api::default_if_current(&info.current, SINK) {
                                    claim = RouteClaim::default();
                                    error = Some(e);
                                }
                            }
                            // Do not observe the pre-set snapshot as a manual
                            // override. Refresh the default in the next cycle.
                        } else {
                            claim.observe(Some(&info.current), SINK);
                        }
                        Some(info)
                    }
                    Err(e) => {
                        // Unobservable route ownership is not safe to restore.
                        claim = RouteClaim::default();
                        error = Some(e);
                        None
                    }
                };
                if let Ok(mut state) = worker_snapshot.lock() {
                    *state = Snapshot { info, error };
                }
            }
            if let Ok(info) = api::info() {
                let _ = release(&mut claim, &info);
            }
        });
        Self {
            tx,
            stop,
            snapshot,
            join: Some(join),
        }
    }

    pub fn send(&self, command: Command) -> Result<(), &'static str> {
        self.tx.try_send(command).map_err(|err| match err {
            TrySendError::Full(_) => "audio_control_busy",
            TrySendError::Disconnected(_) => "audio_control_unavailable",
        })
    }

    pub fn snapshot(&self) -> Snapshot {
        self.snapshot
            .try_lock()
            .map(|v| v.clone())
            .unwrap_or_default()
    }
}

impl Drop for Worker {
    fn drop(&mut self) {
        self.stop.store(true, Ordering::Release);
        if let Some(join) = self.join.take() {
            let _ = join.join();
        }
    }
}
