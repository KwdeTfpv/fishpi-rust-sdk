mod catalog;
mod choices;
mod progress;

pub use crate::member_pages::ProfessionDefinition;
use crate::{
    Error, Session,
    community::{Listing, page_param, size_param},
};
use crate::validation::is_ascii_digits;
pub use catalog::*;
pub use choices::*;
pub use progress::*;

pub struct AccountProfessions<'a>(&'a Session);

scoped!(Session, AccountProfessions, professions, self);

#[derive(Debug, Clone, Copy)]
pub struct ProfessionPage {
    page: u64,
    size: u8,
}

impl Default for ProfessionPage {
    fn default() -> Self {
        Self { page: 1, size: 20 }
    }
}

impl ProfessionPage {
    pub fn new(page: u64, size: u8) -> Result<Self, Error> {
        if page == 0 || !(1..=50).contains(&size) {
            return Err(Error::InvalidInput("invalid profession pagination"));
        }
        Ok(Self { page, size })
    }
    fn query(self) -> [(&'static str, String); 2] {
        [page_param(self.page), size_param(self.size)]
    }
}

pub type ProfessionList<T> = Listing<T>;

fn profession_id(value: &str) -> Result<&str, Error> {
    if !(1..=19).contains(&value.len()) || !is_ascii_digits(value) {
        return Err(Error::InvalidInput(
            "profession ID must be 1 to 19 decimal digits",
        ));
    }
    Ok(value)
}
