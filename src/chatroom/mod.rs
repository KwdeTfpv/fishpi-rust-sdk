mod announcement;
mod cards;
mod catalog;
pub use cards::*;
pub use catalog::*;
mod history;
pub mod packets;
mod roster;

pub use announcement::*;
pub use roster::*;
mod message;
mod pet;
mod reactions;
mod send;

pub use history::*;
pub use message::*;
pub use pet::*;
pub use send::*;

use crate::{Error, Session};
use serde::{Deserialize, Serialize};
use crate::validation::is_ascii_digits;

pub struct Chatroom<'a> {
    session: &'a Session,
}

impl Session {
    pub fn chatroom(&self) -> Chatroom<'_> {
        Chatroom { session: self }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, Hash, Serialize, Deserialize)]
#[serde(try_from = "String")]
pub struct MessageId(String);

impl MessageId {
    pub fn new(id: &str) -> Result<Self, Error> {
        id.to_owned().try_into()
    }

    pub fn as_str(&self) -> &str {
        &self.0
    }
}

impl TryFrom<String> for MessageId {
    type Error = Error;

    fn try_from(id: String) -> Result<Self, Self::Error> {
        if id.is_empty() || !is_ascii_digits(&id) {
            return Err(Error::InvalidInput("message ID must be decimal digits"));
        }
        Ok(Self(id))
    }
}
