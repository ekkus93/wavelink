#[path = "../icon.rs"]
mod icon;

use tauri::{Manager, WindowEvent};
use tauri::menu::{Menu, MenuItem};
use tauri::tray::TrayIconBuilder;
use std::os::unix::net::UnixStream;
use std::time::Duration;
use wavelink_core::ipc::{decode, read_socket_line, socket_path, write_line, MAX_REPLY};

fn call_daemon(request: String) -> Result<String, String> {
    decode(request.as_bytes()).map_err(|_| "Invalid local request".to_string())?;
    let path = socket_path().map_err(|_| "Runtime directory unavailable".to_string())?;
    let mut stream = UnixStream::connect(path).map_err(|_| "Daemon unavailable".to_string())?;
    stream.set_write_timeout(Some(Duration::from_secs(3))).map_err(|e| e.to_string())?;
    write_line(&mut stream, &request).map_err(|_| "Daemon write failed".to_string())?;
    let bytes = read_socket_line(&mut stream, MAX_REPLY, Duration::from_secs(3)).map_err(|_| "Daemon reply failed".to_string())?;
    String::from_utf8(bytes).map_err(|_| "Invalid daemon response".to_string())
}

#[tauri::command]
async fn ipc_request(request: String) -> Result<String, String> {
    tauri::async_runtime::spawn_blocking(move || call_daemon(request))
        .await.map_err(|_| "Daemon request interrupted".to_string())?
}

fn main() {
    tauri::Builder::default()
        .setup(|app| {
            let show = MenuItem::with_id(app, "show", "Show WaveLink", true, None::<&str>)?;
            let hide = MenuItem::with_id(app, "hide", "Hide window", true, None::<&str>)?;
            let quit = MenuItem::with_id(app, "quit", "Quit desktop (keep daemon running)", true, None::<&str>)?;
            let menu = Menu::with_items(app, &[&show, &hide, &quit])?;
            TrayIconBuilder::new()
                .icon(tauri::image::Image::new_owned(icon::rgba(), 32, 32))
                .tooltip("WaveLink")
                .menu(&menu)
                .on_menu_event(|app, event| match event.id.as_ref() {
                    "show" => {
                        if let Some(w) = app.get_webview_window("main") {
                            let _ = w.show();
                            let _ = w.set_focus();
                        }
                    }
                    "hide" => {
                        if let Some(w) = app.get_webview_window("main") {
                            let _ = w.hide();
                        }
                    }
                    "quit" => app.exit(0),
                    _ => {}
                })
                .build(app)?;
            Ok(())
        })
        .on_window_event(|window, event| {
            if let WindowEvent::CloseRequested { api, .. } = event {
                api.prevent_close();
                let _ = window.hide();
            }
        })
        .invoke_handler(tauri::generate_handler![ipc_request])
        .run(tauri::generate_context!())
        .expect("WaveLink desktop failed to start");
}
