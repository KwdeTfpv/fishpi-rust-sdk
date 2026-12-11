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

pub struct Breezemoons<'a>(&'a Session);
scoped!(Content<'a>, Breezemoons, breezemoons, self.0);

#[derive(Clone, Copy, Debug, Default)]
pub struct BreezemoonFilter<'a> {
    pub status: Option<ModerationStatus>,
    pub keyword: Option<&'a str>,
    pub author_id: Option<&'a str>,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct BreezemoonSummary {
    pub o_id: String,
    pub breezemoon_content: String,
    pub breezemoon_author_id: String,
    pub breezemoon_author_name: String,
    pub breezemoon_author_nickname: Option<String>,
    #[serde(rename = "breezemoonAuthorAvatarURL")]
    pub breezemoon_author_avatar_url: Option<String>,
    pub breezemoon_status_label: String,
    pub breezemoon_city: Option<String>,
    #[serde(rename = "breezemoonIP")]
    pub breezemoon_ip: Option<String>,
    pub breezemoon_status: i32,
    pub breezemoon_created: i64,
    pub breezemoon_updated: i64,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct BreezemoonDetail {
    #[serde(flatten)]
    pub summary: BreezemoonSummary,
    #[serde(rename = "breezemoonUA")]
    pub breezemoon_ua: Option<String>,
    pub recent_operations: Vec<Operation>,
}
#[derive(Clone, Debug, Default, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct BreezemoonEdit {
    #[serde(skip_serializing_if = "Option::is_none")]
    pub breezemoon_content: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub breezemoon_status: Option<ModerationStatus>,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EditedBreezemoon {
    pub breezemoon_id: String,
    pub updated_at: i64,
    pub replayed: bool,
    pub detail: BreezemoonDetail,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RemovedBreezemoon {
    pub breezemoon_id: String,
    pub deleted: bool,
    pub removed_at: i64,
    pub replayed: bool,
}
impl Breezemoons<'_> {
    pub async fn search(
        &self,
        page: NonZeroU32,
        size: u8,
        filter: BreezemoonFilter<'_>,
    ) -> Result<Listing<BreezemoonSummary>, Error> {
        let mut q = page_query(page, size)?;
        if let Some(keyword) = filter.keyword {
            q.push(("keyword", keyword.into()));
        }
        if let Some(author) = filter.author_id {
            q.push(("authorId", author.into()));
        }
        q.push((
            "status",
            filter
                .status
                .map(|v| u8::from(v).to_string())
                .unwrap_or_else(|| "all".into()),
        ));
        self.0.api_get(&["admin", "breezemoons"], &q).await
    }
    pub async fn detail(&self, id: &str) -> Result<BreezemoonDetail, Error> {
        let v: BreezemoonDetail = self.0.api_get(&["admin", "breezemoons", id], &[]).await?;
        checked(v, |v| v.summary.o_id == id, "unexpected admin breezemoon ID")
    }
    pub async fn edit(
        &self,
        id: &str,
        key: &IdempotencyKey,
        edit: &BreezemoonEdit,
    ) -> Result<EditedBreezemoon, Error> {
        let v: EditedBreezemoon = self
            .0
            .api_write(Method::PUT, &["admin", "breezemoons", id], key, edit)
            .await?;
        checked(
            v,
            |v| v.breezemoon_id == id && v.detail.summary.o_id == id,
            "unexpected breezemoon edit receipt",
        )
    }
    pub async fn remove(&self, id: &str, key: &IdempotencyKey) -> Result<RemovedBreezemoon, Error> {
        let v: RemovedBreezemoon = self
            .0
            .api_write_bodyless(Method::DELETE, &["admin", "breezemoons", id], key)
            .await?;
        checked(v, |v| v.breezemoon_id == id && v.deleted, "unexpected breezemoon removal receipt")
    }
}
