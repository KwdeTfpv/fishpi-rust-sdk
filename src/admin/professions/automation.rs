use super::{
    JsonText, ProfessionManagement, Published, Retired, RevisionHistory, RevisionReceipt,
    RevisionTarget,
};
use crate::Error;
use serde::{Deserialize, Serialize};

pub struct Automations<'a>(ProfessionManagement<'a>);
scoped!(ProfessionManagement<'a>, Automations, automations, deref);

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AutomationHistory {
    #[serde(rename = "oId")]
    pub id: String,
    pub profession_id: String,
    pub automation_code: String,
    pub current_revision_id: Option<String>,
    pub status: String,
    pub sort_order: i64,
    pub created_at: Option<i64>,
    pub updated_at: Option<i64>,
    pub revisions: Vec<AutomationRevision>,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AutomationRevision {
    #[serde(flatten)]
    pub history: RevisionHistory,
    pub automation_id: String,
    pub trigger_type: String,
    pub trigger_schema_version: i64,
    pub configuration_json: String,
    pub configuration_hash: String,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AutomationMetadata {
    pub triggers: Vec<TriggerDefinition>,
    pub condition_types: Vec<String>,
    pub calculator_types: Vec<String>,
    pub actions: Vec<ActionDefinition>,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TriggerDefinition {
    pub trigger_type: String,
    pub schema_version: i64,
    pub fields: Vec<TriggerField>,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TriggerField {
    pub field_code: String,
    pub field_type: String,
    pub operators: Vec<String>,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ActionDefinition {
    pub action_type: String,
    pub action_code: String,
    pub config_type: String,
    pub display_name: String,
}

#[derive(Clone, Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct AutomationDraft<'a> {
    pub profession_id: &'a str,
    pub automation_code: &'a str,
    pub configuration_json: JsonText<'a>,
}

#[derive(Clone, Debug, Deserialize)]
pub struct Simulation {
    pub matched: bool,
    pub effects: Vec<SimulatedEffect>,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SimulatedEffect {
    pub action_code: String,
    pub action_type: String,
    pub contribution_recorded: Option<bool>,
    pub notification_content: Option<String>,
    pub notification_when: Option<String>,
    pub experience_delta: Option<i64>,
}

impl Automations<'_> {
    pub async fn metadata(&self) -> Result<AutomationMetadata, Error> {
        self.0
            .read(&["admin", "professions", "automation", "metadata"])
            .await
    }
    pub async fn simulate(
        &self,
        configuration_json: JsonText<'_>,
        payload_json: JsonText<'_>,
    ) -> Result<Simulation, Error> {
        #[derive(Serialize)]
        #[serde(rename_all = "camelCase")]
        struct SimulationInput<'a> {
            configuration_json: JsonText<'a>,
            payload_json: JsonText<'a>,
        }
        self.0
            .post(
                &["admin", "professions", "automation", "test"],
                &SimulationInput {
                    configuration_json,
                    payload_json,
                },
            )
            .await
    }
    pub async fn create_draft(
        &self,
        draft: &AutomationDraft<'_>,
    ) -> Result<RevisionReceipt, Error> {
        self.0
            .post(&["admin", "professions", "automation", "draft"], draft)
            .await
    }
    pub async fn publish(&self, revision_id: &str) -> Result<(), Error> {
        self.0
            .post::<Published>(
                &["admin", "professions", "automation", "publish"],
                &RevisionTarget { revision_id },
            )
            .await?
            .confirm()
    }
    pub async fn retire(&self, automation_id: &str) -> Result<(), Error> {
        #[derive(Serialize)]
        #[serde(rename_all = "camelCase")]
        struct Target<'a> {
            automation_id: &'a str,
        }
        self.0
            .post::<Retired>(
                &["admin", "professions", "automation", "retire"],
                &Target { automation_id },
            )
            .await?
            .confirm()
    }
    pub async fn copy_to_draft(&self, revision_id: &str) -> Result<RevisionReceipt, Error> {
        self.0
            .post(
                &["admin", "professions", "automation", "copy"],
                &RevisionTarget { revision_id },
            )
            .await
    }
    pub async fn rollback(
        &self,
        automation_id: &str,
        revision_id: &str,
    ) -> Result<RevisionReceipt, Error> {
        #[derive(Serialize)]
        #[serde(rename_all = "camelCase")]
        struct Rollback<'a> {
            automation_id: &'a str,
            revision_id: &'a str,
        }
        self.0
            .post(
                &["admin", "professions", "automation", "rollback"],
                &Rollback {
                    automation_id,
                    revision_id,
                },
            )
            .await
    }
}
