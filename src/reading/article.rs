use super::{ArticleInteractions, Reading};
use crate::{Error, community::ArticleSummary, resource::Reader};
use serde::Deserialize;

#[derive(Debug, Clone, Copy, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum ContentFormat {
    Markdown,
    Thought,
}

#[derive(Debug, Clone, Copy, Default, PartialEq, Eq, Deserialize, serde::Serialize)]
#[serde(try_from = "u8", into = "u8")]
#[repr(u8)]
pub enum Statement {
    #[default]
    None,
    Ai,
    Spoiler,
    Fiction,
}

impl From<Statement> for u8 {
    fn from(value: Statement) -> Self {
        value as u8
    }
}

impl TryFrom<u8> for Statement {
    type Error = &'static str;
    fn try_from(value: u8) -> Result<Self, Self::Error> {
        match value {
            0 => Ok(Self::None),
            1 => Ok(Self::Ai),
            2 => Ok(Self::Spoiler),
            3 => Ok(Self::Fiction),
            _ => Err("invalid article statement"),
        }
    }
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct QnaState {
    pub offer_point: u64,
    pub accepted: bool,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ArticleDetail {
    #[serde(flatten)]
    pub summary: ArticleSummary,
    pub content: String,
    pub content_html: String,
    pub content_format: ContentFormat,
    pub commentable: Option<bool>,
    pub statement: Option<Statement>,
    pub reward_point: u64,
    pub rewarded: bool,
    pub reward_content: String,
    pub reward_content_html: String,
    pub interactions: Option<ArticleInteractions>,
    pub qna: Option<QnaState>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ArticleHeat {
    pub article_id: String,
    #[serde(rename = "heat")]
    pub local_connections: u64,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct VoteTally {
    #[serde(default)]
    pub vote: Option<super::Vote>,
    pub up_count: u64,
    pub down_count: u64,
}

impl Reading<'_> {
    pub async fn vote_tally(&self, id: &str) -> Result<VoteTally, Error> {
        self.0.get(&["articles", id, "vote"], &[]).await
    }
}

impl Reading<'_> {
    pub async fn heat(&self, id: &str) -> Result<ArticleHeat, Error> {
        let Reader::Account(session) = self.0 else {
            return Err(Error::InvalidInput("article heat requires an account"));
        };
        let heat: ArticleHeat = session.api_get(&["articles", id, "heat"], &[]).await?;
        if heat.article_id != id {
            return Err(Error::Protocol("unexpected article heat target"));
        }
        Ok(heat)
    }
}

impl Reading<'_> {
    pub async fn article(
        &self,
        id: &str,
        include_interactions: bool,
    ) -> Result<ArticleDetail, Error> {
        let query = if include_interactions {
            if matches!(self.0, Reader::Guest(_)) {
                return Err(Error::InvalidInput(
                    "article interactions require an account",
                ));
            }
            vec![("includeInteractions", "true".to_owned())]
        } else {
            Vec::new()
        };
        let mut article: ArticleDetail = self.0.get(&["articles", id], &query).await?;
        if !include_interactions {
            article.interactions = None;
        }
        Ok(article)
    }
}
