mod anonymous;
pub use anonymous::*;
mod article;
mod comments;
mod interactions;
mod location;
mod revisions;
pub use revisions::*;

use crate::{FishPi, Session, resource::Reader};
pub use article::*;
pub use comments::*;
pub use interactions::*;
pub use location::*;

pub struct Reading<'a>(pub(crate) Reader<'a>);

scoped!(FishPi, Reading, reading, guest);

impl Session {
    pub fn reading(&self) -> Reading<'_> {
        Reading(Reader::Account(self))
    }
}
