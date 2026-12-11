use super::{MedalId, MedalManagement, ReceiptHistory};
use crate::{Error, IdempotencyKey};
use crate::session::checked;
use reqwest::Method;
use serde::{Deserialize, Serialize};

#[derive(Clone, Debug, Deserialize)]
pub struct MedalDefinition {
    #[serde(rename = "oId")]
    pub o_id: String,
    pub medal_id: String,
    pub name: String,
    #[serde(rename = "type")]
    pub kind: String,
    pub description: Option<String>,
    pub attr: Option<String>,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DefinitionPage {
    pub items: Vec<MedalDefinition>,
    pub page: u64,
    pub page_size: u64,
}

#[derive(Clone, Debug, Serialize)]
pub struct DefinitionInput<'a> {
    pub name: &'a str,
    #[serde(rename = "type")]
    pub kind: &'a str,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub description: Option<&'a str>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub attr: Option<&'a str>,
}

impl DefinitionInput<'_> {
    fn validate(&self) -> Result<(), Error> {
        if let Some(attr) = self.attr.filter(|s| !s.is_empty()) {
            serde_json::from_str::<serde::de::IgnoredAny>(attr)
                .map_err(|_| Error::InvalidInput("expected medal attributes as JSON text"))?;
        }
        Ok(())
    }
}

#[derive(Clone, Debug, Deserialize)]
pub struct CreatedDefinition {
    #[serde(rename = "oId")]
    pub o_id: String,
    #[serde(flatten)]
    pub history: ReceiptHistory,
}

#[derive(Clone, Debug, Deserialize)]
pub struct UpdatedDefinition {
    #[serde(rename = "oId")]
    pub o_id: String,
    pub updated: bool,
    #[serde(flatten)]
    pub history: ReceiptHistory,
}

#[derive(Clone, Debug, Deserialize)]
pub struct RemovedDefinition {
    #[serde(rename = "oId")]
    pub o_id: String,
    pub removed: bool,
}

impl MedalManagement<'_> {
    pub async fn default_page(&self) -> Result<DefinitionPage, Error> {
        self.0.api_get(&["admin", "medals"], &[]).await
    }

    pub async fn create(
        &self,
        definition: &DefinitionInput<'_>,
        key: &IdempotencyKey,
    ) -> Result<CreatedDefinition, Error> {
        definition.validate()?;
        self.0
            .api_write(Method::POST, &["admin", "medals"], key, definition)
            .await
    }

    pub async fn update(
        &self,
        id: &MedalId,
        definition: &DefinitionInput<'_>,
        key: &IdempotencyKey,
    ) -> Result<UpdatedDefinition, Error> {
        definition.validate()?;
        let receipt: UpdatedDefinition = self
            .0
            .api_write(
                Method::PUT,
                &["admin", "medals", id.as_str()],
                key,
                definition,
            )
            .await?;
        checked(receipt, |r| r.updated, "unconfirmed medal definition update")
    }

    pub async fn remove(
        &self,
        id: &MedalId,
        key: &IdempotencyKey,
    ) -> Result<RemovedDefinition, Error> {
        let receipt: RemovedDefinition = self
            .0
            .api_write_bodyless(Method::DELETE, &["admin", "medals", id.as_str()], key)
            .await?;
        checked(receipt, |r| r.removed, "unconfirmed medal definition removal")
    }

    pub async fn reorder_sponsor_medals(&self, key: &IdempotencyKey) -> Result<(), Error> {
        #[derive(Deserialize)]
        struct Receipt {
            reordered: bool,
        }
        let receipt: Receipt = self
            .0
            .api_write_bodyless(Method::POST, &["admin", "medals", "sponsor", "reorder"], key)
            .await?;
        checked(receipt, |r| r.reordered, "unconfirmed sponsor medal reordering")?;
        Ok(())
    }
}
