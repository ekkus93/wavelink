//! Run only in a private PipeWire/WirePlumber graph.
use std::io::{Read, Write};
use std::os::unix::net::UnixStream;
use std::time::{Duration, Instant};
use wavelink_core::decoder::Decoder;
use wavelink_core::framing::Header;
use wavelink_core::policy::Profile;
use wavelink_core::session::State;
use wavelink_engine::Engine;
use wavelink_opus::BenchDecoder;
use wavelink_platform::live::LiveSession;

fn send(peer: &mut UnixStream, kind: u8, seq: u32, body: &str) {
    let header = Header {
        kind,
        seq,
        stream: 0,
        timestamp: 0,
        payload_len: body.len() as u32,
    };
    peer.write_all(&header.encode().unwrap()).unwrap();
    peer.write_all(body.as_bytes()).unwrap();
}

#[test]
#[ignore = "requires explicit isolated PipeWire graph"]
fn graph_to_wire_opus() {
    assert_eq!(std::env::var("WAVELINK_ISOLATED_TEST").as_deref(), Ok("1"));
    let (host, mut phone) = UnixStream::pair().unwrap();
    host.set_nonblocking(true).unwrap();
    phone.set_nonblocking(true).unwrap();
    let engine = Engine::new(host, true, "bench", "0123456789abcdef0123456789abcdef", 0).unwrap();
    let mut live = LiveSession::new(engine);
    let clock = Instant::now();
    let mut decode = Decoder::default();
    let mut opus = BenchDecoder::new().unwrap();
    let mut inbound = Vec::new();
    let mut next_seq = 0;
    let mut nonzero = 0;
    let mut sent_start = false;
    let mut sent_approval = false;
    let mut player = None;
    let mut next_audio_seq = 0u32;
    let mut left_positive = 0;
    let mut right_negative = 0;
    // Only test PCM is introduced by a child pw-play in the private graph.
    let wav = std::env::var("WAVELINK_TEST_WAV").unwrap();
    while clock.elapsed() < Duration::from_secs(8) {
        let now = clock.elapsed().as_millis() as u64;
        live.poll(now).unwrap();
        let mut data = [0; 4096];
        loop {
            match phone.read(&mut data) {
                Ok(0) => panic!("host closed"),
                Ok(n) => decode
                    .feed(&data[..n], |f| inbound.push((f.header, f.payload.to_vec())))
                    .unwrap(),
                Err(e) if e.kind() == std::io::ErrorKind::WouldBlock => break,
                Err(e) => panic!("{e}"),
            }
        }
        for (header, payload) in inbound.drain(..) {
            match header.kind {
                1 => {
                    send(
                        &mut phone,
                        1,
                        next_seq,
                        r#"{"role":"phone","versions":["1.0"],"capabilities":["speaker.opus"],"nonce":"0123456789abcdef0123456789abcdef","name":"bench"}"#,
                    );
                    next_seq += 1;
                }
                2 => {
                    send(&mut phone, 2, next_seq, r#"{"status":"approved"}"#);
                    next_seq += 1;
                }
                3 => {
                    send(
                        &mut phone,
                        4,
                        next_seq,
                        r#"{"accepted":true,"stream":1,"codec":"opus","rate":48000,"channels":2,"bitrate":128000,"frame_ms":20,"buffer_ms":60}"#,
                    );
                    next_seq += 1;
                }
                5 => {
                    send(
                        &mut phone,
                        6,
                        next_seq,
                        r#"{"stream":1,"epoch":1,"accepted":true}"#,
                    );
                    next_seq += 1;
                    sent_start = true;
                }
                7 => {
                    assert_eq!(header.seq, next_audio_seq);
                    assert_eq!(header.timestamp, u64::from(next_audio_seq) * 960);
                    next_audio_seq += 1;
                    let mut pcm = [0; 1920];
                    assert_eq!(opus.decode(&payload, &mut pcm), Ok(960));
                    if pcm.iter().any(|&x| x.abs_diff(0) > 400) {
                        nonzero += 1;
                        left_positive += pcm.chunks_exact(2).filter(|x| x[0] > 200).count();
                        right_negative += pcm.chunks_exact(2).filter(|x| x[1] < -200).count();
                    }
                }
                10 => {
                    let body = std::str::from_utf8(&payload).unwrap();
                    send(&mut phone, 11, next_seq, body);
                    next_seq += 1;
                }
                _ => panic!("unexpected message {}", header.kind),
            }
        }
        match live.state() {
            State::Authorizing if next_seq == 1 && !sent_approval => {
                live.authorize(true, now).unwrap();
                sent_approval = true;
            }
            State::Ready if next_seq == 2 => live.select(Profile::Balanced.config(), now).unwrap(),
            State::Ready if next_seq == 3 => live.start(now).unwrap(),
            State::Streaming
                if sent_start && player.is_none() && live.sink_state().is_some_and(|s| s >= 1) =>
            {
                player = Some(
                    std::process::Command::new("pw-play")
                        .args(["--target", "wavelink.speaker", &wav])
                        .spawn()
                        .unwrap(),
                );
            }
            _ => {}
        }
        if nonzero >= 10 {
            break;
        }
        std::thread::sleep(Duration::from_millis(1));
    }
    if let Some(mut child) = player {
        let _ = child.kill();
        let _ = child.wait();
    }
    assert!(nonzero >= 10, "nonzero frames: {nonzero}");
    // Stereo synthetic input uses different DC offsets; Opus high-pass may
    // attenuate DC. This smoke gate proves signal, samples and sequencing;
    // detailed channel correlation is separately tested in codec.rs.
    eprintln!(
        "native graph: {nonzero} nonzero decoded frames, L+ {left_positive}, R- {right_negative}"
    );
    assert!(live.counters().written_frames >= 10);
    drop(live);
}
