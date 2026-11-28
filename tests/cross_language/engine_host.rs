// Full host link engine and actual receiver connection worker on private UnixStream pair.
// Test-only synthetic authorization, test PCM, packet-counting Android sink.
use std::os::fd::OwnedFd;
use std::os::unix::net::UnixStream;
use std::process::{Command,Stdio};
use std::time::{Duration,Instant};
use std::thread::sleep;
use std::fs::File;
use wavelink_core::{policy::Profile,session::State};
use wavelink_engine::Engine;

fn ms(t:Instant)->u64 { t.elapsed().as_millis().try_into().unwrap() }

fn until(e:&mut Engine<UnixStream>,clock:Instant,mut predicate:impl FnMut(&Engine<UnixStream>)->bool) {
    let deadline=Instant::now()+Duration::from_millis(2500);
    while !predicate(e) {
        assert!(Instant::now()<deadline,"timeout in {:?}",e.state());
        e.poll(ms(clock)).expect("engine poll");
        sleep(Duration::from_millis(1));
    }
}

fn main() {
    let args:Vec<_>=std::env::args().collect();
    assert_eq!(args.len(),3,"jar receiver-log");
    let (host,phone)=UnixStream::pair().unwrap();
    host.set_nonblocking(true).unwrap();
    let input:OwnedFd=phone.try_clone().unwrap().into();
    let output:OwnedFd=phone.into();
    let mut child=Command::new("java").args(["-cp",&args[1],"io.github.ekkus93.wavelink.protocol.StdioReceiverKt"])
        .stdin(Stdio::from(input)).stdout(Stdio::from(output))
        .stderr(Stdio::from(File::create(&args[2]).unwrap())).spawn().unwrap();
    let clock=Instant::now();
    let mut engine=Engine::new(host,true,"engine integration host","aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",ms(clock)).unwrap();
    until(&mut engine,clock,|e|e.state()==State::Authorizing);
    engine.authorize(true,ms(clock)).unwrap();
    until(&mut engine,clock,|e|e.state()==State::Ready);
    let mut written=0;
    for profile in [Profile::Balanced,Profile::LowLatency] {
        let cfg=profile.config();
        engine.select(cfg,ms(clock)).unwrap();
        until(&mut engine,clock,|e|e.state()==State::Ready);
        engine.start(ms(clock)).unwrap();
        until(&mut engine,clock,|e|e.state()==State::Streaming);
        let mut samples=vec![0i16;cfg.samples_per_channel()*2];
        for frame in 0..12 {
            for (i,s) in samples.iter_mut().enumerate() {
                let f=if i%2==0 {440.0} else {660.0};
                let n=frame*cfg.samples_per_channel()+i/2;
                *s=(12000.0*(2.0*std::f64::consts::PI*f*n as f64/48000.0).sin()) as i16;
            }
            let now=ms(clock);
            engine.pcm(&samples,now,now).unwrap();
            written+=1;
            until(&mut engine,clock,|e|e.counters().written_frames==written);
        }
        engine.stop("reconfigure",ms(clock)).unwrap();
        until(&mut engine,clock,|e|e.state()==State::Ready);
    }
    assert_eq!(engine.counters().encoded_frames,24);
    assert_eq!(engine.counters().written_frames,24);
    // Current engine lacks graceful CLOSE API. Exercise EOF after acknowledged STOP.
    let stream=engine.into_transport();
    stream.shutdown(std::net::Shutdown::Both).unwrap();
    drop(stream);
    let status=child.wait().unwrap();
    let log=std::fs::read_to_string(&args[2]).unwrap();
    assert!(log.contains("epoch=1 packets=12 synthetic_samples=11520"),"{log}");
    assert!(log.contains("epoch=2 packets=12 synthetic_samples=5760"),"{log}");
    // StdioReceiver deliberately throws IOException on peer EOF; clean CLOSE is separate.
    assert!(!status.success() && log.contains("receiver closed: IOException") && log.contains("Peer disconnected"),"{status}: {log}");
    println!("Actual Linux Engine + Android PhoneConnection: 24 native Opus packets, both profiles, STOP acknowledgements, expected EOF cleanup");
}
