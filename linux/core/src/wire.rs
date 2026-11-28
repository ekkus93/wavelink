//! Candidate semantic contract: Agent 3 PROTOCOL_FREEZE_PROPOSAL.md.
//! Do not enable physical peer exchange until common contract approval.
use crate::json::{parse, Invalid, Value};
use std::collections::BTreeMap;

type Object = BTreeMap<String, Value>;

fn get<'a>(o: &'a Object, k: &str) -> Result<&'a Value, Invalid> {
    o.get(k).ok_or(Invalid)
}

fn keys(o: &Object, required: &[&str], optional: &[&str]) -> Result<(), Invalid> {
    if required.iter().any(|k| !o.contains_key(*k))
        || o.keys()
            .any(|k| !required.contains(&k.as_str()) && !optional.contains(&k.as_str()))
    {
        return Err(Invalid);
    }
    Ok(())
}

fn number(o: &Object, k: &str, low: i64, high: i64) -> Result<i64, Invalid> {
    let n = get(o, k)?.int()?;
    if (low..=high).contains(&n) {
        Ok(n)
    } else {
        Err(Invalid)
    }
}

fn one_of(o: &Object, k: &str, allowed: &[&str]) -> Result<(), Invalid> {
    if allowed.contains(&get(o, k)?.string()?) {
        Ok(())
    } else {
        Err(Invalid)
    }
}

fn optional_enum(o: &Object, k: &str, allowed: &[&str]) -> Result<(), Invalid> {
    if o.contains_key(k) {
        one_of(o, k, allowed)?;
    }
    Ok(())
}

fn epoch(o: &Object) -> Result<(), Invalid> {
    number(o, "epoch", 1, u32::MAX as i64)?;
    Ok(())
}

const CONFIG: &[&str] = &[
    "stream",
    "codec",
    "rate",
    "channels",
    "bitrate",
    "frame_ms",
    "buffer_ms",
];
fn config(o: &Object) -> Result<(), Invalid> {
    number(o, "stream", 1, 1)?;
    one_of(o, "codec", &["opus"])?;
    number(o, "rate", 48000, 48000)?;
    number(o, "channels", 2, 2)?;
    number(o, "bitrate", 32000, 256000)?;
    let frame = number(o, "frame_ms", 10, 20)?;
    if !matches!(frame, 10 | 20) {
        return Err(Invalid);
    }
    number(o, "buffer_ms", 30, 150)?;
    Ok(())
}

const AUTH: &[&str] = &[
    "user_denied",
    "approval_timeout",
    "unpaired",
    "revoked",
    "insecure_link",
    "busy",
    "onboarding_closed",
];
const SELECT: &[&str] = &[
    "unsupported_codec",
    "unsupported_format",
    "invalid_config",
    "unavailable",
];
const START: &[&str] = &["invalid_epoch", "not_ready", "unavailable", "focus_lost"];
const STOP: &[&str] = &[
    "user_stop",
    "idle",
    "reconfigure",
    "focus_lost",
    "resync",
    "route_lost",
];
const CLOSE: &[&str] = &[
    "user_disconnect",
    "authorization_denied",
    "protocol_error",
    "timeout",
    "transport_error",
    "unavailable",
    "revoked",
    "busy",
];
const ERROR: &[&str] = &[
    "bad_frame",
    "bad_json",
    "bad_schema",
    "bad_state",
    "unsupported_version",
    "unauthorized",
    "invalid_epoch",
    "timeout",
    "codec_error",
    "audio_unavailable",
    "internal_error",
];
const FOCUS: &[&str] = &["focused", "ducked", "lost_transient", "lost", "unavailable"];
const ROUTE: &[&str] = &[
    "speaker",
    "wired_headphones",
    "bluetooth",
    "earpiece",
    "usb",
    "other",
    "unknown",
];

