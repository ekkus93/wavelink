//! Requires explicitly isolated PipeWire-Pulse and WirePlumber graph.
use std::sync::atomic::AtomicBool;
use std::time::{Duration, Instant};
use wavelink_platform::{audio_control as api, Sink};

#[test]
#[ignore = "requires private PipeWire-Pulse graph"]
fn volume_mute_and_explicit_target() {
    assert_eq!(std::env::var("WAVELINK_ISOLATED_TEST").as_deref(), Ok("1"));
    let (sink, mut consumer) = Sink::start(4800).unwrap();
    let deadline = Instant::now() + Duration::from_secs(5);
    loop {
        if api::info().is_ok_and(|v| v.present) {
            break;
        }
        assert!(Instant::now() < deadline, "sink did not appear");
        std::thread::sleep(Duration::from_millis(30));
    }
    api::volume(37).unwrap();
    api::mute(true).unwrap();
    let deadline = Instant::now() + Duration::from_secs(3);
    loop {
        let info = api::info().unwrap();
        if info.volume.is_some_and(|v| v.abs_diff(37) <= 1) && info.muted == Some(true) {
            break;
        }
        assert!(Instant::now() < deadline, "{info:?}");
        std::thread::sleep(Duration::from_millis(20));
    }
    api::mute(false).unwrap();
    api::volume(100).unwrap();
    assert!(api::default_if_current("not-the-current-default", api::SINK).is_err());
    assert!(api::default_if_current(&api::info().unwrap().current, "no-such-sink").is_err());
    let cancel = AtomicBool::new(false);
    let mut signal = 0;
    std::thread::scope(|scope| {
        let tone = scope.spawn(|| api::tone(&cancel));
        let deadline = Instant::now() + Duration::from_secs(3);
        let mut pcm = [0i16; 960];
        while !tone.is_finished() && Instant::now() < deadline {
            let n = consumer.pop(&mut pcm).unwrap();
            signal += pcm[..2 * n].iter().filter(|&&s| s.abs_diff(0) > 50).count();
            std::thread::sleep(Duration::from_millis(2));
        }
        tone.join().unwrap().unwrap();
    });
    assert!(
        signal > 1000,
        "directed test tone did not reach sink: {signal}"
    );
    // Real default ownership and manual override in the private graph.
    use wavelink_platform::audio_worker::Worker;
    fn wait_default(name: &str) {
        let deadline = Instant::now() + Duration::from_secs(4);
        while !api::info().is_ok_and(|v| v.current == name) {
            assert!(Instant::now() < deadline, "default did not become {name}");
            std::thread::sleep(Duration::from_millis(30));
        }
    }
    let initial = api::info().unwrap().current;
    api::default_if_current(&initial, "wavelink.test.previous").unwrap();
    wait_default("wavelink.test.previous");
    let worker = Worker::start(true);
    wait_default(api::SINK);
    // Wait for worker to observe its own claim before releasing.
    std::thread::sleep(Duration::from_millis(400));
    drop(worker);
    wait_default("wavelink.test.previous");
    let worker = Worker::start(true);
    wait_default(api::SINK);
    std::thread::sleep(Duration::from_millis(400));
    api::default_if_current(api::SINK, "wavelink.test.manual").unwrap();
    wait_default("wavelink.test.manual");
    std::thread::sleep(Duration::from_millis(400));
    drop(worker);
    wait_default("wavelink.test.manual");
    drop(sink);
    assert!(
        api::tone(&cancel).is_err(),
        "missing sink must not fall back"
    );
}
