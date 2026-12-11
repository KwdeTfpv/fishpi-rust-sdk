use super::{Administration, audit::page_query_nonzero};
use crate::session::checked;
use crate::{
    Error, IdempotencyKey, Session,
    community::Listing,
    repeater::{Genre, ItemId},
};
use reqwest::Method;
use serde::{Deserialize, Serialize};
use std::num::NonZeroU32;
use crate::validation::utf16_within;

pub struct Banners<'a>(&'a Session);
pub struct ManagedRepeater<'a>(&'a Session);
scoped!(Administration<'a>, Banners, banners, self.0);
scoped!(Administration<'a>, ManagedRepeater, repeater, self.0);
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct BannerConfig {
    pub side_full_ad: String,
    pub header_banner: String,
}
#[derive(Clone, Debug, Default, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct BannerChange<'a> {
    #[serde(skip_serializing_if = "Option::is_none")]
    pub side_full_ad: Option<&'a str>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub header_banner: Option<&'a str>,
}
impl Banners<'_> {
    pub async fn configuration(&self) -> Result<BannerConfig, Error> {
        self.0.api_get(&["admin", "ads"], &[]).await
    }
    pub async fn update(
        &self,
        change: &BannerChange<'_>,
        key: &IdempotencyKey,
    ) -> Result<(), Error> {
        if change.side_full_ad.is_none() && change.header_banner.is_none() {
            return Err(Error::InvalidInput("choose at least one ad placement"));
        }
        #[derive(Deserialize)]
        struct Receipt {
            updated: bool,
        }
        let result: Receipt = self
            .0
            .api_write(Method::PUT, &["admin", "ads"], key, change)
            .await?;
        checked(result, |r| r.updated, "ad placement update was not acknowledged")?;
        Ok(())
    }
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RepeaterItem {
    pub id: ItemId,
    #[serde(rename = "type")]
    pub genre: Genre,
    pub created_time: u64,
    pub content: String,
    pub status: i32,
}
pub type RepeaterPage = Listing<RepeaterItem>;
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AddedItem {
    pub id: ItemId,
    pub repeater_id: ItemId,
    #[serde(rename = "type")]
    pub genre: Genre,
    pub created_time: u64,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RemovedItem {
    pub repeater_id: ItemId,
    pub status: i32,
    pub removed_at: u64,
}
impl ManagedRepeater<'_> {
    pub async fn list(&self, page: NonZeroU32, size: NonZeroU32) -> Result<RepeaterPage, Error> {
        let query = page_query_nonzero(page, size)?;
        self.0
            .api_get(&["admin", "repeater", "items"], &query)
            .await
    }
    pub async fn add(
        &self,
        genre: Genre,
        content: &str,
        key: &IdempotencyKey,
    ) -> Result<AddedItem, Error> {
        #[derive(Serialize)]
        struct Addition<'a> {
            #[serde(rename = "type")]
            genre: Genre,
            content: &'a str,
        }
        if !utf16_within(content.trim(), 2..=500) {
            return Err(Error::InvalidInput(
                "expected 2 to 500 UTF-16 units of repeater text",
            ));
        }
        let result: AddedItem = self
            .0
            .api_write(
                Method::POST,
                &["admin", "repeater", "items"],
                key,
                &Addition { genre, content },
            )
            .await?;
        checked(
            result,
            |r| r.genre == genre && r.id == r.repeater_id,
            "unexpected repeater addition receipt",
        )
    }
    pub async fn remove(&self, id: &ItemId, key: &IdempotencyKey) -> Result<RemovedItem, Error> {
        #[derive(Serialize)]
        struct Remove {}
        let result: RemovedItem = self
            .0
            .api_write(
                Method::POST,
                &["admin", "repeater", id.as_str(), "remove"],
                key,
                &Remove {},
            )
            .await?;
        checked(
            result,
            |r| r.repeater_id == *id && r.status == 1,
            "unexpected repeater removal receipt",
        )
    }
}
