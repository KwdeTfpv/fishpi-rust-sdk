use super::{AccountProfessions, profession_id};
use crate::{Error, IdempotencyKey};
use reqwest::Method;
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Copy, PartialEq, Eq, Deserialize, Serialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum OnboardingState {
    Undecided,
    Skipped,
    Selected,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum PrimaryState {
    None,
    Active,
    Retired,
    Deleted,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SelectionReceipt {
    pub onboarding_state: OnboardingState,
    pub primary_profession_id: String,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Deserialize, Serialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum Visibility {
    Public,
    LoggedIn,
    #[serde(rename = "SELF")]
    SelfOnly,
    Hidden,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ModuleVisibility {
    pub primary_profession: Visibility,
    pub all_professions: Visibility,
    pub experience: Visibility,
    pub rarity: Visibility,
    pub major_contributions: Visibility,
    pub contribution_stats: Visibility,
    pub activity_feed: Visibility,
    pub level_history: Visibility,
    pub rewards: Visibility,
    pub ranking: Visibility,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum PrivacyPreset {
    AllPublic,
    LevelOnly,
    PrimaryOnly,
    SelfOnly,
    FullyHidden,
    Custom,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PrivacySettings {
    pub privacy_preset: PrivacyPreset,
    pub module_visibility: ModuleVisibility,
}

#[derive(Debug, Clone, Copy, Serialize)]
#[serde(
    tag = "preset",
    content = "moduleVisibility",
    rename_all = "SCREAMING_SNAKE_CASE"
)]
pub enum PrivacyChoice {
    AllPublic,
    LevelOnly,
    PrimaryOnly,
    SelfOnly,
    FullyHidden,
    Custom(ModuleVisibility),
}

impl AccountProfessions<'_> {
    pub async fn skip_onboarding(&self, key: &IdempotencyKey) -> Result<SelectionReceipt, Error> {
        #[derive(Serialize)]
        #[serde(rename_all = "camelCase")]
        struct Skip {
            onboarding_state: OnboardingState,
        }
        self.0
            .api_write(
                Method::PUT,
                &["me", "professions", "onboarding"],
                key,
                &Skip {
                    onboarding_state: OnboardingState::Skipped,
                },
            )
            .await
    }
    pub async fn select_primary(
        &self,
        id: &str,
        key: &IdempotencyKey,
    ) -> Result<SelectionReceipt, Error> {
        #[derive(Serialize)]
        #[serde(rename_all = "camelCase")]
        struct Select<'a> {
            profession_id: &'a str,
        }
        self.0
            .api_write(
                Method::PUT,
                &["me", "professions", "primary"],
                key,
                &Select {
                    profession_id: profession_id(id)?,
                },
            )
            .await
    }
    pub async fn replace_privacy(
        &self,
        choice: PrivacyChoice,
        key: &IdempotencyKey,
    ) -> Result<PrivacySettings, Error> {
        self.0
            .api_write(Method::PUT, &["me", "professions", "privacy"], key, &choice)
            .await
    }
}
