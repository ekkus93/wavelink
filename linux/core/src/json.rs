//! Bounded strict JSON subset for protocol and IPC. Integer numbers only.
use std::collections::BTreeMap;

#[derive(Clone, Debug, PartialEq, Eq)]
pub enum Value {
    Null,
    Bool(bool),
    Int(i64),
    String(String),
    Array(Vec<Value>),
    Object(BTreeMap<String, Value>),
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct Invalid;

pub fn parse(input: &[u8], limit: usize) -> Result<Value, Invalid> {
    if input.len() > limit {
        return Err(Invalid);
    }
    let mut p = Parser {
        input: std::str::from_utf8(input).map_err(|_| Invalid)?,
        pos: 0,
    };
    let v = p.value(0)?;
    p.ws();
    if p.pos != p.input.len() {
        return Err(Invalid);
    }
    Ok(v)
}

pub fn quote(s: &str) -> String {
    let mut out = String::from("\"");
    for c in s.chars() {
        match c {
            '"' => out.push_str("\\\""),
            '\\' => out.push_str("\\\\"),
            '\n' => out.push_str("\\n"),
            '\r' => out.push_str("\\r"),
            '\t' => out.push_str("\\t"),
            c if c < ' ' => out.push_str(&format!("\\u{:04x}", c as u32)),
            c => out.push(c),
        }
    }
    out.push('"');
    out
}

impl Value {
    pub fn object(&self) -> Result<&BTreeMap<String, Value>, Invalid> {
        match self {
            Self::Object(o) => Ok(o),
            _ => Err(Invalid),
        }
    }
    pub fn string(&self) -> Result<&str, Invalid> {
        match self {
            Self::String(s) => Ok(s),
            _ => Err(Invalid),
        }
    }
    pub fn int(&self) -> Result<i64, Invalid> {
        match self {
            Self::Int(n) => Ok(*n),
            _ => Err(Invalid),
        }
    }
    pub fn boolean(&self) -> Result<bool, Invalid> {
        match self {
            Self::Bool(b) => Ok(*b),
            _ => Err(Invalid),
        }
    }
}

struct Parser<'a> {
    input: &'a str,
    pos: usize,
}

