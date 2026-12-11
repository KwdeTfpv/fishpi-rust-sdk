mod claim;
mod create;
mod detail;

use super::Chatroom;
use crate::{Error, Session};
pub use claim::*;
pub use create::*;
pub use detail::*;
use serde::{Deserialize, Serialize};

pub struct RedPackets<'a>(&'a Session);
scoped!(Chatroom<'a>, RedPackets, red_packets, session);

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum PointLossConsent {
    IAcceptPossiblePointLoss,
}
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(try_from = "u8", into = "u8")]
pub enum Gesture {
    Rock,
    Scissors,
    Paper,
}
impl From<Gesture> for u8 {
    fn from(value: Gesture) -> Self {
        match value {
            Gesture::Rock => 0,
            Gesture::Scissors => 1,
            Gesture::Paper => 2,
        }
    }
}
impl TryFrom<u8> for Gesture {
    type Error = Error;
    fn try_from(value: u8) -> Result<Self, Error> {
        match value {
            0 => Ok(Self::Rock),
            1 => Ok(Self::Scissors),
            2 => Ok(Self::Paper),
            _ => Err(Error::Protocol("invalid gesture")),
        }
    }
}
