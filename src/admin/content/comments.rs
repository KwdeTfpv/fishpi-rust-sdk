use super::{Content, ModerationStatus};
use crate::session::checked;
use crate::{
    Error, IdempotencyKey, Session,
    admin::audit::{Operation, page_query},
    community::Listing,
};
use reqwest::Method;
use serde::{Deserialize, Serialize};
use std::num::NonZeroU32;

pub struct Comments<'a>(&'a Session);
scoped!(Content<'a>, Comments, comments, self.0);

#[derive(Clone, Copy, Debug, Default)]
pub struct CommentFilter<'a> {
    pub status: Option<ModerationStatus>,
    pub keyword: Option<&'a str>,
    pub article_id: Option<&'a str>,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CommentSummary {
    pub o_id: String,
    pub comment_content: String,
    pub comment_content_preview: String,
    pub comment_author_id: String,
    pub comment_author_name: String,
    pub comment_author_nickname: Option<String>,
    #[serde(rename = "commentAuthorAvatarURL")]
    pub comment_author_avatar_url: Option<String>,
    pub comment_on_article_id: String,
    pub comment_article_title: String,
    pub comment_article_permalink: String,
    pub comment_original_comment_id: Option<String>,
    pub comment_status_label: String,
    #[serde(rename = "commentSharpURL")]
    pub comment_sharp_url: Option<String>,
    #[serde(rename = "commentIP")]
    pub comment_ip: Option<String>,
    pub comment_status: i32,
    pub comment_visible: i32,
    pub comment_type: i32,
    pub comment_good_cnt: u64,
    pub comment_bad_cnt: u64,
    pub comment_reply_cnt: u64,
    pub comment_thank_cnt: u64,
    pub comment_create_time: i64,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CommentDetail {
    #[serde(flatten)]
    pub summary: CommentSummary,
    #[serde(rename = "commentUA")]
    pub comment_ua: Option<String>,
    pub comment_paragraph_id: Option<String>,
    pub comment_paragraph_index: Option<i32>,
    pub comment_paragraph_snapshot: Option<String>,
    pub comment_paragraph_status: Option<i32>,
    pub recent_operations: Vec<Operation>,
}
#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize)]
#[repr(u8)]
#[serde(into = "u8")]
pub enum CommentVisibility {
    Everyone = 0,
    AuthorOnly = 1,
}
impl From<CommentVisibility> for u8 {
    fn from(v: CommentVisibility) -> Self {
        v as u8
    }
}

#[derive(Clone, Debug, Default, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct CommentEdit {
    #[serde(skip_serializing_if = "Option::is_none")]
    pub comment_content: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub comment_status: Option<ModerationStatus>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub comment_good_cnt: Option<u64>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub comment_bad_cnt: Option<u64>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub comment_visible: Option<CommentVisibility>,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EditedComment {
    pub comment_id: String,
    pub updated_at: i64,
    pub replayed: bool,
    pub detail: CommentDetail,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RemovedComment {
    pub comment_id: String,
    pub deleted: bool,
    pub removed_at: i64,
    pub replayed: bool,
}
impl Comments<'_> {
    pub async fn search(
        &self,
        page: NonZeroU32,
        size: u8,
        filter: CommentFilter<'_>,
    ) -> Result<Listing<CommentSummary>, Error> {
        let mut q = page_query(page, size)?;
        if let Some(keyword) = filter.keyword {
            q.push(("keyword", keyword.into()));
        }
        if let Some(id) = filter.article_id {
            q.push(("articleId", id.into()));
        }
        q.push((
            "status",
            filter
                .status
                .map(|v| u8::from(v).to_string())
                .unwrap_or_else(|| "all".into()),
        ));
        self.0.api_get(&["admin", "comments"], &q).await
    }
    pub async fn detail(&self, id: &str) -> Result<CommentDetail, Error> {
        let v: CommentDetail = self.0.api_get(&["admin", "comments", id], &[]).await?;
        checked(v, |v| v.summary.o_id == id, "unexpected admin comment ID")
    }
    pub async fn edit(
        &self,
        id: &str,
        key: &IdempotencyKey,
        edit: &CommentEdit,
    ) -> Result<EditedComment, Error> {
        let v: EditedComment = self
            .0
            .api_write(Method::PUT, &["admin", "comments", id], key, edit)
            .await?;
        checked(
            v,
            |v| v.comment_id == id && v.detail.summary.o_id == id,
            "unexpected comment edit receipt",
        )
    }
    pub async fn remove(&self, id: &str, key: &IdempotencyKey) -> Result<RemovedComment, Error> {
        let v: RemovedComment = self
            .0
            .api_write_bodyless(Method::DELETE, &["admin", "comments", id], key)
            .await?;
        checked(v, |v| v.comment_id == id && v.deleted, "unexpected comment removal receipt")
    }
}
