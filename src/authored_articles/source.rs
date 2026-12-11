use super::{AuthoredArticles, ListVisibility};
use crate::{Error, reading::Statement};
use serde::Deserialize;

#[derive(Debug, Clone, Copy, Eq, PartialEq, Deserialize)]
#[serde(try_from = "u8")]
pub enum ArticleStatus {
    Normal,
    Unavailable,
    Locked,
}
impl TryFrom<u8> for ArticleStatus {
    type Error = &'static str;
    fn try_from(value: u8) -> Result<Self, Self::Error> {
        match value {
            0 => Ok(Self::Normal),
            1 => Ok(Self::Unavailable),
            2 => Ok(Self::Locked),
            _ => Err("unknown article status"),
        }
    }
}

#[derive(Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ArticleSource {
    pub id: String,
    pub title: String,
    pub tags: String,
    pub content: String,
    #[serde(rename = "type")]
    pub article_type: i64,
    pub reward_content: String,
    pub reward_point: u64,
    pub qna_offer_point: u64,
    pub commentable: bool,
    pub show_in_list: ListVisibility,
    pub statement: Statement,
    pub column_id: String,
    pub column_title: String,
    #[serde(rename = "columnCoverURL")]
    pub column_cover_url: String,
    pub chapter_no: String,
    pub anonymous: bool,
    pub status: ArticleStatus,
    pub editor_type: i64,
    pub created_at: i64,
    pub updated_at: i64,
    pub permalink: String,
}
impl AuthoredArticles<'_> {
    pub async fn source(&self, id: &str) -> Result<ArticleSource, Error> {
        let source: ArticleSource = self
            .0
            .api_get(&["me", "articles", id, "source"], &[])
            .await?;
        if source.id != id {
            return Err(Error::Protocol(
                "article source ID does not match requested article",
            ));
        }
        Ok(source)
    }
}
