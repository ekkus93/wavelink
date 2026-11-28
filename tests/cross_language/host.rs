// Test-only host wire adapter using actual pinned host session, codec and schemas.
#[path = "../../platform-linux/linux/core/src/framing.rs"] mod framing;
#[path = "../../platform-linux/linux/core/src/policy.rs"] mod policy;
#[path = "../../platform-linux/linux/core/src/session.rs"] mod session;
#[path = "../../platform-linux/linux/core/src/json.rs"] mod json;
#[path = "../../platform-linux/linux/core/src/wire.rs"] mod wire;
#[path = "../../platform-linux/linux/opus/src/lib.rs"] mod opus;
use std::io::{Read,Write};
use std::process::{Command,Stdio};
use std::fs::File;
use framing::Header;
use json::Value;
use policy::{AudioConfig,Profile};
use session::HostSession;

struct Link<W:Write,R:Read> { tx:W,rx:R,seq:u32, incoming:wire::ControlSequence }
impl<W:Write,R:Read> Link<W,R> {
    fn send(&mut self,kind:u8,stream:u32,seq:u32,ts:u64,payload:&[u8]) {
        let h=Header{kind,payload_len:payload.len().try_into().unwrap(),stream,seq,timestamp:ts};
        let mut bytes=h.encode().unwrap().to_vec();
        bytes.extend_from_slice(payload);
        for chunk in bytes.chunks(7) { self.tx.write_all(chunk).unwrap(); }
        self.tx.flush().unwrap();
    }
    fn control(&mut self,kind:u8,payload:&str) {
        wire::control(kind,payload.as_bytes()).unwrap();
        let seq=self.seq;
        self.seq=self.seq.wrapping_add(1);
        self.send(kind,0,seq,0,payload.as_bytes());
    }
    fn read(&mut self,kind:u8)->Value {
        let mut header=[0u8;32];
        self.rx.read_exact(&mut header).unwrap();
        let h=Header::decode(&header).unwrap();
        assert_eq!(h.kind,kind);
        self.incoming.receive(h.seq).unwrap();
        let mut bytes=vec![0;h.payload_len as usize];
        self.rx.read_exact(&mut bytes).unwrap();
        wire::control(h.kind,&bytes).unwrap()
    }
}
fn num(v:&Value,key:&str)->i64 { v.object().unwrap()[key].int().unwrap() }
fn string<'a>(v:&'a Value,key:&str)->&'a str { v.object().unwrap()[key].string().unwrap() }
fn flag(v:&Value,key:&str)->bool { v.object().unwrap()[key].boolean().unwrap() }
fn config_json(c:AudioConfig)->String {
    format!(r#"{{"stream":1,"codec":"opus","rate":48000,"channels":2,"bitrate":{},"frame_ms":{},"buffer_ms":{}}}"#,
        u32::from(c.bitrate_kbps)*1000,c.frame_ms,c.buffer_ms)
}
fn hex(bytes:&[u8])->String { bytes.iter().map(|b|format!("{b:02x}")).collect() }
fn main() {
    let args:Vec<_>=std::env::args().collect();
    assert_eq!(args.len(),4,"jar received.tsv expected.tsv");
    let mut child=Command::new("java").args(["-jar",&args[1],&args[2]])
        .stdin(Stdio::piped()).stdout(Stdio::piped()).stderr(Stdio::inherit()).spawn().unwrap();
    let mut link=Link{tx:child.stdin.take().unwrap(),rx:child.stdout.take().unwrap(),seq:0,incoming:Default::default()};
    let mut host=HostSession::new(true,0).unwrap(); // synthetic verified link, never physical evidence.
    let h=link.read(1);
    assert_eq!(string(&h,"role"),"phone");
    host.hello(true,1).unwrap();
    link.control(1,r#"{"role":"host","versions":["1.0"],"capabilities":["speaker.opus"],"nonce":"0123456789abcdef0123456789abcdef","name":"CI host"}"#);
    assert_eq!(string(&link.read(2),"status"),"pending");
    assert_eq!(string(&link.read(2),"status"),"approved");
    host.approve(false,true,2).unwrap();
    host.approve(true,true,3).unwrap();
    link.control(2,r#"{"status":"approved"}"#);
    let mut expected=File::create(&args[3]).unwrap();
    for profile in [Profile::Balanced,Profile::LowLatency] {
        let c=profile.config();
        host.select(c,4).unwrap();
        link.control(3,&config_json(c));
        let ack=link.read(4);
        assert!(flag(&ack,"accepted"));
        let negotiated=AudioConfig{bitrate_kbps:(num(&ack,"bitrate")/1000).try_into().unwrap(),
            frame_ms:num(&ack,"frame_ms").try_into().unwrap(),buffer_ms:num(&ack,"buffer_ms").try_into().unwrap()};
        assert_eq!(num(&ack,"bitrate"),i64::from(c.bitrate_kbps)*1000);
        host.select_ack(Some(negotiated),5).unwrap();
        let epoch=host.start(6).unwrap();
        link.control(5,&format!(r#"{{"stream":1,"epoch":{epoch},"seq0":0,"ts0":0}}"#));
        let ack=link.read(6);
        host.start_ack(num(&ack,"epoch").try_into().unwrap(),flag(&ack,"accepted"),7).unwrap();
        let mut enc=opus::Encoder::new(u32::from(c.bitrate_kbps)*1000).unwrap();
        let mut pcm=vec![0i16;c.samples_per_channel()*2];
        for i in 0..12 {
            let (_,seq,ts)=host.next_audio(8).unwrap();
            // Simulate one deliberate sender skip while preserving the media timeline.
            if i==4 { continue; }
            for (j,s) in pcm.iter_mut().enumerate() {
                let f=if j%2==0 {440.0} else {660.0};
                *s=(10000.0*(2.0*std::f64::consts::PI*f*(ts+j as u64/2) as f64/48000.0).sin()) as i16;
            }
            let mut packet=[0u8;opus::MAX_PACKET];
            let n=enc.encode(&pcm,&mut packet).unwrap();
            link.send(7,1,seq,ts,&packet[..n]);
            writeln!(expected,"{epoch}\t{}",hex(&packet[..n])).unwrap();
        }
        link.control(10,r#"{"token":123}"#);
        assert_eq!(num(&link.read(11),"token"),123);
        host.set_bitrate(112,9).unwrap();
        link.control(13,&format!(r#"{{"epoch":{epoch},"bitrate":112000}}"#));
        let ack=link.read(14);
        host.bitrate_ack(num(&ack,"epoch").try_into().unwrap(),flag(&ack,"accepted"),
            (num(&ack,"bitrate")/1000).try_into().unwrap(),10).unwrap();
        assert_eq!(host.config().unwrap().bitrate_kbps,112);
        let stop=host.stop(11).unwrap();
        link.control(8,&format!(r#"{{"stream":1,"epoch":{stop},"reason":"reconfigure"}}"#));
        let ack=link.read(9);
        host.stop_ack(num(&ack,"epoch").try_into().unwrap(),12).unwrap();
    }
    link.control(16,r#"{"reason":"user_disconnect"}"#);
    host.close();
    drop(link);
    assert!(child.wait().unwrap().success());
    println!("Actual host session + libopus encoder -> actual phone wire dispatcher: two profiles, 22 packets, STOP/restart, gap, PING/PONG and bitrate ACK");
}
