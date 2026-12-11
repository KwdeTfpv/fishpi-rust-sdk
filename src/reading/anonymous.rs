use crate::{
    Error, Session,
    community::{Listing, PageRequest},
};
use serde::Deserialize;

pub struct AnonymousPosts<'a>(&'a Session);
scoped!(Session, AnonymousPosts, anonymous_posts, self);
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AnonymousArticle {
    pub id: String,
    pub title: String,
    #[serde(rename = "type")]
    pub article_type: i64,
    pub created_at: i64,
    pub updated_at: i64,
}
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AnonymousComment {
    pub id: String,
    pub article_id: String,
    pub article_title: String,
    pub created_at: i64,
    pub visibility: CommentVisibility,
}
#[derive(Debug, Copy, Clone, Deserialize)]
#[serde(try_from = "u8")]
pub enum CommentVisibility {
    Normal,
    Private,
}
impl TryFrom<u8> for CommentVisibility {
    type Error = &'static str;
    fn try_from(v: u8) -> Result<Self, Self::Error> {
        match v {
            0 => Ok(Self::Normal),
            1 => Ok(Self::Private),
            _ => Err("unexpected anonymous comment visibility"),
        }
    }
}
impl AnonymousPosts<'_> {
    pub async fn articles(&self, page: PageRequest) -> Result<Listing<AnonymousArticle>, Error> {
        self.0
            .api_get(&["me", "anonymous-articles"], &page.query())
            .await
    }
    pub async fn comments(&self, page: PageRequest) -> Result<Listing<AnonymousComment>, Error> {
        self.0
            .api_get(&["me", "anonymous-comments"], &page.query())
            .await
    }
}
