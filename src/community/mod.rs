mod articles;
mod discover;
mod rankings;
pub use rankings::*;
mod pet_profile;
pub use pet_profile::{PetProfile, Proficiency};
mod public_log;
pub use discover::{CityMember, DiscoverySample, Statistics};
pub use public_log::{ActivityLog, PublicActivity};
mod suggestions;
mod taxonomy;

use crate::{Error, FishPi, Pagination, Session, resource::Reader};
pub use articles::{
    ArticleFeed, ArticleKind, ArticleOrder, ArticleSummary, PublicAuthor, Stick, TopicFeed,
    TopicKind, TopicOrder,
};
use serde::Deserialize;
pub use suggestions::Suggestions;
pub use taxonomy::{Domain, Tag};

pub struct Community<'a>(pub(crate) Reader<'a>);

scoped!(FishPi, Community, community, guest);
scoped!(Session, Suggestions, suggestions, self);
impl Session {
    pub fn community(&self) -> Community<'_> {
        Community(Reader::Account(self))
    }
}

#[derive(Clone, Copy, Debug)]
pub struct PageRequest {
    page: u32,
    size: u8,
}

impl PageRequest {
    pub fn new(page: u32, size: u8) -> Result<Self, Error> {
        if !(1..=42_949_672).contains(&page) || !(1..=50).contains(&size) {
            return Err(Error::InvalidInput(
                "expected page 1..=42949672 and size 1..=50",
            ));
        }
        Ok(Self { page, size })
    }
    pub(crate) fn query(self) -> Vec<(&'static str, String)> {
        vec![page_param(self.page), size_param(self.size)]
    }
}

pub(crate) fn page_param(page: impl std::fmt::Display) -> (&'static str, String) {
    ("p", page.to_string())
}

pub(crate) fn size_param(size: impl std::fmt::Display) -> (&'static str, String) {
    ("size", size.to_string())
}
impl Default for PageRequest {
    fn default() -> Self {
        Self { page: 1, size: 20 }
    }
}

#[derive(Clone, Debug, Deserialize)]
pub struct Listing<T> {
    pub list: Vec<T>,
    pub pagination: Pagination,
}
