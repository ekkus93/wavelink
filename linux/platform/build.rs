use std::path::PathBuf;
use std::process::Command;

fn pkg(args: &[&str]) -> Vec<String> {
    let output = Command::new("pkg-config")
        .args(args)
        .args(["libpipewire-0.3", "gio-2.0", "bluez", "libpulse"])
        .output()
        .expect("pkg-config");
    assert!(
        output.status.success(),
        "Install PipeWire/GLib/BlueZ development packages"
    );
    String::from_utf8(output.stdout)
        .unwrap()
        .split_whitespace()
        .map(str::to_owned)
        .collect()
}

fn main() {
    let out = PathBuf::from(std::env::var_os("OUT_DIR").unwrap());
    let mut objects = Vec::new();
    let cflags = pkg(&["--cflags"]);
    for source in ["native/sink.c", "native/bluetooth.c", "native/pulse.c"] {
        println!("cargo:rerun-if-changed={source}");
        let object = out
            .join(PathBuf::from(source).file_name().unwrap())
            .with_extension("o");
        let status = Command::new(std::env::var("CC").unwrap_or_else(|_| "cc".into()))
            .args(["-std=gnu11", "-O2", "-Wall", "-Wextra", "-Werror", "-fPIC"])
            .args(&cflags)
            .arg("-c")
            .arg(source)
            .arg("-o")
            .arg(&object)
            .status()
            .expect("C compiler");
        assert!(status.success());
        objects.push(object);
    }
    let archive = out.join("libwavelink_native.a");
    let status = Command::new(std::env::var("AR").unwrap_or_else(|_| "ar".into()))
        .arg("crs")
        .arg(&archive)
        .args(objects)
        .status()
        .expect("ar");
    assert!(status.success());
    println!("cargo:rustc-link-search=native={}", out.display());
    println!("cargo:rustc-link-lib=static=wavelink_native");
    for flag in pkg(&["--libs"]) {
        if let Some(lib) = flag.strip_prefix("-l") {
            println!("cargo:rustc-link-lib={lib}");
        } else if let Some(dir) = flag.strip_prefix("-L") {
            println!("cargo:rustc-link-search=native={dir}");
        } else {
            println!("cargo:rustc-link-arg={flag}");
        }
    }
}