impl Parser<'_> {
    fn peek(&self) -> Option<u8> {
        self.input.as_bytes().get(self.pos).copied()
    }
    fn ws(&mut self) {
        while matches!(self.peek(), Some(b' ' | b'\t' | b'\r' | b'\n')) {
            self.pos += 1;
        }
    }
    fn take(&mut self, b: u8) -> Result<(), Invalid> {
        if self.peek() != Some(b) {
            return Err(Invalid);
        }
        self.pos += 1;
        Ok(())
    }
    fn literal(&mut self, s: &str, v: Value) -> Result<Value, Invalid> {
        if !self.input[self.pos..].starts_with(s) {
            return Err(Invalid);
        }
        self.pos += s.len();
        Ok(v)
    }
    fn value(&mut self, depth: usize) -> Result<Value, Invalid> {
        self.ws();
        match self.peek() {
            Some(b'{') if depth < 8 => self.object(depth + 1),
            Some(b'[') if depth < 8 => self.array(depth + 1),
            Some(b'"') => Ok(Value::String(self.string()?)),
            Some(b't') => self.literal("true", Value::Bool(true)),
            Some(b'f') => self.literal("false", Value::Bool(false)),
            Some(b'n') => self.literal("null", Value::Null),
            Some(b'-' | b'0'..=b'9') => self.number(),
            _ => Err(Invalid),
        }
    }
    fn number(&mut self) -> Result<Value, Invalid> {
        let start = self.pos;
        if self.peek() == Some(b'-') {
            self.pos += 1;
        }
        match self.peek() {
            Some(b'0') => self.pos += 1,
            Some(b'1'..=b'9') => {
                while matches!(self.peek(), Some(b'0'..=b'9')) {
                    self.pos += 1;
                }
            }
            _ => return Err(Invalid),
        }
        let n: i64 = self.input[start..self.pos].parse().map_err(|_| Invalid)?;
        if !(-9_007_199_254_740_991..=9_007_199_254_740_991).contains(&n) {
            return Err(Invalid);
        }
        Ok(Value::Int(n))
    }
    fn hex4(&mut self) -> Result<u32, Invalid> {
        let mut n = 0;
        for _ in 0..4 {
            let b = self.peek().ok_or(Invalid)?;
            n = n * 16 + (b as char).to_digit(16).ok_or(Invalid)?;
            self.pos += 1;
        }
        Ok(n)
    }
    fn string(&mut self) -> Result<String, Invalid> {
        self.take(b'"')?;
        let mut s = String::new();
        loop {
            let c = self.input[self.pos..].chars().next().ok_or(Invalid)?;
            self.pos += c.len_utf8();
            match c {
                '"' => return Ok(s),
                '\\' => {
                    let b = self.peek().ok_or(Invalid)?;
                    self.pos += 1;
                    match b {
                        b'"' => s.push('"'),
                        b'\\' => s.push('\\'),
                        b'/' => s.push('/'),
                        b'b' => s.push('\u{8}'),
                        b'f' => s.push('\u{c}'),
                        b'n' => s.push('\n'),
                        b'r' => s.push('\r'),
                        b't' => s.push('\t'),
                        b'u' => {
                            let mut n = self.hex4()?;
                            if (0xd800..=0xdbff).contains(&n) {
                                self.take(b'\\')?;
                                self.take(b'u')?;
                                let low = self.hex4()?;
                                if !(0xdc00..=0xdfff).contains(&low) {
                                    return Err(Invalid);
                                }
                                n = 0x10000 + ((n - 0xd800) << 10) + low - 0xdc00;
                            }
                            s.push(char::from_u32(n).ok_or(Invalid)?);
                        }
                        _ => return Err(Invalid),
                    }
                }
                c if c < ' ' => return Err(Invalid),
                c => s.push(c),
            }
        }
    }
    fn object(&mut self, depth: usize) -> Result<Value, Invalid> {
        self.take(b'{')?;
        self.ws();
        let mut o = BTreeMap::new();
        if self.peek() == Some(b'}') {
            self.pos += 1;
            return Ok(Value::Object(o));
        }
        loop {
            self.ws();
            let k = self.string()?;
            self.ws();
            self.take(b':')?;
            let v = self.value(depth)?;
            if o.insert(k, v).is_some() {
                return Err(Invalid);
            }
            self.ws();
            match self.peek() {
                Some(b'}') => {
                    self.pos += 1;
                    return Ok(Value::Object(o));
                }
                Some(b',') => self.pos += 1,
                _ => return Err(Invalid),
            }
        }
    }
    fn array(&mut self, depth: usize) -> Result<Value, Invalid> {
        self.take(b'[')?;
        self.ws();
        let mut a = Vec::new();
        if self.peek() == Some(b']') {
            self.pos += 1;
            return Ok(Value::Array(a));
        }
        loop {
            a.push(self.value(depth)?);
            self.ws();
            match self.peek() {
                Some(b']') => {
                    self.pos += 1;
                    return Ok(Value::Array(a));
                }
                Some(b',') => self.pos += 1,
                _ => return Err(Invalid),
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn strict_and_bounded() {
        for bad in [
            r#"{"a":1,"\u0061":2}"#,
            r#"{"x":1.0}"#,
            r#"{"x":01}"#,
            r#"{"x":NaN}"#,
            r#"{"x":9007199254740992}"#,
            r#"{"x":"\ud800"}"#,
            r#"{"x":1,}"#,
            "[[[[[[[[[0]]]]]]]]]",
            "true false",
        ] {
            assert!(parse(bad.as_bytes(), 4096).is_err(), "{bad}");
        }
        assert!(parse(&[0xff], 4096).is_err());
        assert!(parse(b"null", 3).is_err());
        let s = "hello\n🌊\"\\";
        assert_eq!(
            parse(quote(s).as_bytes(), 4096),
            Ok(Value::String(s.into()))
        );
        assert_eq!(
            parse(br#""\ud83c\udf0a""#, 4096),
            Ok(Value::String("🌊".into()))
        );
    }
}
