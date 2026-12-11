use super::Content;
use crate::{Error, IdempotencyKey, Session, admin::AdminPagination};
use crate::session::checked;
use reqwest::Method;
use serde::{Deserialize, Serialize};

pub struct Milestones<'a>(&'a Session);
scoped!(Content<'a>, Milestones, milestones, self.0);

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Milestone {
    pub o_id: String,
    pub milestone_title: String,
    pub milestone_content: String,
    pub milestone_link: Option<String>,
    pub milestone_author_id: String,
    pub author_name: String,
    pub milestone_media_type: Option<String>,
    pub milestone_media_url: Option<String>,
    pub milestone_media_caption: Option<String>,
    pub milestone_date: i64,
    pub milestone_end_date: Option<i64>,
    pub milestone_status: i32,
    pub milestone_create_time: i64,
    pub milestone_update_time: i64,
}
#[derive(Debug, Clone, Deserialize)]
pub struct MilestonePage {
    pub items: Vec<Milestone>,
    pub pagination: AdminPagination,
}
#[derive(Debug, Clone, Default, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct MilestoneEdit {
    #[serde(skip_serializing_if = "Option::is_none")]
    pub milestone_title: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub milestone_date: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub milestone_end_date: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub milestone_content: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub milestone_link: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub milestone_status: Option<i32>,
}
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RemovedMilestone {
    pub o_id: String,
    pub removed: bool,
}
impl Milestones<'_> {
    pub async fn list(&self) -> Result<MilestonePage, Error> {
        self.0.api_get(&["admin", "milestones"], &[]).await
    }
    pub async fn edit(
        &self,
        id: &str,
        key: &IdempotencyKey,
        edit: &MilestoneEdit,
    ) -> Result<Milestone, Error> {
        let v: Milestone = self
            .0
            .api_write(Method::PUT, &["admin", "milestones", id], key, edit)
            .await?;
        checked(v, |v| v.o_id == id, "unexpected milestone edit receipt")
    }
    pub async fn remove(&self, id: &str, key: &IdempotencyKey) -> Result<RemovedMilestone, Error> {
        let v: RemovedMilestone = self
            .0
            .api_write_bodyless(Method::DELETE, &["admin", "milestones", id], key)
            .await?;
        checked(v, |v| v.o_id == id && v.removed, "unexpected milestone removal receipt")
    }
}
