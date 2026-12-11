use super::{Administration, site_security::RuntimeSwitches};
use crate::{Error, IdempotencyKey, Session};
use crate::session::checked;
use reqwest::Method;
use serde::{Deserialize, Serialize};
use std::net::IpAddr;

#[derive(Debug, Clone, Deserialize)]
#[serde(try_from = "Receipt")]
pub enum Submission {
    Accepted {
        task_id: String,
        triggered_at: u64,
        replayed: bool,
    },
    LegacyUnverified,
}
#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct Receipt {
    status: Option<String>,
    task_id: Option<String>,
    triggered_at: Option<u64>,
    replayed: Option<bool>,
    accepted: Option<bool>,
}
impl TryFrom<Receipt> for Submission {
    type Error = &'static str;
    fn try_from(r: Receipt) -> Result<Self, Self::Error> {
        match (
            r.task_id,
            r.status.as_deref(),
            r.accepted,
            r.triggered_at,
            r.replayed,
        ) {
            (None, Some("LEGACY_UNVERIFIED"), _, _, _) => Ok(Self::LegacyUnverified),
            (Some(task_id), s, Some(true), Some(triggered_at), Some(replayed))
                if !task_id.is_empty() && s != Some("LEGACY_UNVERIFIED") =>
            {
                Ok(Self::Accepted {
                    task_id,
                    triggered_at,
                    replayed,
                })
            }
            _ => Err("invalid task acceptance"),
        }
    }
}
#[derive(Clone, Copy, Debug, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum TaskKind {
    Ip,
    Switches,
    ReindexOne,
    ReindexAll,
}
#[derive(Clone, Copy, Debug, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum TaskStatus {
    Queued,
    Running,
    Succeeded,
    Failed,
    Partial,
    Unknown,
}
#[derive(Clone, Debug, Deserialize)]
pub struct ItemResult {
    pub ip: IpAddr,
    pub status: String,
}
#[derive(Deserialize)]
#[serde(untagged)]
enum Items {
    List(Vec<ItemResult>),
    One(ItemResult),
}
fn items<'de, D: serde::Deserializer<'de>>(d: D) -> Result<Option<Vec<ItemResult>>, D::Error> {
    Ok(Option::<Items>::deserialize(d)?.map(|s| match s {
        Items::List(v) => v,
        Items::One(i) => vec![i],
    }))
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TaskResult {
    pub processed_count: Option<u64>,
    #[serde(default, deserialize_with = "items")]
    pub items: Option<Vec<ItemResult>>,
    pub switches: Option<RuntimeSwitches>,
    pub skipped: Option<bool>,
    pub error: Option<String>,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Task {
    pub task_id: String,
    pub kind: TaskKind,
    pub status: TaskStatus,
    pub created_at: u64,
    pub updated_at: u64,
    pub result: Option<TaskResult>,
}

pub struct ArticleIndex<'a>(&'a Session);
scoped!(Administration<'a>, ArticleIndex, article_index, self.0);
impl<'a> Administration<'a> {
    pub async fn task(&self, id: &str) -> Result<Task, Error> {
        let task: Task = self.0.api_get(&["admin", "tasks", id], &[]).await?;
        checked(task, |t| t.task_id == id, "task receipt refers to a different task")
    }
}
pub(super) async fn submit(
    session: &Session,
    path: &[&str],
    key: &IdempotencyKey,
    body: Option<&impl Serialize>,
) -> Result<Submission, Error> {
    session
        .api_command(Method::POST, path, &[], Some(key), body)
        .await
}
impl ArticleIndex<'_> {
    pub async fn rebuild_article(
        &self,
        article_id: &str,
        key: &IdempotencyKey,
    ) -> Result<Submission, Error> {
        submit(
            self.0,
            &["admin", "articles", article_id, "reindex"],
            key,
            None::<&()>,
        )
        .await
    }
    pub async fn rebuild_all(&self, key: &IdempotencyKey) -> Result<Submission, Error> {
        submit(self.0, &["admin", "articles", "reindex"], key, None::<&()>).await
    }
}
