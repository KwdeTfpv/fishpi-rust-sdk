use crate::Error;
use serde::{
    Deserialize, Deserializer, Serialize,
    de::{self, MapAccess, SeqAccess, Visitor},
};
use std::{
    collections::HashSet,
    fmt,
    io::{self, Write},
};

const MAX_BODY: usize = 16 * 1024 * 1024;

struct Budget(usize);
impl Write for Budget {
    fn write(&mut self, bytes: &[u8]) -> io::Result<usize> {
        self.0 = self
            .0
            .checked_sub(bytes.len())
            .ok_or_else(|| io::Error::other("profession body exceeds 16 MiB"))?;
        Ok(bytes.len())
    }
    fn flush(&mut self) -> io::Result<()> {
        Ok(())
    }
}

pub(super) fn check_body_size(body: &impl Serialize) -> Result<(), Error> {
    serde_json::to_writer(Budget(MAX_BODY), body)
        .map_err(|_| Error::InvalidInput("profession JSON body exceeds 16 MiB"))
}

#[derive(Clone, Copy, Debug, Serialize)]
#[serde(transparent)]
pub struct JsonText<'a>(&'a str);
impl<'a> JsonText<'a> {
    pub fn parse(text: &'a str) -> Result<Self, Error> {
        validate(text, false)?;
        Ok(Self(text))
    }
    pub fn as_str(self) -> &'a str {
        self.0
    }
}

pub(super) fn validate(text: &str, object: bool) -> Result<(), Error> {
    if text.len() > MAX_BODY {
        return Err(Error::InvalidInput("profession JSON text exceeds 16 MiB"));
    }
    let mut decoder = serde_json::Deserializer::from_str(text);
    let result = if object {
        decoder.deserialize_map(Check)
    } else {
        decoder.deserialize_any(Check)
    };
    result.and_then(|_| decoder.end()).map_err(|_| {
        if object {
            Error::InvalidInput("expected a JSON object without duplicate keys in configJson")
        } else {
            Error::InvalidInput("expected valid profession JSON text without duplicate keys")
        }
    })
}

struct Check;
impl<'de> Deserialize<'de> for Check {
    fn deserialize<D: Deserializer<'de>>(decoder: D) -> Result<Self, D::Error> {
        decoder.deserialize_any(Check)?;
        Ok(Check)
    }
}
impl<'de> Visitor<'de> for Check {
    type Value = ();
    fn expecting(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.write_str("JSON without duplicate object keys")
    }
    fn visit_map<A: MapAccess<'de>>(self, mut object: A) -> Result<(), A::Error> {
        let mut keys = HashSet::new();
        while let Some(key) = object.next_key::<String>()? {
            if !keys.insert(key) {
                return Err(de::Error::custom("duplicate profession JSON key"));
            }
            object.next_value::<Check>()?;
        }
        Ok(())
    }
    fn visit_seq<A: SeqAccess<'de>>(self, mut items: A) -> Result<(), A::Error> {
        while items.next_element::<Check>()?.is_some() {}
        Ok(())
    }
    fn visit_unit<E: de::Error>(self) -> Result<(), E> {
        Ok(())
    }
    fn visit_bool<E: de::Error>(self, _: bool) -> Result<(), E> {
        Ok(())
    }
    fn visit_i64<E: de::Error>(self, _: i64) -> Result<(), E> {
        Ok(())
    }
    fn visit_u64<E: de::Error>(self, _: u64) -> Result<(), E> {
        Ok(())
    }
    fn visit_f64<E: de::Error>(self, _: f64) -> Result<(), E> {
        Ok(())
    }
    fn visit_str<E: de::Error>(self, _: &str) -> Result<(), E> {
        Ok(())
    }
}
