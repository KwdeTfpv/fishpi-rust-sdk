use super::Content;
use crate::{
    Error, IdempotencyKey, Session,
    community::{page_param, size_param},
};
use crate::session::checked;
use reqwest::Method;
use serde::{Deserialize, Serialize};
use std::num::NonZeroU32;

pub struct Images<'a>(&'a Session);
scoped!(Content<'a>, Images, images, self.0);

#[derive(Debug, Clone, Copy, PartialEq, Eq, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum QueueStatus {
    Pending,
    InProgress,
    Unknown,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct QueuedImage {
    pub o_id: String,
    #[serde(rename = "type")]
    pub upload_type: String,
    pub user_name: String,
    pub time: i64,
    pub path: String,
    pub public: bool,
    pub reviewed: u8,
    pub review_status: QueueStatus,
}
#[derive(Debug, Clone, Copy, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct QueuePagination {
    pub page: u64,
    pub page_size: u64,
    pub total: u64,
    pub total_pages: u64,
}
#[derive(Debug, Clone, Deserialize)]
pub struct ImageQueue {
    pub items: Vec<QueuedImage>,
    pub pagination: QueuePagination,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Deserialize, Serialize)]
#[serde(rename_all = "lowercase")]
pub enum Decision {
    Normal,
    Illegal,
}

#[derive(Clone)]
pub struct ImageReview {
    image_id: String,
    decision: Decision,
    key: IdempotencyKey,
}
impl ImageReview {
    pub fn new(image_id: &str, decision: Decision, key: IdempotencyKey) -> Self {
        Self {
            image_id: image_id.to_owned(),
            decision,
            key,
        }
    }
    pub fn image_id(&self) -> &str {
        &self.image_id
    }
    pub fn decision(&self) -> Decision {
        self.decision
    }
    pub fn key(&self) -> &IdempotencyKey {
        &self.key
    }
}

#[derive(Debug, Clone, Copy, Default, PartialEq, Eq, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
enum WireStatus {
    Succeeded,
    Unknown,
    #[default]
    #[serde(skip)]
    Absent,
}
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
struct Receipt {
    o_id: String,
    decision: Decision,
    reviewed: u8,
    #[serde(default)]
    status: WireStatus,
}
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum ReviewOutcome {
    Succeeded,
    LegacySucceeded,
    Unknown,
}
#[derive(Debug, Clone)]
pub struct ReviewResult {
    pub image_id: String,
    pub decision: Decision,
    pub outcome: ReviewOutcome,
}
#[derive(Serialize)]
struct ReviewBody {
    decision: Decision,
}
impl Images<'_> {
    pub async fn queue(&self, page: NonZeroU32, size: u8) -> Result<ImageQueue, Error> {
        if !(1..=100).contains(&size) {
            return Err(Error::InvalidInput(
                "image queue page size must be in 1..=100",
            ));
        }
        let q = [page_param(page.get()), size_param(size)];
        let queue: ImageQueue = self.0.api_get(&["admin", "images"], &q).await?;
        if queue.items.iter().any(|v| v.reviewed != 0) {
            return Err(Error::Protocol("reviewed image in pending queue"));
        }
        Ok(queue)
    }
    pub async fn review(&self, review: &ImageReview) -> Result<ReviewResult, Error> {
        let receipt: Receipt = self
            .0
            .api_write(
                Method::POST,
                &["admin", "images", &review.image_id, "review"],
                &review.key,
                &ReviewBody {
                    decision: review.decision,
                },
            )
            .await?;
        let receipt = checked(
            receipt,
            |r| r.o_id == review.image_id && r.decision == review.decision,
            "unexpected image review receipt",
        )?;
        let outcome = match (receipt.status, receipt.reviewed) {
            (WireStatus::Succeeded, 1) => ReviewOutcome::Succeeded,
            (WireStatus::Absent, 1) => ReviewOutcome::LegacySucceeded,
            (WireStatus::Unknown, 0) => ReviewOutcome::Unknown,
            _ => return Err(Error::Protocol("inconsistent image review result")),
        };
        Ok(ReviewResult {
            image_id: receipt.o_id,
            decision: receipt.decision,
            outcome,
        })
    }
}
