use super::{Genre, ItemId, RepeaterActions};
use crate::{Error, IdempotencyKey, Session};
use crate::session::checked;
use reqwest::Method;
use serde::{Deserialize, Serialize};
use crate::validation::utf16_within;

#[derive(Serialize)]
struct Text {
    #[serde(rename = "type")]
    genre: Genre,
    content: String,
}
pub struct Submission<'a> {
    session: &'a Session,
    key: IdempotencyKey,
    body: Text,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SubmissionReceipt {
    pub id: ItemId,
    #[serde(rename = "type")]
    pub genre: Genre,
    pub created_time: u64,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct LikeReceipt {
    pub id: ItemId,
    pub liked: bool,
    pub like_count: u64,
}
pub struct LikeSelection<'a> {
    session: &'a Session,
    id: ItemId,
    liked: bool,
    key: IdempotencyKey,
}
impl<'a> RepeaterActions<'a> {
    pub fn prepare_submission(
        &self,
        key: IdempotencyKey,
        genre: Genre,
        plain_text: &str,
    ) -> Result<Submission<'a>, Error> {
        if !utf16_within(plain_text.trim(), 2..=500) {
            return Err(Error::InvalidInput(
                "expected 2 to 500 UTF-16 units of plain text",
            ));
        }
        Ok(Submission {
            session: self.0,
            key,
            body: Text {
                genre,
                content: plain_text.into(),
            },
        })
    }
    pub fn select_like(&self, id: ItemId, liked: bool, key: IdempotencyKey) -> LikeSelection<'a> {
        LikeSelection {
            session: self.0,
            id,
            liked,
            key,
        }
    }
}
impl Submission<'_> {
    pub async fn submit(&self) -> Result<SubmissionReceipt, Error> {
        let data: SubmissionReceipt = self
            .session
            .api_write(
                Method::POST,
                &["repeater", "items"],
                &self.key,
                &self.body,
            )
            .await?;
        checked(
            data,
            |r| r.genre == self.body.genre,
            "unexpected genre in submission receipt",
        )
    }
}
impl LikeSelection<'_> {
    pub async fn apply(&self) -> Result<LikeReceipt, Error> {
        let data: LikeReceipt = self
            .session
            .api_write_bodyless(
                if self.liked {
                    Method::PUT
                } else {
                    Method::DELETE
                },
                &["repeater", "items", self.id.as_str(), "like"],
                &self.key,
            )
            .await?;
        checked(
            data,
            |r| r.id == self.id && r.liked == self.liked,
            "unexpected repeater like receipt",
        )
    }
}
