use std::os::unix::net::UnixStream;
use std::time::Duration;
use wavelink_core::ipc::{decode, read_line, socket_path, write_line, MAX_REPLY};

fn call_daemon(request: String) -> Result<String, String> {
    decode(request.as_bytes()).map_err(|_| "Invalid local request".to_string())?;
    let path = socket_path().map_err(|_| "Runtime directory unavailable".to_string())?;
    let mut stream = UnixStream::connect(path).map_err(|_| "Daemon unavailable".to_string())?;
    stream.set_read_timeout(Some(Duration::from_secs(3))).map_err(|e| e.to_string())?;
    stream.set_write_timeout(Some(Duration::from_secs(3))).map_err(|e| e.to_string())?;
    write_line(&mut stream, &request).map_err(|_| "Daemon write failed".to_string())?;
    let bytes = read_line(&mut stream, MAX_REPLY).map_err(|_| "Daemon reply failed".to_string())?;
    String::from_utf8(bytes).map_err(|_| "Invalid daemon response".to_string())
}

#[tauri::command]
async fn ipc_request(request: String) -> Result<String, String> {
    tauri::async_runtime::spawn_blocking(move || call_daemon(request))
        .await.map_err(|_| "Daemon request interrupted".to_string())?
}

fn main() {
    tauri::Builder::default()
        .invoke_handler(tauri::generate_handler![ipc_request])
        .run(tauri::generate_context!())
        .expect("WaveLink desktop failed to start");
}
