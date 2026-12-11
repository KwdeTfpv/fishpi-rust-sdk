mod emotions;
mod groups;
mod items;
mod sharing;

use crate::{
    Error, IdempotencyKey, Session,
    community::{Listing, page_param, size_param},
};
use crate::validation::{has_control, utf16_within};
pub use emotions::{EmotionOptions, FrequentEmotions};
pub use groups::{DeleteGroupConfirmation, DeletedGroup, EmojiGroup, GroupKind, GroupSettings};
pub use items::{
    AddedItem, DeletedItem, EmojiItem, ImageSource, ItemSettings, RemoveItemConfirmation,
};
use reqwest::Method;
use serde::{Deserialize, Serialize, de::DeserializeOwned};
pub use sharing::{ImportedGroup, MigrationResult, ShareCode, ShareConfirmation, SharedGroup};

pub struct EmojiLibrary<'a>(&'a Session);

scoped!(Session, EmojiLibrary, emoji_library, self);

macro_rules! identifier {
    ($name:ident) => {
        #[derive(Clone, Debug, PartialEq, Eq, Hash, Serialize, Deserialize)]
        #[serde(try_from = "String")]
        pub struct $name(String);
        impl $name {
            pub fn as_str(&self) -> &str {
                &self.0
            }
        }
        impl TryFrom<String> for $name {
            type Error = Error;
            fn try_from(id: String) -> Result<Self, Error> {
                if id.trim().is_empty()
                    || matches!(id.as_str(), "." | "..")
                    || has_control(&id)
                {
                    return Err(Error::InvalidInput("invalid emoji library identifier"));
                }
                Ok(Self(id))
            }
        }
    };
}
identifier!(GroupId);
identifier!(ItemId);
identifier!(EmojiId);

#[derive(Clone, Copy, Debug)]
pub struct LibraryPage {
    p: u64,
    size: u8,
}
impl LibraryPage {
    pub fn new(p: u64, size: u8) -> Result<Self, Error> {
        if p == 0 || !(1..=50).contains(&size) {
            return Err(Error::InvalidInput(
                "expected a positive emoji page and size 1..=50",
            ));
        }
        Ok(Self { p, size })
    }
    fn query(self) -> [(&'static str, String); 2] {
        [page_param(self.p), size_param(self.size)]
    }
}
impl Default for LibraryPage {
    fn default() -> Self {
        Self { p: 1, size: 20 }
    }
}

pub type LibraryListing<T> = Listing<T>;

impl EmojiLibrary<'_> {
    async fn read<T: DeserializeOwned>(
        &self,
        path: &[&str],
        query: &[(&str, String)],
    ) -> Result<T, Error> {
        self.0.api_get(path, query).await
    }
    async fn change<T: DeserializeOwned>(
        &self,
        method: Method,
        path: &[&str],
        key: &IdempotencyKey,
        body: Option<&impl Serialize>,
    ) -> Result<T, Error> {
        self.0.api_command(method, path, &[], Some(key), body).await
    }
}

fn validate_name(name: &str, allow_empty: bool) -> Result<(), Error> {
    let text = name.trim();
    if (!allow_empty && text.is_empty())
        || !utf16_within(text, 0..=64)
        || has_control(text)
    {
        return Err(Error::InvalidInput("invalid emoji name"));
    }
    Ok(())
}
