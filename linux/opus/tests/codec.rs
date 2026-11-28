use std::f64::consts::TAU;
use wavelink_opus::{BenchDecoder, Encoder, Error, MAX_PACKET};

// Agent 3 fixture protocol/fixtures/audio-v1.json at 619b435b18fbec6d64e1f537d3857e053e2f4635.
const SHARED_PACKET: &str = "fcca9458e35950f1b0d0ee4bb612d0e040fbbddded8594c869695f1fcbbf180958a95a703624cbc40e5b39f8030f15f804f37fb990a8e2dbb3c043372512dbbebbb60659eea2fa3acde20f96202eb12540f33a5b3b7c565c994a9bc9f76c028ef67f01c94d897eb329b9575fe613d557a8b8fa3bf0eea0f79c2d34e8df0bea1a43f720cc884c941fe847046692dcbf9dd04f4ade7ea41fa7bafe5b2d13484641c23db2e0151ee0cf115262b308869389e08450fbce35dcb8fd8e54058f97d1ccc115e6f18f0885abb059bde452a20ebaa7c800000000056174e5d9a1dd9e254cf8429a4f062f136d03fa3eaea1cb61c3fad14ce48fa19f973ddcf13db06d6ad860cccec4439f4063dfba21cfa4fced35c245a9bd52257ea7798dd8bd47b9ca464752a3f3a6a9590b93f7b27896f5ee2a0621ab11bb791a996c15fde918832fa2d139cd71eb9dc53e81294c54f7071e11fa20192d45345123570213abdc88e02d96fcf103a45be0b463e963104999d92ad483a2ac882820d92efb36ef05b88c67c231711ef7ceb489f754ad559c31aa6286c0383954cbd5c7ac03e3646c60899d24325b";

#[test]
fn decode_shared_opus_packet() {
    let packet: Vec<u8> = SHARED_PACKET
        .as_bytes()
        .chunks_exact(2)
        .map(|pair| u8::from_str_radix(std::str::from_utf8(pair).unwrap(), 16).unwrap())
        .collect();
    let mut decoder = BenchDecoder::new().unwrap();
    let mut pcm = [0; 1920];
    assert_eq!(decoder.decode(&packet, &mut pcm), Ok(960));
    assert!(pcm.iter().any(|&sample| sample != 0));
}

fn tone(index: usize, hz: f64) -> i16 {
    (12000.0 * (TAU * hz * index as f64 / 48000.0).sin()) as i16
}

fn energy_at(pcm: &[i16], channel: usize, hz: f64) -> f64 {
    let (mut sin, mut cos) = (0.0, 0.0);
    for (index, frame) in pcm.chunks_exact(2).enumerate() {
        let phase = TAU * hz * index as f64 / 48000.0;
        sin += f64::from(frame[channel]) * phase.sin();
        cos += f64::from(frame[channel]) * phase.cos();
    }
    sin * sin + cos * cos
}

#[test]
fn actual_codec_stereo_duration_and_frequency() {
    for frame_samples in [480, 960] {
        let mut encoder = Encoder::new(128000).unwrap();
        let mut decoder = BenchDecoder::new().unwrap();
        let mut packet = [0; MAX_PACKET];
        let mut input = vec![0; frame_samples * 2];
        let mut output = vec![0; frame_samples * 2];
        let mut recorded = Vec::new();
        for frame in 0..50 {
            for (i, stereo) in input.chunks_exact_mut(2).enumerate() {
                let index = frame * frame_samples + i;
                stereo[0] = tone(index, 440.0);
                stereo[1] = tone(index, 660.0);
            }
            let size = encoder.encode(&input, &mut packet).unwrap();
            assert!((1..=MAX_PACKET).contains(&size));
            assert_eq!(
                decoder.decode(&packet[..size], &mut output),
                Ok(frame_samples)
            );
            if frame >= 5 {
                recorded.extend_from_slice(&output);
            }
        }
        assert_eq!(recorded.len(), 45 * frame_samples * 2);
        assert!(energy_at(&recorded, 0, 440.0) > 10.0 * energy_at(&recorded, 0, 660.0));
        assert!(energy_at(&recorded, 1, 660.0) > 10.0 * energy_at(&recorded, 1, 440.0));
        encoder.reset().unwrap();
        decoder.reset().unwrap();
    }
}

#[test]
fn reject_invalid_inputs() {
    assert!(matches!(Encoder::new(31999), Err(Error::InvalidBitrate)));
    let mut encoder = Encoder::new(128000).unwrap();
    let mut packet = [0; MAX_PACKET];
    assert_eq!(
        encoder.encode(&[0; 959], &mut packet),
        Err(Error::InvalidFrame)
    );
    assert_eq!(encoder.set_bitrate(256001), Err(Error::InvalidBitrate));
    let mut decoder = BenchDecoder::new().unwrap();
    assert_eq!(
        decoder.decode(&[], &mut [0; 1920]),
        Err(Error::InvalidPacket)
    );
    assert_eq!(
        decoder.decode(&[0; MAX_PACKET + 1], &mut [0; 1920]),
        Err(Error::InvalidPacket)
    );
}
