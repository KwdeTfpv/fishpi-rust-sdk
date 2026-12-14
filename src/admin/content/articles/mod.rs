mod changes;
pub use changes::{
    ArticleCreation, ArticleEdit, ArticleFields, ChapterNumber, CreatedArticle, EditedArticle,
    PinReceipt, RemovedArticle, TaskAcceptance,
};

use super::Content;
use crate::{
    Error, Session,
    admin::audit::{Operation, page_query},
    community::Listing,
};
use crate::session::checked;
use serde::{Deserialize, Serialize};
use std::num::NonZeroU32;

pub struct Articles<'a>(&'a Session);
scoped!(Content<'a>, Articles, articles, self.0);

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize)]
#[repr(u8)]
#[serde(into = "u8")]
pub enum ArticleKind {
    Ordinary = 0,
    Discussion = 1,
    Broadcast = 2,
    Thought = 3,
    Question = 5,
    LongForm = 6,
}
impl From<ArticleKind> for u8 {
    fn from(k: ArticleKind) -> Self {
        k as u8
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize)]
#[repr(u8)]
#[serde(into = "u8")]
pub enum ArticleStatus {
    Normal = 0,
    Banned = 1,
    Locked = 2,
}
impl From<ArticleStatus> for u8 {
    fn from(s: ArticleStatus) -> Self {
        s as u8
    }
}

#[derive(Debug, Clone, Copy, Default)]
pub struct ArticleFilter<'a> {
    pub keyword: Option<&'a str>,
    pub status: Option<ArticleStatus>,
    pub kind: Option<ArticleKind>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ArticleSummary {
    pub o_id: String,
    pub article_title: String,
    pub article_tags: String,
    pub article_author_id: String,
    pub article_author_name: String,
    pub article_author_nickname: Option<String>,
    #[serde(rename = "articleAuthorAvatarURL")]
    pub article_author_avatar_url: Option<String>,
    pub article_status_label: String,
    pub article_type_label: String,
    pub article_permalink: String,
    pub article_status: i32,
    pub article_type: i32,
    pub article_perfect: i32,
    pub article_stick: i64,
    pub article_comment_count: u64,
    pub article_view_count: u64,
    pub article_good_cnt: u64,
    pub article_bad_cnt: u64,
    pub article_collect_cnt: u64,
    pub article_watch_cnt: u64,
    pub article_show_in_list: i32,
    pub article_create_time: i64,
    pub article_update_time: i64,
    pub article_latest_cmt_time: Option<i64>,
    pub long_article_chapter: Option<Chapter>,
}
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Chapter {
    pub column_id: String,
    pub column_title: String,
    #[serde(rename = "columnCoverURL")]
    pub column_cover_url: Option<String>,
    pub chapter_no: i32,
}
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AuthorColumn {
    pub o_id: String,
    pub column_title: String,
    #[serde(rename = "columnCoverURL")]
    pub column_cover_url: Option<String>,
    pub column_article_count: u64,
    pub column_order: i32,
}
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ArticleDetail {
    #[serde(flatten)]
    pub summary: ArticleSummary,
    pub article_content: String,
    pub article_reward_content: Option<String>,
    pub article_commentable: bool,
    pub article_statement: i32,
    pub article_reward_point: u64,
    #[serde(rename = "articleQnAOfferPoint")]
    pub article_qna_offer_point: u64,
    pub author_columns: Vec<AuthorColumn>,
    pub recent_operations: Vec<Operation>,
}
impl Articles<'_> {
    pub async fn search(
        &self,
        page: NonZeroU32,
        size: u8,
        filter: ArticleFilter<'_>,
    ) -> Result<Listing<ArticleSummary>, Error> {
        let mut q = page_query(page, size)?;
        if let Some(keyword) = filter.keyword {
            q.push(("keyword", keyword.into()));
        }
        q.push((
            "status",
            filter
                .status
                .map(|v| u8::from(v).to_string())
                .unwrap_or_else(|| "all".into()),
        ));
        q.push((
            "type",
            filter
                .kind
                .map(|v| u8::from(v).to_string())
                .unwrap_or_else(|| "all".into()),
        ));
        self.0.api_get(&["admin", "articles"], &q).await
    }
    pub async fn detail(&self, id: &str) -> Result<ArticleDetail, Error> {
        let detail: ArticleDetail = self.0.api_get(&["admin", "articles", id], &[]).await?;
        checked(detail, |d| d.summary.o_id == id, "unexpected admin article ID")
    }
}
