fn main() {
    if std::env::args().nth(1).as_deref() == Some("--version") {
        println!("wavelinkctl {}", env!("CARGO_PKG_VERSION"));
    } else {
        eprintln!("wavelinkctl: only --version is implemented");
        std::process::exit(2);
    }
}
