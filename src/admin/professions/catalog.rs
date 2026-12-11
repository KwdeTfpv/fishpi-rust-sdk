use super::{
    AutomationHistory, DefinitionRevision, ProfessionManagement, SchemeRevision, path_profession_id,
};
use crate::Error;
use serde::{Deserialize, Serialize};
use std::collections::BTreeMap;

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RevisionHistory {
    #[serde(rename = "oId")]
    pub id: String,
    pub profession_id: String,
    pub revision_no: i64,
    pub schema_version: i64,
    pub status: String,
    pub effective_from: Option<i64>,
    pub effective_to: Option<i64>,
    pub created_by: Option<String>,
    pub created_at: Option<i64>,
    pub published_by: Option<String>,
    pub published_at: Option<i64>,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CatalogSummary {
    #[serde(rename = "oId")]
    pub id: String,
    pub profession_code: String,
    pub status: String,
    pub sort_order: i64,
}

#[derive(Clone, Debug, Deserialize)]
pub struct ProfessionHistory {
    #[serde(flatten)]
    pub profession: CatalogSummary,
    pub revisions: Vec<DefinitionRevision>,
    pub schemes: Vec<SchemeRevision>,
    pub automations: Vec<AutomationHistory>,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ProfessionDetail {
    #[serde(flatten)]
    pub history: ProfessionHistory,
    pub operator_names: BTreeMap<String, String>,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SummaryPage {
    pub items: Vec<CatalogSummary>,
    pub total: u64,
    pub page: u64,
    pub page_size: u64,
}

impl ProfessionManagement<'_> {
    pub async fn catalog(&self) -> Result<Vec<ProfessionHistory>, Error> {
        #[derive(Deserialize)]
        struct Catalog {
            items: Vec<ProfessionHistory>,
        }
        let catalog: Catalog = self.read(&["admin", "professions", "catalog"]).await?;
        Ok(catalog.items)
    }
    pub async fn catalog_summary(&self) -> Result<SummaryPage, Error> {
        self.read(&["admin", "professions", "catalog-summary"])
            .await
    }
    pub async fn detail(&self, profession_id: &str) -> Result<ProfessionDetail, Error> {
        self.read(&["admin", "professions", path_profession_id(profession_id)?])
            .await
    }
    pub async fn reorder(&self, ids: &[&str]) -> Result<(), Error> {
        #[derive(Serialize)]
        #[serde(rename_all = "camelCase")]
        struct Order<'a> {
            profession_ids: &'a [&'a str],
        }
        #[derive(Deserialize)]
        struct Receipt {
            reordered: bool,
        }
        if ids.len() > 1000
            || ids
                .iter()
                .any(|id| id.starts_with('0') || path_profession_id(id).is_err())
        {
            return Err(Error::InvalidInput(
                "expected up to 1000 profession IDs of 1 to 19 digits with no leading zero",
            ));
        }
        let receipt: Receipt = self
            .post(
                &["admin", "professions", "catalog", "order"],
                &Order {
                    profession_ids: ids,
                },
            )
            .await?;
        receipt
            .reordered
            .then_some(())
            .ok_or(Error::Protocol("profession reorder was not acknowledged"))
    }
}
