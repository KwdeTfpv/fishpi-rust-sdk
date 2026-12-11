use super::Membership;
use crate::{Error, IdempotencyKey, Session};
use reqwest::Method;
use serde::{Deserialize, Serialize};
use std::str::FromStr;

#[derive(Debug, Clone, Copy, Eq, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum VipEffect {
    Rainbow,
    Neon,
    Fire,
    Ocean,
    Forest,
    Sunset,
    Metal,
    Galaxy,
}

#[derive(Debug, Clone, Copy, Eq, PartialEq)]
pub enum DisplayColor {
    Rgb([u8; 3]),
    Vip4(VipEffect),
}

impl FromStr for DisplayColor {
    type Err = Error;
    fn from_str(value: &str) -> Result<Self, Error> {
        if let Some(hex) = value
            .strip_prefix('#')
            .filter(|v| v.len() == 6 && v.bytes().all(|b| b.is_ascii_hexdigit()))
        {
            let mut rgb = [0; 3];
            for (idx, byte) in rgb.iter_mut().enumerate() {
                *byte = u8::from_str_radix(&hex[idx * 2..idx * 2 + 2], 16)
                    .map_err(|_| Error::InvalidInput("invalid RGB color"))?;
            }
            return Ok(Self::Rgb(rgb));
        }
        VipEffect::deserialize(
            serde::de::value::StrDeserializer::<serde::de::value::Error>::new(value),
        )
        .map(Self::Vip4)
        .map_err(|_| Error::InvalidInput("expected #RRGGBB or a VIP4 effect"))
    }
}
impl Serialize for DisplayColor {
    fn serialize<S: serde::Serializer>(&self, s: S) -> Result<S::Ok, S::Error> {
        match self {
            Self::Rgb([r, g, b]) => s.serialize_str(&format!("#{r:02X}{g:02X}{b:02X}")),
            Self::Vip4(effect) => effect.serialize(s),
        }
    }
}
impl<'de> Deserialize<'de> for DisplayColor {
    fn deserialize<D: serde::Deserializer<'de>>(d: D) -> Result<Self, D::Error> {
        String::deserialize(d)?
            .parse()
            .map_err(serde::de::Error::custom)
    }
}

#[derive(Debug, Clone, Default, Eq, PartialEq, Serialize, Deserialize)]
pub struct DisplayConfig {
    #[serde(skip_serializing_if = "Option::is_none")]
    pub bold: Option<bool>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub underline: Option<bool>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub color: Option<DisplayColor>,
}

#[derive(Debug, Clone, Deserialize)]
pub struct DisplayReceipt {
    pub config: DisplayConfig,
}

#[must_use]
pub struct PendingDisplayChange<'a> {
    session: &'a Session,
    key: IdempotencyKey,
    patch: DisplayConfig,
}
impl<'a> Membership<'a> {
    pub fn prepare_display_change(
        &self,
        patch: DisplayConfig,
        key: IdempotencyKey,
    ) -> Result<PendingDisplayChange<'a>, Error> {
        if patch == DisplayConfig::default() {
            return Err(Error::InvalidInput(
                "at least one display field is required",
            ));
        }
        Ok(PendingDisplayChange {
            session: self.0,
            key,
            patch,
        })
    }
}
impl PendingDisplayChange<'_> {
    pub fn patch(&self) -> &DisplayConfig {
        &self.patch
    }
    pub fn key(&self) -> &IdempotencyKey {
        &self.key
    }
    pub async fn apply(&self) -> Result<DisplayReceipt, Error> {
        self.session
            .api_write(
                Method::PUT,
                &["me", "membership", "config"],
                &self.key,
                &self.patch,
            )
            .await
    }
}
