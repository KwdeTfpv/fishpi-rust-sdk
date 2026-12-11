use super::{EmojiLibrary, GroupId};
use crate::{Error, IdempotencyKey};
use reqwest::Method;
use serde::{Deserialize, Serialize};

#[derive(Clone, Deserialize, Serialize)]
#[serde(try_from = "String")]
pub struct ShareCode(String);
impl ShareCode {
    pub fn new(raw: &str) -> Result<Self, Error> {
        let code = raw.trim();
        if code.is_empty() {
            return Err(Error::InvalidInput("empty emoji share code"));
        }
        Ok(Self(code.to_owned()))
    }
    pub fn expose(&self) -> &str {
        &self.0
    }
}
impl TryFrom<String> for ShareCode {
    type Error = Error;
    fn try_from(raw: String) -> Result<Self, Self::Error> {
        Self::new(&raw)
    }
}

#[derive(Clone, Copy, Debug)]
pub enum ShareConfirmation {
    CreatePersistentSnapshot,
}

#[derive(Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SharedGroup {
    pub share_code: ShareCode,
    pub group_name: String,
    pub emoji_count: u64,
    pub created_time: u64,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ImportedGroup {
    pub group_id: GroupId,
    pub group_name: String,
    pub emoji_count: u64,
    pub source_group_name: String,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MigrationResult {
    pub group_id: GroupId,
    pub processed_count: u64,
    pub added_count: u64,
}

impl EmojiLibrary<'_> {
    pub async fn share_group(
        &self,
        group: &GroupId,
        _: ShareConfirmation,
        key: &IdempotencyKey,
    ) -> Result<SharedGroup, Error> {
        self.change(
            Method::POST,
            &["me", "settings", "emoji-groups", group.as_str(), "shares"],
            key,
            None::<&()>,
        )
        .await
    }
    pub async fn import_shared_group(
        &self,
        code: &ShareCode,
        key: &IdempotencyKey,
    ) -> Result<ImportedGroup, Error> {
        #[derive(Serialize)]
        #[serde(rename_all = "camelCase")]
        struct Import<'a> {
            share_code: &'a ShareCode,
        }
        self.change(
            Method::POST,
            &["me", "settings", "emoji-group-imports"],
            key,
            Some(&Import { share_code: code }),
        )
        .await
    }
    pub async fn migrate_cloud_images(
        &self,
        key: &IdempotencyKey,
    ) -> Result<MigrationResult, Error> {
        let result: MigrationResult = self
            .change(
                Method::POST,
                &["me", "settings", "emoji-migrations"],
                key,
                None::<&()>,
            )
            .await?;
        if result.added_count > result.processed_count {
            return Err(Error::Protocol("invalid emoji migration counts"));
        }
        Ok(result)
    }
}
