pub mod articles;
pub mod breezemoons;
pub mod comments;
pub mod images;
pub mod milestones;
pub mod repeater;
pub mod reports;

use crate::Session;
use serde::Serialize;

pub struct Content<'a>(&'a Session);

impl<'a> super::Administration<'a> {
    pub fn content(&self) -> Content<'a> {
        Content(self.0)
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize)]
#[serde(into = "u8")]
#[repr(u8)]
pub enum ModerationStatus {
    Normal = 0,
    Banned = 1,
}
impl From<ModerationStatus> for u8 {
    fn from(s: ModerationStatus) -> Self {
        s as u8
    }
}

#[derive(Serialize)]
struct Empty {}
