use serde::Deserialize;

#[derive(Clone, Copy, Debug, PartialEq, Eq, Deserialize)]
#[serde(rename_all = "UPPERCASE")]
pub enum ExportScope {
    All,
    Single,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ConfigurationSnapshot {
    pub format: String,
    pub format_version: i64,
    pub exported_at: i64,
    pub scope: ExportScope,
    pub professions: Vec<ExportedProfession>,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ExportedProfession {
    pub profession_code: String,
    pub status: String,
    pub sort_order: i64,
    pub current_revision_no: Option<i64>,
    pub current_scheme_revision_no: Option<i64>,
    pub revisions: Vec<ExportedDefinition>,
    pub schemes: Vec<ExportedScheme>,
    pub automations: Vec<ExportedAutomation>,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SnapshotRevision {
    pub revision_no: i64,
    pub schema_version: i64,
    pub status: String,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ExportedDefinition {
    #[serde(flatten)]
    pub version: SnapshotRevision,
    pub display_name: String,
    pub short_name: Option<String>,
    pub description: Option<String>,
    pub default_presentation_json: Option<String>,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ExportedScheme {
    #[serde(flatten)]
    pub version: SnapshotRevision,
    pub profession_revision_no: i64,
    pub migration_policy: Option<String>,
    pub reward_migration_policy: Option<String>,
    pub migration_config_json: Option<String>,
    pub levels: Vec<ExportedLevel>,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ExportedLevel {
    pub level_code: String,
    pub sort_order: i64,
    pub required_total_experience: i64,
    pub display_name: String,
    pub short_name: Option<String>,
    pub description: Option<String>,
    pub achievement_description: Option<String>,
    pub is_top_level: bool,
    pub presentations: Vec<ExportedPresentation>,
    pub rewards: Vec<ExportedReward>,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ExportedPresentation {
    pub position_code: String,
    pub light_config_json: Option<String>,
    pub dark_config_json: Option<String>,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ExportedReward {
    pub reward_code: String,
    pub reward_type: String,
    pub reward_config_json: Option<String>,
    pub grant_policy: Option<String>,
    pub downgrade_policy: Option<String>,
    pub sort_order: i64,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ExportedAutomation {
    pub automation_code: String,
    pub status: String,
    pub sort_order: i64,
    pub current_revision_no: Option<i64>,
    pub revisions: Vec<ExportedRule>,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ExportedRule {
    #[serde(flatten)]
    pub version: SnapshotRevision,
    pub configuration_json: String,
}
