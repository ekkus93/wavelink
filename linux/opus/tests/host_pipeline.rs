//! Simulated receiver uses the production host framing, writer, session,
//! queue and native codec. This is not Android/radio integration.
use std::f64::consts::TAU;
use std::io::{self, Write};
use wavelink_core::audio_queue::AudioQueue;
use wavelink_core::decoder::Decoder;
use wavelink_core::pcm_ring::stereo_ring;
use wavelink_core::policy::Profile;
use wavelink_core::session::HostSession;
use wavelink_core::writer::{FrameWriter, Progress};
use wavelink_opus::{BenchDecoder, Encoder, MAX_PACKET};

struct FragmentedPeer<'a> {
    framing: &'a mut Decoder,
    codec: &'a mut BenchDecoder,
    decoded: &'a mut Vec<i16>,
    seqs: &'a mut Vec<(u32, u64)>,
    max_write: usize,
}

impl Write for FragmentedPeer<'_> {
    fn write(&mut self, data: &[u8]) -> io::Result<usize> {
        let count = data.len().min(self.max_write);
        self.framing
            .feed(&data[..count], |frame| {
                assert_eq!(frame.header.kind, 7);
                let mut pcm = [0; 1920];
                assert_eq!(self.codec.decode(frame.payload, &mut pcm), Ok(960));
                self.decoded.extend_from_slice(&pcm);
                self.seqs.push((frame.header.seq, frame.header.timestamp));
            })
            .map_err(|_| io::ErrorKind::InvalidData)?;
        Ok(count)
    }

    fn flush(&mut self) -> io::Result<()> {
        Ok(())
    }
}

fn tone(sample: usize, hz: f64) -> i16 {
    (12000.0 * (TAU * hz * sample as f64 / 48000.0).sin()) as i16
}

#[test]
fn synthetic_pcm_to_fragmented_opus_peer_and_fresh_epoch() {
    let config = Profile::Balanced.config();
    let mut session = HostSession::new(true, 0).unwrap();
    session.hello(true, 1).unwrap();
    session.approve(true, true, 2).unwrap();
    session.approve(false, true, 3).unwrap();
    session.select(config, 4).unwrap();
    session.select_ack(Some(config), 5).unwrap();
    let mut encoder = Encoder::new(128000).unwrap();
    let mut codec = BenchDecoder::new().unwrap();
    let mut framing = Decoder::default();
    let mut writer = FrameWriter::default();
    let (mut producer, mut consumer) = stereo_ring(1920).unwrap();

    for epoch in 1..=2 {
        let start = 10 + u64::from(epoch - 1) * 1000;
        assert_eq!(session.start(start), Ok(epoch));
        session.start_ack(epoch, true, start + 1).unwrap();
        let mut queue = AudioQueue::new(epoch, 20).unwrap();
        let mut seqs = Vec::new();
        let mut decoded = Vec::new();
        let mut pcm = [0; 1920];
        let mut packet = [0; MAX_PACKET];
        for frame in 0..20 {
            let now = start + 2 + frame as u64 * 20;
            for (i, stereo) in pcm.chunks_exact_mut(2).enumerate() {
                let n = frame * 960 + i;
                stereo[0] = tone(n, 440.0);
                stereo[1] = tone(n, 660.0);
            }
            assert_eq!(producer.push(&pcm), Some(960));
            let mut assembled = [0; 1920];
            assert_eq!(consumer.pop(&mut assembled), Some(960));
            assert_eq!(assembled, pcm);
            let (e, seq, ts) = session.next_audio(now).unwrap();
            let length = encoder.encode(&assembled, &mut packet).unwrap();
            let encoded = wavelink_core::audio_queue::Packet::new(
                e,
                seq,
                ts,
                now,
                &packet[..length],
            )
            .unwrap();
            queue.push(encoded, now).unwrap();
            let next = queue.pop(now).unwrap();
            assert_eq!(next.epoch(), epoch);
            writer.start(next.header(), next.payload(), now).unwrap();
            let mut peer = FragmentedPeer {
                framing: &mut framing,
                codec: &mut codec,
                decoded: &mut decoded,
                seqs: &mut seqs,
                max_write: frame % 31 + 1,
            };
            while writer.step(&mut peer, now).unwrap() == Progress::Pending {}
        }
        assert!(framing.at_frame_boundary());
        assert_eq!(decoded.len(), 20 * 1920);
        assert!(decoded.iter().any(|&x| x != 0));
        assert_eq!(
            seqs,
            (0..20).map(|i| (i, u64::from(i) * 960)).collect::<Vec<_>>()
        );
        assert!(queue.is_empty());
        assert_eq!(queue.dropped(), 0);
        assert_eq!(session.stop(start + 410), Ok(epoch));
        session.stop_ack(epoch, start + 411).unwrap();
        encoder.reset().unwrap();
        codec.reset().unwrap();
    }
}
