mod commands;
mod paragraphs;

use crate::{Error, Session};
pub use commands::*;
pub use paragraphs::*;
use serde::{Deserialize, Serialize};
use crate::validation::has_control;

pub struct Commenting<'a>(&'a Session);

scoped!(Session, Commenting, commenting, self);

#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(try_from = "String")]
pub struct ParagraphAnchor(String);

impl TryFrom<String> for ParagraphAnchor {
    type Error = &'static str;
    fn try_from(id: String) -> Result<Self, Self::Error> {
        if id.len() == 64
            && id
                .bytes()
                .all(|b| b.is_ascii_digit() || matches!(b, b'a'..=b'f'))
        {
            Ok(Self(id))
        } else {
            Err("expected a 64-character lowercase hexadecimal paragraph anchor")
        }
    }
}

impl ParagraphAnchor {
    pub fn new(id: &str) -> Result<Self, Error> {
        Self::try_from(id.to_owned()).map_err(Error::InvalidInput)
    }

    pub fn as_str(&self) -> &str {
        &self.0
    }
}

fn validate_id(id: &str) -> Result<(), Error> {
    if id.trim().is_empty() || matches!(id, "." | "..") || has_control(id) {
        Err(Error::InvalidInput("invalid article or comment ID"))
    } else {
        Ok(())
    }
}
