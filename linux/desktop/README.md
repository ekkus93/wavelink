# WaveLink desktop

React 19, TypeScript, MUI and Tauri 2 implementation scaffold with live Unix IPC. Locally bundled fonts, shared token snapshot from integration `df45943eb2a6e06e1e8553193120017d173803a7`, dark/light/system theme, responsive sidebar, all five navigation views, daemon preference controls and explicit unavailable hardware state. No fake production data. No microphone. The web build does not simulate a daemon.

Development: npm install; npm run build; npm run tauri dev (Linux WebKitGTK/Tauri development dependencies required). Start wavelinkd separately. Tauri invokes one allowlisted command, validates the request using Rust core, and connects only to the local daemon. Native Tauri build, lockfiles, font licenses, accessibility/Playwright, system tray, pairing list/consent UI and package integration still need verification. Browser-only use has no Tauri bridge; it shows daemon unavailable. No automatic service stop when the window closes.
