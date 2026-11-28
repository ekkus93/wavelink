// Exercise actual Rust semantic parser against candidate corpus exported by Python.
#[path = "../../platform-linux/linux/core/src/json.rs"] mod json;
#[path = "../../platform-linux/linux/core/src/wire.rs"] mod wire;
#[path = "../../platform-linux/linux/core/src/framing.rs"] mod framing;

fn hex(s:&str)->Vec<u8> { (0..s.len()).step_by(2).map(|i|u8::from_str_radix(&s[i..i+2],16).unwrap()).collect() }
fn main() {
    let args:Vec<_>=std::env::args().collect();
    let data=std::fs::read_to_string(&args[1]).unwrap();
    let mut positive=0;
    let mut negative=0;
    for line in data.lines() {
        let f:Vec<_>=line.split('\t').collect();
        let bytes=hex(f[3]);
        let header=framing::Header::decode(bytes[..32].try_into().unwrap()).unwrap();
        assert_eq!(bytes.len(),32+header.payload_len as usize);
        if header.kind==7 { continue; }
        if f[0]=="accept" {
            assert!(wire::control(header.kind,&bytes[32..]).is_ok(),"{}",f[1]);
            positive+=1;
        } else if f[1]!="wrong_role" {
            assert!(wire::control(header.kind,&bytes[32..]).is_err(),"{}",f[1]);
            negative+=1;
        }
    }
    assert_eq!(positive,23);
    assert_eq!(negative,13);
    println!("Actual Rust schema: {positive} valid control frames, {negative} malformed control frames rejected; direction-only case tested by session adapter separately");
}
