use super::{
    JsonText, ProfessionManagement, Published, Retired, RevisionHistory, RevisionReceipt,
    path_profession_id,
};
use crate::Error;
use serde::{Deserialize, Serialize};

pub struct Schemes<'a>(ProfessionManagement<'a>);
scoped!(ProfessionManagement<'a>, Schemes, schemes, deref);

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SchemeRevision {
    #[serde(flatten)]
    pub history: RevisionHistory,
    pub profession_revision_id: String,
    pub migration_policy: Option<String>,
    pub reward_migration_policy: Option<String>,
    pub migration_config_json: Option<String>,
    pub levels: Vec<SchemeLevel>,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Deserialize)]
#[serde(untagged)]
pub enum HistoricalTopLevel {
    Boolean(bool),
    Integer(i64),
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SchemeLevel {
    #[serde(rename = "oId")]
    pub id: String,
    pub scheme_id: String,
    pub level_code: String,
    pub sort_order: i64,
    pub required_total_experience: i64,
    pub display_name: String,
    pub short_name: Option<String>,
    pub description: Option<String>,
    pub achievement_description: Option<String>,
    pub is_top_level: HistoricalTopLevel,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SchemeImpact {
    pub total_count: u64,
    pub added_level_count: u64,
    pub removed_level_count: u64,
    pub added_reward_count: u64,
    pub removed_reward_count: u64,
    pub ranking_rebuild_required: bool,
    pub candidate_scheme_id: String,
}

#[derive(Clone, Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct SchemeDraft<'a> {
    pub profession_id: &'a str,
    pub profession_revision_id: &'a str,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub migration_policy: Option<&'a str>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub reward_migration_policy: Option<&'a str>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub migration_config_json: Option<JsonText<'a>>,
    pub levels: &'a [LevelDraft<'a>],
}

#[derive(Clone, Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct LevelDraft<'a> {
    pub level_code: &'a str,
    pub display_name: &'a str,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub short_name: Option<&'a str>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub description: Option<&'a str>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub achievement_description: Option<&'a str>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub sort_order: Option<i64>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub required_total_experience: Option<i64>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub is_top_level: Option<bool>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub presentations: Option<&'a [PresentationDraft<'a>]>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub rewards: Option<&'a [RewardDraft<'a>]>,
}

#[derive(Clone, Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct PresentationDraft<'a> {
    pub position_code: &'a str,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub light_config_json: Option<JsonText<'a>>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub dark_config_json: Option<JsonText<'a>>,
}

#[derive(Clone, Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct RewardDraft<'a> {
    pub reward_code: &'a str,
    pub reward_type: &'a str,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub grant_policy: Option<&'a str>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub downgrade_policy: Option<&'a str>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub reward_config_json: Option<JsonText<'a>>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub sort_order: Option<i64>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct SchemeTarget<'a> {
    scheme_id: &'a str,
}

impl Schemes<'_> {
    pub async fn impact(
        &self,
        profession_id: &str,
        scheme_id: &str,
    ) -> Result<SchemeImpact, Error> {
        self.0
            .read(&[
                "admin",
                "professions",
                path_profession_id(profession_id)?,
                "schemes",
                scheme_id,
                "impact",
            ])
            .await
    }
    pub async fn create_draft(&self, draft: &SchemeDraft<'_>) -> Result<RevisionReceipt, Error> {
        if draft.levels.is_empty() {
            return Err(Error::InvalidInput(
                "expected at least one profession scheme level",
            ));
        }
        self.0
            .post(&["admin", "professions", "scheme", "draft"], draft)
            .await
    }
    pub async fn publish(&self, scheme_id: &str) -> Result<(), Error> {
        self.0
            .post::<Published>(
                &["admin", "professions", "scheme", "publish"],
                &SchemeTarget { scheme_id },
            )
            .await?
            .confirm()
    }
    pub async fn retire(&self, scheme_id: &str) -> Result<(), Error> {
        self.0
            .post::<Retired>(
                &["admin", "professions", "scheme", "retire"],
                &SchemeTarget { scheme_id },
            )
            .await?
            .confirm()
    }
    pub async fn copy_to_draft(&self, scheme_id: &str) -> Result<RevisionReceipt, Error> {
        self.0
            .post(
                &["admin", "professions", "scheme", "copy"],
                &SchemeTarget { scheme_id },
            )
            .await
    }
    pub async fn rollback(
        &self,
        profession_id: &str,
        scheme_id: &str,
    ) -> Result<RevisionReceipt, Error> {
        #[derive(Serialize)]
        #[serde(rename_all = "camelCase")]
        struct Rollback<'a> {
            profession_id: &'a str,
            scheme_id: &'a str,
        }
        self.0
            .post(
                &["admin", "professions", "scheme", "rollback"],
                &Rollback {
                    profession_id,
                    scheme_id,
                },
            )
            .await
    }
}
