use super::{Breezemoons, MyBreezemoons, PageRequest};
use crate::{
    Error,
    community::{Listing, PublicAuthor},
};
use serde::Deserialize;

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Breezemoon {
    pub id: String,
    pub content: String,
    pub content_html: String,
    pub created_at: i64,
    pub updated_at: i64,
    pub author: PublicAuthor,
}

pub type BreezemoonPage = Listing<Breezemoon>;

impl Breezemoons<'_> {
    pub async fn list(&self, page: PageRequest) -> Result<BreezemoonPage, Error> {
        self.0.get(&["breezemoons"], &page.query()).await
    }

    pub async fn by_author(
        &self,
        user_name: &str,
        page: PageRequest,
    ) -> Result<BreezemoonPage, Error> {
        self.0
            .get(&["users", user_name, "breezemoons"], &page.query())
            .await
    }

    pub async fn detail(&self, id: &str) -> Result<Breezemoon, Error> {
        self.0.get(&["breezemoons", id], &[]).await
    }
}

impl MyBreezemoons<'_> {
    pub async fn watching(&self, page: PageRequest) -> Result<BreezemoonPage, Error> {
        self.0
            .api_get(&["me", "watching", "breezemoons"], &page.query())
            .await
    }
}
