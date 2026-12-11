use super::{Content, Empty};
use crate::admin::audit::page_query;
use crate::community::Listing;
use crate::session::checked;
use crate::{Error, IdempotencyKey, Session};
use reqwest::Method;
use serde::{Deserialize, Serialize};
use std::num::NonZeroU32;

pub struct RepeaterItems<'a>(&'a Session);
scoped!(Content<'a>, RepeaterItems, repeater_items, self.0);

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize)]
#[serde(rename_all = "lowercase")]
pub enum RepeaterKind {
    Joke,
    Kfc,
    Fish,
}

impl RepeaterKind {
    pub fn parse(value: &str) -> Result<Self, Error> {
        match value {
            "joke" => Ok(Self::Joke),
            "kfc" => Ok(Self::Kfc),
            "fish" => Ok(Self::Fish),
            _ => Err(Error::InvalidInput("repeater kind must be joke, kfc or fish")),
        }
    }
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RepeaterEntry {
    pub id: String,
    #[serde(rename = "type")]
    pub kind: String,
    pub created_time: i64,
    pub content: String,
    pub status: i32,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CreatedRepeaterEntry {
    pub id: String,
    #[serde(rename = "type")]
    pub kind: String,
    pub created_time: i64,
    pub repeater_id: String,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RemovedRepeaterEntry {
    pub repeater_id: String,
    pub status: i32,
    pub removed_at: i64,
}

#[derive(Serialize)]
struct NewEntry<'a> {
    #[serde(rename = "type")]
    kind: RepeaterKind,
    content: &'a str,
}

impl RepeaterItems<'_> {
    pub async fn list(
        &self,
        page: NonZeroU32,
        size: u8,
    ) -> Result<Listing<RepeaterEntry>, Error> {
        self.0
            .api_get(&["admin", "repeater", "items"], &page_query(page, size)?)
            .await
    }

    pub async fn add(
        &self,
        kind: &str,
        content: &str,
        key: &IdempotencyKey,
    ) -> Result<CreatedRepeaterEntry, Error> {
        let kind = RepeaterKind::parse(kind)?;
        if content.trim().is_empty() {
            return Err(Error::InvalidInput("repeater content cannot be empty"));
        }
        let receipt: CreatedRepeaterEntry = self
            .0
            .api_write(
                Method::POST,
                &["admin", "repeater", "items"],
                key,
                &NewEntry { kind, content },
            )
            .await?;
        if receipt.id.is_empty()
            || receipt.repeater_id != receipt.id
            || receipt.kind.is_empty()
        {
            return Err(Error::Protocol("unexpected repeater creation receipt"));
        }
        Ok(receipt)
    }

    pub async fn remove(
        &self,
        id: &str,
        key: &IdempotencyKey,
    ) -> Result<RemovedRepeaterEntry, Error> {
        let receipt: RemovedRepeaterEntry = self
            .0
            .api_write(
                Method::POST,
                &["admin", "repeater", id, "remove"],
                key,
                &Empty {},
            )
            .await?;
        checked(
            receipt,
            |r| r.repeater_id == id && r.status == 1,
            "unexpected repeater removal receipt",
        )
    }
}
