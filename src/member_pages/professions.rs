use super::MemberPages;
use crate::Error;
use serde::Deserialize;

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ProfessionDefinition {
    pub profession_id: String,
    pub profession_code: String,
    pub display_name: String,
    pub short_name: String,
    pub description: String,
    pub icon_url: Option<String>,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ProfessionLevel {
    pub level_code: String,
    pub level_name: String,
    pub total_experience: Option<i64>,
    pub required_experience: Option<i64>,
    pub rarity: Option<VisibleRank>,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(tag = "state", rename_all = "SCREAMING_SNAKE_CASE")]
pub enum ProfessionState {
    Selected,
    Active(ProfessionLevel),
    Retired(ProfessionLevel),
}
#[derive(Clone, Debug, Deserialize)]
pub struct VisibleProfession {
    #[serde(flatten)]
    pub definition: ProfessionDefinition,
    #[serde(flatten)]
    pub state: ProfessionState,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct VisibleRank {
    pub rank: u64,
    pub total_users: u64,
    pub surpassed_percent: f64,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RankedProfession {
    pub profession_id: String,
    #[serde(flatten)]
    pub ranking: VisibleRank,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ContributionStats {
    pub profession_id: String,
    pub event_count: u64,
    pub last_occurred_at: i64,
    pub experience_sum: Option<i64>,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MajorContribution {
    pub action_code: String,
    #[serde(flatten)]
    pub stats: ContributionStats,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ProfessionActivity {
    pub profession_id: String,
    pub action_code: String,
    pub source_description: String,
    pub occurred_at: i64,
    pub experience_delta: Option<i64>,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct LevelChange {
    pub profession_id: String,
    pub before_level_code: String,
    pub after_level_code: String,
    pub occurred_at: i64,
}
#[derive(Clone, Copy, Debug, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum RewardKind {
    Point,
    Medal,
}
#[derive(Clone, Copy, Debug, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum RewardStatus {
    Pending,
    Granted,
    Revoked,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ProfessionReward {
    pub profession_id: String,
    pub level_code: String,
    pub reward_code: String,
    pub reward_type: RewardKind,
    pub status: RewardStatus,
    pub granted_at: Option<i64>,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ProfessionProfile {
    pub primary_profession: Option<VisibleProfession>,
    pub professions: Option<Vec<VisibleProfession>>,
    pub major_contributions: Option<Vec<MajorContribution>>,
    pub contribution_stats: Option<Vec<ContributionStats>>,
    pub activity_feed: Option<Vec<ProfessionActivity>>,
    pub level_history: Option<Vec<LevelChange>>,
    pub rewards: Option<Vec<ProfessionReward>>,
    pub ranking: Option<Vec<RankedProfession>>,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ProfessionSummary {
    pub primary_profession: Option<VisibleProfession>,
}

impl MemberPages<'_> {
    pub async fn professions(&self, name: &str) -> Result<ProfessionProfile, Error> {
        self.0.get(&["users", name, "professions"], &[]).await
    }
    pub async fn profession_summary(&self, name: &str) -> Result<ProfessionSummary, Error> {
        self.0
            .get(&["users", name, "professions", "summary"], &[])
            .await
    }
}
