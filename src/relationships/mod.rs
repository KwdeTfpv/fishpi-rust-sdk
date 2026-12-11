mod articles;
mod follows;

use crate::{
    Error, IdempotencyKey, Session,
    community::{Listing, page_param, size_param},
};
pub use articles::{ArticleRelationReceipt, SavedArticle};
use reqwest::Method;
use serde::{Deserialize, de::DeserializeOwned};
use crate::validation::is_ascii_digits;

pub struct Relationships<'a>(&'a Session);

scoped!(Session, Relationships, relationships, self);

#[derive(Debug, Clone, Copy)]
pub struct RelationshipPage {
    page: u64,
    size: u8,
}

impl RelationshipPage {
    pub fn new(page: u64, size: u8) -> Result<Self, Error> {
        if page == 0 || !(1..=50).contains(&size) {
            return Err(Error::InvalidInput(
                "expected a positive page number and size 1..=50",
            ));
        }
        Ok(Self { page, size })
    }
    fn query(self) -> [(&'static str, String); 2] {
        [page_param(self.page), size_param(self.size)]
    }
}

impl Default for RelationshipPage {
    fn default() -> Self {
        Self { page: 1, size: 20 }
    }
}

pub use crate::reading::FollowState as RelationState;

#[derive(Debug, Clone, Deserialize)]
pub struct RelationReceipt {
    pub following: bool,
    pub changed: bool,
}

impl Relationships<'_> {
    async fn list<T: DeserializeOwned>(
        &self,
        path: &[&str],
        page: RelationshipPage,
    ) -> Result<Listing<T>, Error> {
        let query = page.query();
        self.0.api_get(path, &query).await
    }

    async fn state(&self, path: &[&str]) -> Result<RelationState, Error> {
        self.0.api_get(path, &[]).await
    }

    async fn change<T: DeserializeOwned>(
        &self,
        method: Method,
        path: &[&str],
        key: &IdempotencyKey,
    ) -> Result<T, Error> {
        self.0
            .api_write_bodyless(method, path, key)
            .await
    }
}

fn target_id(id: &str) -> Result<&str, Error> {
    if id.is_empty()
        || id.len() > 19
        || id.starts_with('0')
        || !is_ascii_digits(id)
    {
        return Err(Error::InvalidInput(
            "expected a positive decimal target ID of 1 to 19 digits",
        ));
    }
    Ok(id)
}