pub fn control(kind: u8, payload: &[u8]) -> Result<Value, Invalid> {
    let value = parse(payload, 4096)?;
    let o = value.object()?;
    match kind {
        1 => {
            keys(
                o,
                &["role", "versions", "capabilities", "nonce", "name"],
                &[],
            )?;
            one_of(o, "role", &["host", "phone"])?;
            for (key, expected) in [("versions", "1.0"), ("capabilities", "speaker.opus")] {
                if get(o, key)? != &Value::Array(vec![Value::String(expected.into())]) {
                    return Err(Invalid);
                }
            }
            let nonce = get(o, "nonce")?.string()?;
            if nonce.len() != 32
                || !nonce.bytes().all(|b| b.is_ascii_hexdigit())
                || get(o, "name")?.string()?.len() > 64
            {
                return Err(Invalid);
            }
        }
        2 => {
            keys(o, &["status"], &["reason"])?;
            one_of(o, "status", &["pending", "approved", "denied"])?;
            optional_enum(o, "reason", AUTH)?;
        }
        3 => {
            keys(o, CONFIG, &[])?;
            config(o)?;
        }
        4 => {
            if get(o, "accepted")?.boolean()? {
                let mut required = CONFIG.to_vec();
                required.push("accepted");
                keys(o, &required, &[])?;
                config(o)?;
            } else {
                keys(o, &["accepted"], &["reason"])?;
                optional_enum(o, "reason", SELECT)?;
            }
        }
        5 => {
            keys(o, &["stream", "epoch", "seq0", "ts0"], &[])?;
            number(o, "stream", 1, 1)?;
            epoch(o)?;
            number(o, "seq0", 0, 0)?;
            number(o, "ts0", 0, 0)?;
        }
        6 => {
            let accepted = get(o, "accepted")?.boolean()?;
            keys(
                o,
                &["stream", "epoch", "accepted"],
                if accepted { &[] } else { &["reason"] },
            )?;
            number(o, "stream", 1, 1)?;
            epoch(o)?;
            optional_enum(o, "reason", START)?;
        }
        8 | 9 => {
            keys(
                o,
                if kind == 8 {
                    &["stream", "epoch", "reason"]
                } else {
                    &["stream", "epoch"]
                },
                &[],
            )?;
            number(o, "stream", 1, 1)?;
            epoch(o)?;
            if kind == 8 {
                one_of(o, "reason", STOP)?;
            }
        }
        10 | 11 => {
            keys(o, &["token"], &[])?;
            number(o, "token", 0, u32::MAX as i64)?;
        }
        12 => {
            keys(
                o,
                &[
                    "epoch",
                    "buffered_ms",
                    "underruns",
                    "dropped_frames",
                    "last_seq",
                    "rendered_samples",
                    "muted",
                    "focus_state",
                    "route",
                ],
                &[],
            )?;
            epoch(o)?;
            number(o, "buffered_ms", 0, 250)?;
            for k in ["underruns", "dropped_frames", "rendered_samples"] {
                number(o, k, 0, 9_007_199_254_740_991)?;
            }
            if get(o, "last_seq")? != &Value::Null {
                number(o, "last_seq", 0, u32::MAX as i64)?;
            }
            get(o, "muted")?.boolean()?;
            one_of(o, "focus_state", FOCUS)?;
            one_of(o, "route", ROUTE)?;
        }
        13 | 14 => {
            keys(
                o,
                if kind == 13 {
                    &["epoch", "bitrate"]
                } else {
                    &["epoch", "accepted", "bitrate"]
                },
                &[],
            )?;
            epoch(o)?;
            number(o, "bitrate", 32000, 256000)?;
            if kind == 14 {
                get(o, "accepted")?.boolean()?;
            }
        }
        15 => {
            keys(o, &["code", "fatal"], &["detail"])?;
            one_of(o, "code", ERROR)?;
            get(o, "fatal")?.boolean()?;
            if let Some(detail) = o.get("detail") {
                if detail.string()?.len() > 256 {
                    return Err(Invalid);
                }
            }
        }
        16 => {
            keys(o, &["reason"], &[])?;
            one_of(o, "reason", CLOSE)?;
        }
        _ => return Err(Invalid),
    }
    Ok(value)
}

#[derive(Default)]
pub struct ControlSequence(u32);

impl ControlSequence {
    pub fn receive(&mut self, seq: u32) -> Result<(), Invalid> {
        if seq != self.0 {
            return Err(Invalid);
        }
        self.0 = self.0.wrapping_add(1);
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn schema_and_sequence() {
        assert!(control(10, br#"{"token":4294967295}"#).is_ok());
        assert!(control(10, br#"{"token":4294967296}"#).is_err());
        assert!(control(10, br#"{"token":0,"extra":0}"#).is_err());
        assert!(control(10, br#"{"token":0,"token":1}"#).is_err());
        assert!(control(4, br#"{"accepted":true}"#).is_err());
        assert!(control(4, br#"{"accepted":false,"reason":"unavailable"}"#).is_ok());
        assert!(control(3, br#"{"stream":1,"codec":"opus","rate":48000,"channels":2,"bitrate":128000,"frame_ms":20,"buffer_ms":60}"#).is_ok());
        assert!(control(3, br#"{"stream":1,"codec":"opus","rate":48000,"channels":2,"bitrate":128,"frame_ms":20,"buffer_ms":60}"#).is_err());
        let mut seq = ControlSequence(u32::MAX);
        assert!(seq.receive(u32::MAX).is_ok());
        assert!(seq.receive(0).is_ok());
        assert!(seq.receive(2).is_err());
        assert!(seq.receive(1).is_ok());
    }
}
