// Compile against the actual candidate branch framing and decoder, not copies.
#[path = "../../platform-linux/linux/core/src/framing.rs"]
mod framing;
#[path = "../../platform-linux/linux/core/src/decoder.rs"]
mod decoder;
use framing::Header;
use decoder::Decoder;

fn hex(s: &str) -> Vec<u8> {
    assert_eq!(s.len() % 2, 0);
    (0..s.len()).step_by(2).map(|i| u8::from_str_radix(&s[i..i+2], 16).unwrap()).collect()
}
fn main() {
    let path = std::env::args().nth(1).expect("TSV path");
    let text = std::fs::read_to_string(path).unwrap();
    let mut count = 0;
    for line in text.lines() {
        let f: Vec<_> = line.split('\t').collect();
        let payload = hex(f[5]);
        let wire = hex(f[6]);
        let expected = Header { kind:f[1].parse().unwrap(), stream:f[2].parse().unwrap(),
            seq:f[3].parse().unwrap(), timestamp:f[4].parse().unwrap(),
            payload_len:payload.len().try_into().unwrap() };
        assert_eq!(expected.encode().unwrap().as_slice(), &wire[..32], "{}", f[0]);
        for split in 0..=wire.len() {
            let mut d = Decoder::default();
            let mut emitted = 0;
            let mut consume = |frame: decoder::Frame<'_>| {
                assert_eq!(frame.header, expected, "{}", f[0]);
                assert_eq!(frame.payload, payload.as_slice(), "{}", f[0]);
                emitted += 1;
            };
            d.feed(&wire[..split], &mut consume).unwrap();
            d.feed(&wire[split..], &mut consume).unwrap();
            assert!(d.at_frame_boundary());
            assert_eq!(emitted, 1);
        }
        count += 1;
    }
    assert!(count > 0);
    println!("Rust actual candidate: {count} golden frames, all byte splits passed");
}
