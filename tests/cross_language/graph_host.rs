// Test-only graph-to-peer integration: real PipeWire, encoder, wire and receiver worker.
use std::{cell::RefCell,rc::Rc,io::{Read,Write,Result as IoResult},os::fd::OwnedFd,os::unix::net::UnixStream,process::{Command,Stdio},time::{Duration,Instant},thread::sleep,fs::File};
use wavelink_core::{decoder::Decoder,policy::Profile,session::State};
use wavelink_engine::Engine;
use wavelink_opus::BenchDecoder;
use wavelink_platform::live::LiveSession;

struct Trace { packets: Vec<(u32,u64,Vec<u8>)>, decoder: Decoder }
struct Tap { io: UnixStream, trace: Rc<RefCell<Trace>> }
impl Read for Tap {
    fn read(&mut self,b:&mut [u8])->IoResult<usize>{ self.io.read(b) }
}
impl Write for Tap {
    fn write(&mut self,b:&[u8])->IoResult<usize>{
        let n=self.io.write(b)?;
        let mut trace=self.trace.borrow_mut();
        let Trace{packets,decoder}= &mut *trace;
        decoder.feed(&b[..n],|f| {
            if f.header.kind==7 {
                assert!(packets.len()<512,"test capture bound");
                packets.push((f.header.seq,f.header.timestamp,f.payload.to_vec()));
            }
        }).expect("outbound framing");
        Ok(n)
    }
    fn flush(&mut self)->IoResult<()> { self.io.flush() }
}
fn ms(clock:Instant)->u64 {clock.elapsed().as_millis() as u64}
fn until(live:&mut LiveSession<Tap>,clock:Instant,mut ready:impl FnMut(&LiveSession<Tap>)->bool){
    let deadline=Instant::now()+Duration::from_secs(3);
    while !ready(live) {
        assert!(Instant::now()<deadline,"timeout: {:?}",live.state());
        live.poll(ms(clock)).expect("live session poll");
        sleep(Duration::from_millis(1));
    }
}
fn power(pcm:&[i16],channel:usize,f:f64)->f64 {
    let (mut re,mut im)=(0.0,0.0);
    for (i,pair) in pcm.chunks_exact(2).enumerate(){
        let phase=2.0*std::f64::consts::PI*f*i as f64/48000.0;
        re+=f64::from(pair[channel])*phase.cos();
        im+=f64::from(pair[channel])*phase.sin();
    }
    (re*re+im*im)/(960.0*960.0)
}
fn main(){
    assert_eq!(std::env::var("WAVELINK_ISOLATED_TEST").as_deref(),Ok("1"));
    let args:Vec<_>=std::env::args().collect();
    assert_eq!(args.len(),4,"jar wav receiver-log");
    let (host,phone)=UnixStream::pair().unwrap();
    host.set_nonblocking(true).unwrap();
    let input:OwnedFd=phone.try_clone().unwrap().into();
    let output:OwnedFd=phone.into();
    let mut child=Command::new("java").args(["-cp",&args[1],"io.github.ekkus93.wavelink.protocol.StdioReceiverKt"])
        .stdin(Stdio::from(input)).stdout(Stdio::from(output))
        .stderr(Stdio::from(File::create(&args[3]).unwrap())).spawn().unwrap();
    let trace=Rc::new(RefCell::new(Trace{packets:Vec::new(),decoder:Decoder::default()}));
    let clock=Instant::now();
    let engine=Engine::new(Tap{io:host,trace:trace.clone()},true,"private graph test","aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",0).unwrap();
    let mut live=LiveSession::new(engine);
    until(&mut live,clock,|l|l.state()==State::Authorizing);
    live.authorize(true,ms(clock)).unwrap();
    until(&mut live,clock,|l|l.state()==State::Ready);
    live.select(Profile::Balanced.config(),ms(clock)).unwrap();
    until(&mut live,clock,|l|l.state()==State::Ready);
    live.start(ms(clock)).unwrap();
    until(&mut live,clock,|l|l.state()==State::Streaming && l.sink_state().is_some_and(|s|s>=1));
    let mut player=Command::new("pw-play").args(["--target","wavelink.speaker",&args[2]]).spawn().unwrap();
    let deadline=Instant::now()+Duration::from_secs(5);
    let mut decoder=BenchDecoder::new().unwrap();
    let (mut seen,mut signal_frames)=(0usize,0usize);
    let mut sums=[0.0;4];
    while Instant::now()<deadline && signal_frames<16 {
        live.poll(ms(clock)).unwrap();
        let captured=trace.borrow();
        for (seq,ts,packet) in &captured.packets[seen..] {
            assert_eq!(*seq,seen as u32);
            assert_eq!(*ts,seen as u64*960);
            let mut pcm=[0i16;1920];
            assert_eq!(decoder.decode(packet,&mut pcm),Ok(960));
            let p=[power(&pcm,0,440.0),power(&pcm,0,660.0),power(&pcm,1,440.0),power(&pcm,1,660.0)];
            if p[0]+p[3]>100000.0 {
                signal_frames+=1;
                for i in 0..4 { sums[i]+=p[i]; }
            }
            seen+=1;
        }
        drop(captured);
        sleep(Duration::from_millis(1));
    }
    let _=player.kill();
    let _=player.wait();
    assert!(signal_frames>=16,"only {signal_frames} signal frames");
    assert!(sums[0]>3.0*sums[1] && sums[3]>3.0*sums[2],"channel tone powers: {sums:?}");
    live.stop("user_stop",ms(clock)).unwrap();
    until(&mut live,clock,|l|l.state()==State::Ready);
    assert!(live.sink_state().is_none());
    let count=trace.borrow().packets.len();
    assert!(count>=16);
    assert_eq!(live.counters().written_frames,count as u64);
    drop(live);
    let status=child.wait().unwrap();
    let log=std::fs::read_to_string(&args[3]).unwrap();
    assert!(log.contains(&format!("epoch=1 packets={count} synthetic_samples={}",count*960)),"{log}");
    assert!(!status.success() && log.contains("Peer disconnected"),"{status}: {log}");
    println!("Private graph -> real Linux LiveSession -> real Android PhoneConnection: {count} packets, {signal_frames} signal frames, L440/L660={:.2}, R660/R440={:.2}, STOP/EOF cleanup",sums[0]/sums[1].max(1.0),sums[3]/sums[2].max(1.0));
}
