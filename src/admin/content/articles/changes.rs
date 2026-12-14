use super::{ArticleDetail, ArticleKind, ArticleStatus, Articles};
use crate::{Error, IdempotencyKey};
use crate::session::checked;
use reqwest::Method;
use crate::validation::{chars_within, has_control_or_whitespace, is_http_url};
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Serialize)]
#[serde(untagged)]
pub enum ChapterNumber {
    Integer(u32),
    Text(String),
    Null,
}
impl ChapterNumber {
    fn validate(&self) -> Result<(), Error> {
        let number = match self {
            Self::Integer(number) => Some(*number),
            Self::Null => return Ok(()),
            Self::Text(text) if text.is_empty() => return Ok(()),
            Self::Text(text) if text.bytes().all(|c| c.is_ascii_digit()) => text.parse().ok(),
            Self::Text(_) => None,
        };
        if number.is_some_and(|n| (1..=100_000).contains(&n)) {
            Ok(())
        } else {
            Err(Error::InvalidInput("chapter number must be in 1..=100000"))
        }
    }
}

#[derive(Debug, Clone, Default, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ArticleFields {
    #[serde(skip_serializing_if = "Option::is_none")]
    pub article_reward_content: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub article_tags: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub article_type: Option<ArticleKind>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub article_reward_point: Option<u64>,
    #[serde(
        rename = "articleQnAOfferPoint",
        skip_serializing_if = "Option::is_none"
    )]
    pub article_qna_offer_point: Option<u64>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub article_show_in_list: Option<u8>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub article_statement: Option<u8>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub article_commentable: Option<bool>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub column_id: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub column_title: Option<String>,
    #[serde(rename = "columnCoverURL", skip_serializing_if = "Option::is_none")]
    pub column_cover_url: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub chapter_no: Option<ChapterNumber>,
}
impl ArticleFields {
    fn validate(&self) -> Result<(), Error> {
        if self.article_show_in_list.is_some_and(|v| v > 1)
            || self.article_statement.is_some_and(|v| v > 1)
        {
            return Err(Error::InvalidInput(
                "article list visibility and statement must be 0 or 1",
            ));
        }
        if let Some(chapter) = &self.chapter_no {
            chapter.validate()?;
        }
        if let Some(url) = self.column_cover_url.as_deref().filter(|s| !s.is_empty()) {
            if url.contains('\\')
                || has_control_or_whitespace(url)
                || !is_http_url(url)
            {
                return Err(Error::InvalidInput("expected an HTTP(S) column cover URL"));
            }
        }
        Ok(())
    }
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ArticleCreation {
    pub user_name: String,
    pub article_title: String,
    pub article_content: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub time: Option<i64>,
    #[serde(flatten)]
    pub fields: ArticleFields,
}
#[derive(Debug, Clone, Default, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ArticleEdit {
    #[serde(skip_serializing_if = "Option::is_none")]
    pub article_title: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub article_content: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub article_status: Option<ArticleStatus>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub article_perfect: Option<u8>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub article_push_order: Option<i64>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub article_view_count: Option<u64>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub article_good_cnt: Option<u64>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub article_bad_cnt: Option<u64>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub article_collect_cnt: Option<u64>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub article_watch_cnt: Option<u64>,
    #[serde(flatten)]
    pub fields: ArticleFields,
}
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CreatedArticle {
    pub o_id: String,
    pub article_id: String,
    pub article_permalink: String,
    pub created_at: i64,
    pub replayed: bool,
    pub detail: ArticleDetail,
}
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EditedArticle {
    pub article_id: String,
    pub updated_at: i64,
    pub replayed: bool,
    pub detail: ArticleDetail,
}
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PinReceipt {
    pub o_id: String,
    pub article_id: String,
    pub article_stick: i64,
    pub updated_at: i64,
    pub replayed: bool,
    pub detail: ArticleDetail,
}
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RemovedArticle {
    pub article_id: String,
    pub deleted: bool,
    pub removed_at: i64,
    pub replayed: bool,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TaskAcceptance {
    pub task_id: String,
    pub accepted: bool,
    pub triggered_at: Option<i64>,
    pub replayed: bool,
    pub status_url: Option<String>,
    pub status: Option<String>,
}

impl Articles<'_> {
    pub async fn create(
        &self,
        key: &IdempotencyKey,
        article: &ArticleCreation,
    ) -> Result<CreatedArticle, Error> {
        if article.user_name.trim().is_empty()
            || article.article_content.trim().is_empty()
            || article.article_title.trim().is_empty()
            || !chars_within(&article.article_title, 0..=255)
        {
            return Err(Error::InvalidInput(
                "article creation needs an author, title (up to 255 characters) and content",
            ));
        }
        article.fields.validate()?;
        let receipt: CreatedArticle = self
            .0
            .api_write(Method::POST, &["admin", "articles"], key, article)
            .await?;
        if receipt.article_id.is_empty()
            || receipt.o_id != receipt.article_id
            || receipt.article_id != receipt.detail.summary.o_id
        {
            return Err(Error::Protocol("unexpected article creation receipt"));
        }
        Ok(receipt)
    }
    pub async fn edit(
        &self,
        id: &str,
        key: &IdempotencyKey,
        edit: &ArticleEdit,
    ) -> Result<EditedArticle, Error> {
        edit.fields.validate()?;
        if edit.article_perfect.is_some_and(|v| v > 1) {
            return Err(Error::InvalidInput("articlePerfect must be 0 or 1"));
        }
        let receipt: EditedArticle = self
            .0
            .api_write(Method::PUT, &["admin", "articles", id], key, edit)
            .await?;
        checked(
            receipt,
            |r| r.article_id == id && r.detail.summary.o_id == id,
            "unexpected article edit receipt",
        )
    }
    pub async fn remove(&self, id: &str, key: &IdempotencyKey) -> Result<RemovedArticle, Error> {
        let receipt: RemovedArticle = self
            .0
            .api_write_bodyless(Method::DELETE, &["admin", "articles", id], key)
            .await?;
        checked(
            receipt,
            |r| r.article_id == id && r.deleted,
            "unexpected article removal receipt",
        )
    }
    pub async fn pin_permanently(
        &self,
        id: &str,
        key: &IdempotencyKey,
    ) -> Result<PinReceipt, Error> {
        let receipt: PinReceipt = self
            .0
            .api_write(
                Method::POST,
                &["admin", "articles", id, "stick"],
                key,
                &super::super::Empty {},
            )
            .await?;
        receipt.check(id)?;
        Ok(receipt)
    }
    pub async fn unpin(&self, id: &str, key: &IdempotencyKey) -> Result<PinReceipt, Error> {
        let receipt: PinReceipt = self
            .0
            .api_write(
                Method::POST,
                &["admin", "articles", id, "cancel-stick"],
                key,
                &super::super::Empty {},
            )
            .await?;
        receipt.check(id)?;
        if receipt.article_stick != 0 {
            return Err(Error::Protocol("article was not unpinned"));
        }
        Ok(receipt)
    }
    pub async fn reindex_all(&self, key: &IdempotencyKey) -> Result<TaskAcceptance, Error> {
        let receipt: TaskAcceptance = self
            .0
            .api_write(
                Method::POST,
                &["admin", "articles", "reindex"],
                key,
                &super::super::Empty {},
            )
            .await?;
        checked(
            receipt,
            |r| r.accepted && !r.task_id.is_empty(),
            "unexpected article reindex acceptance",
        )
    }
    pub async fn reindex_article(
        &self,
        id: &str,
        key: &IdempotencyKey,
    ) -> Result<TaskAcceptance, Error> {
        let receipt: TaskAcceptance = self
            .0
            .api_write(
                Method::POST,
                &["admin", "articles", id, "reindex"],
                key,
                &super::super::Empty {},
            )
            .await?;
        checked(
            receipt,
            |r| r.accepted && !r.task_id.is_empty(),
            "unexpected article reindex acceptance",
        )
    }
}
impl PinReceipt {
    fn check(&self, id: &str) -> Result<(), Error> {
        if self.o_id != id || self.article_id != id || self.detail.summary.o_id != id {
            return Err(Error::Protocol("unexpected article pin receipt"));
        }
        Ok(())
    }
}
