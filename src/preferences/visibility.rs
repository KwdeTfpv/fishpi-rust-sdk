use super::{Preferences, partial_settings};
use crate::{Error, IdempotencyKey};
use serde::{Deserialize, Serialize};

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PrivacyOverview {
    pub articles: bool,
    pub comments: bool,
    pub breezemoons: bool,
    pub points: bool,
    pub followers: bool,
    pub following_users: bool,
    pub following_tags: bool,
    pub following_articles: bool,
}

partial_settings!(
    PrivacySettings,
    PrivacyChanges {
        articles: bool,
        comments: bool,
        breezemoons: bool,
        points: bool,
        followers: bool,
        following_users: bool,
        following_tags: bool,
        following_articles: bool,
        watching_articles: bool,
        online: bool,
        user_agent: bool,
        join_point_rank: bool,
        join_used_point_rank: bool,
    }
);
#[derive(Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct LocationVisibility {
    pub public_location: bool,
}

impl Preferences<'_> {
    pub async fn privacy(&self) -> Result<PrivacySettings, Error> {
        self.read("privacy").await
    }
    pub async fn update_privacy(
        &self,
        changes: &PrivacyChanges,
        key: &IdempotencyKey,
    ) -> Result<PrivacySettings, Error> {
        changes.require_field()?;
        self.save("privacy", changes, key).await
    }
    pub async fn location_visibility(&self) -> Result<LocationVisibility, Error> {
        self.read("location").await
    }
    pub async fn set_location_visibility(
        &self,
        public_location: bool,
        key: &IdempotencyKey,
    ) -> Result<LocationVisibility, Error> {
        self.save("location", &LocationVisibility { public_location }, key)
            .await
    }
}
