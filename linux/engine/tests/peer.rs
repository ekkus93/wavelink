use std::io::{Read, Write};
use std::os::unix::net::UnixStream;
use wavelink_core::decoder::Decoder;
use wavelink_core::framing::Header;
use wavelink_core::policy::Profile;
use wavelink_core::session::State;
use wavelink_engine::Engine;

fn send(peer: &mut UnixStream, kind: u8, seq: u32, payload: &str) {
    let header = Header {
        kind,
        seq,
        stream: 0,
        timestamp: 0,
        payload_len: payload.len() as u32,
    };
    peer.write_all(&header.encode().unwrap()).unwrap();
    peer.write_all(payload.as_bytes()).unwrap();
}

fn pump(
    engine: &mut Engine<UnixStream>,
    peer: &mut UnixStream,
    now: u64,
) -> Vec<(Header, Vec<u8>)> {
    let mut decoder = Decoder::default();
    let mut frames = Vec::new();
    for _ in 0..8 {
        engine.poll(now).unwrap();
        let mut bytes = [0; 4096];
        loop {
            match peer.read(&mut bytes) {
                Ok(0) => panic!("peer closed"),
                Ok(n) => decoder
                    .feed(&bytes[..n], |f| frames.push((f.header, f.payload.to_vec())))
                    .unwrap(),
                Err(e) if e.kind() == std::io::ErrorKind::WouldBlock => break,
                Err(e) => panic!("{e}"),
            }
        }
    }
    assert!(decoder.at_frame_boundary());
    frames
}

#[test]
fn full_wire_session_with_actual_codec() {
    let (host, mut phone) = UnixStream::pair().unwrap();
    host.set_nonblocking(true).unwrap();
    phone.set_nonblocking(true).unwrap();
    let mut engine =
        Engine::new(host, true, "host", "0123456789abcdef0123456789abcdef", 0).unwrap();
    assert_eq!(pump(&mut engine, &mut phone, 0)[0].0.kind, 1);
    send(
        &mut phone,
        1,
        0,
        r#"{"role":"phone","versions":["1.0"],"capabilities":["speaker.opus"],"nonce":"0123456789abcdef0123456789abcdef","name":"phone"}"#,
    );
    engine.poll(1).unwrap();
    engine.authorize(true, 2).unwrap();
    assert_eq!(pump(&mut engine, &mut phone, 2)[0].0.kind, 2);
    send(&mut phone, 2, 1, r#"{"status":"approved"}"#);
    engine.poll(3).unwrap();
    engine.select(Profile::Balanced.config(), 4).unwrap();
    assert_eq!(pump(&mut engine, &mut phone, 4)[0].0.kind, 3);
    send(
        &mut phone,
        4,
        2,
        r#"{"accepted":true,"stream":1,"codec":"opus","rate":48000,"channels":2,"bitrate":128000,"frame_ms":20,"buffer_ms":60}"#,
    );
    engine.poll(5).unwrap();
    engine.start(6).unwrap();
    assert_eq!(pump(&mut engine, &mut phone, 6)[0].0.kind, 5);
    send(
        &mut phone,
        6,
        3,
        r#"{"stream":1,"epoch":1,"accepted":true}"#,
    );
    engine.poll(7).unwrap();
    assert_eq!(engine.state(), State::Streaming);
    engine.pcm(&[1; 1920], 8, 8).unwrap();
    let frames = pump(&mut engine, &mut phone, 8);
    assert_eq!(frames.len(), 1);
    assert_eq!(frames[0].0.kind, 7);
    let mut decoder = wavelink_opus::BenchDecoder::new().unwrap();
    assert_eq!(decoder.decode(&frames[0].1, &mut [0; 1920]), Ok(960));
    assert_eq!(engine.counters().written_frames, 1);
    engine.stop("user_stop", 9).unwrap();
    assert_eq!(pump(&mut engine, &mut phone, 9)[0].0.kind, 8);
    send(&mut phone, 9, 4, r#"{"stream":1,"epoch":1}"#);
    engine.poll(10).unwrap();
    assert_eq!(engine.state(), State::Ready);
}
