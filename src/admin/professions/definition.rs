use super::{
    JsonText, ProfessionManagement, ProfessionTarget, Published, Retired, RevisionHistory,
    RevisionReceipt, RevisionTarget,
};
use crate::Error;
use serde::{Deserialize, Serialize};
use std::collections::BTreeMap;

pub struct Definitions<'a>(ProfessionManagement<'a>);
scoped!(ProfessionManagement<'a>, Definitions, definitions, deref);

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DefinitionRevision {
    #[serde(flatten)]
    pub history: RevisionHistory,
    pub display_name: String,
    pub short_name: Option<String>,
    pub description: Option<String>,
    pub default_presentation_json: Option<String>,
}

#[derive(Clone, Debug, Deserialize)]
pub struct DefinitionMetadata {
    pub positions: Vec<String>,
    pub presets: BTreeMap<String, Vec<String>>,
}

#[derive(Clone, Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct DefinitionDraft<'a> {
    pub profession_code: &'a str,
    pub display_name: &'a str,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub short_name: Option<&'a str>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub description: Option<&'a str>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub default_presentation_json: Option<JsonText<'a>>,
}

impl Definitions<'_> {
    pub async fn metadata(&self) -> Result<DefinitionMetadata, Error> {
        self.0
            .read(&["admin", "professions", "definition", "metadata"])
            .await
    }
    pub async fn create_draft(
        &self,
        draft: &DefinitionDraft<'_>,
    ) -> Result<RevisionReceipt, Error> {
        self.0
            .post(&["admin", "professions", "definition", "draft"], draft)
            .await
    }
    pub async fn publish(&self, revision_id: &str) -> Result<(), Error> {
        self.0
            .post::<Published>(
                &["admin", "professions", "definition", "publish"],
                &RevisionTarget { revision_id },
            )
            .await?
            .confirm()
    }
    pub async fn retire(&self, profession_id: &str) -> Result<(), Error> {
        self.0
            .post::<Retired>(
                &["admin", "professions", "definition", "retire"],
                &ProfessionTarget { profession_id },
            )
            .await?
            .confirm()
    }
    pub async fn copy_to_draft(&self, revision_id: &str) -> Result<RevisionReceipt, Error> {
        self.0
            .post(
                &["admin", "professions", "definition", "copy"],
                &RevisionTarget { revision_id },
            )
            .await
    }
    pub async fn rollback(
        &self,
        profession_id: &str,
        revision_id: &str,
    ) -> Result<RevisionReceipt, Error> {
        #[derive(Serialize)]
        #[serde(rename_all = "camelCase")]
        struct Rollback<'a> {
            profession_id: &'a str,
            revision_id: &'a str,
        }
        self.0
            .post(
                &["admin", "professions", "definition", "rollback"],
                &Rollback {
                    profession_id,
                    revision_id,
                },
            )
            .await
    }
}
