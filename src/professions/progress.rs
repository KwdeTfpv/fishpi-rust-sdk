use super::{
    AccountProfessions, OnboardingState, PrimaryState, PrivacySettings, ProfessionDefinition,
    ProfessionList, ProfessionPage, profession_id,
};
use crate::{Error, Pagination};
use serde::Deserialize;

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AccountProfessionState {
    pub onboarding_state: OnboardingState,
    pub primary_profession_id: String,
    pub primary_profession_state: PrimaryState,
    #[serde(flatten)]
    pub privacy: PrivacySettings,
}
#[derive(Debug, Clone, Copy, PartialEq, Eq, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum ProgressState {
    Active,
    Retired,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ProfessionProgress {
    #[serde(flatten)]
    pub definition: ProfessionDefinition,
    pub state: ProgressState,
    pub total_experience: i64,
    pub level_code: String,
    pub level_name: String,
    pub required_experience: i64,
}
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ProgressSummary {
    #[serde(flatten)]
    pub progress: ProfessionProgress,
    pub level_description: String,
}
#[derive(Debug, Clone, Deserialize)]
pub struct AccountProgress {
    pub state: AccountProfessionState,
    pub list: Vec<ProgressSummary>,
    pub pagination: Pagination,
}
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct LevelMilestone {
    pub level_code: String,
    pub sort_order: i64,
    pub required_experience: i64,
    pub display_name: String,
    pub short_name: String,
    pub description: String,
    pub achievement_description: String,
    pub top_level: bool,
}
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ActionContribution {
    pub action_code: String,
    pub experience_sum: i64,
    pub event_count: u64,
    pub last_occurred_at: i64,
}
#[derive(Debug, Clone, Deserialize)]
pub struct ProgressDetail {
    pub profession: ProfessionProgress,
    pub levels: Vec<LevelMilestone>,
    pub contributions: Vec<ActionContribution>,
}
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ExperienceRecord {
    pub action_code: String,
    pub experience_delta: i64,
    pub before_experience: i64,
    pub after_experience: i64,
    pub before_level_code: String,
    pub after_level_code: String,
    pub occurred_at: i64,
}
impl AccountProfessions<'_> {
    pub async fn overview(&self, page: ProfessionPage) -> Result<AccountProgress, Error> {
        self.0.api_get(&["me", "professions"], &page.query()).await
    }
    pub async fn detail(&self, id: &str) -> Result<ProgressDetail, Error> {
        self.0
            .api_get(&["me", "professions", profession_id(id)?], &[])
            .await
    }
    pub async fn recent_records(
        &self,
        id: &str,
        page: ProfessionPage,
    ) -> Result<ProfessionList<ExperienceRecord>, Error> {
        self.0
            .api_get(
                &["me", "professions", profession_id(id)?, "records"],
                &page.query(),
            )
            .await
    }
}
