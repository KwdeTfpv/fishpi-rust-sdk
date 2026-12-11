use super::{ConfigurationSnapshot, ProfessionManagement, json};
use crate::Error;
use serde::{Deserialize, Serialize};

#[derive(Clone, Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ConfigurationImport<'a> {
    config_json: &'a str,
}

impl<'a> ConfigurationImport<'a> {
    pub fn parse(config_json: &'a str) -> Result<Self, Error> {
        json::validate(config_json, true)?;
        Ok(Self { config_json })
    }
    pub fn config_json(&self) -> &str {
        self.config_json
    }
}

#[derive(Clone, Debug)]
pub struct ExportedConfiguration {
    config_json: String,
    snapshot: ConfigurationSnapshot,
}

impl ExportedConfiguration {
    pub fn snapshot(&self) -> &ConfigurationSnapshot {
        &self.snapshot
    }
    pub fn config_json(&self) -> &str {
        &self.config_json
    }
    pub fn for_import(&self) -> ConfigurationImport<'_> {
        ConfigurationImport {
            config_json: &self.config_json,
        }
    }
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ImportCandidate {
    pub profession_code: String,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ImportConflict {
    pub profession_code: String,
    pub reason: String,
}
#[derive(Clone, Debug, Deserialize)]
pub struct ImportPrecheck {
    pub valid: bool,
    pub error: Option<String>,
    pub total: Option<u64>,
    pub ready: Option<Vec<ImportCandidate>>,
    pub conflicts: Option<Vec<ImportConflict>>,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ImportReceipt {
    pub imported_count: u64,
}

impl ProfessionManagement<'_> {
    pub async fn export(&self) -> Result<ExportedConfiguration, Error> {
        let document: serde_json::Value = self
            .read(&["admin", "professions", "config", "export"])
            .await?;
        let config_json = serde_json::to_string(&document)
            .map_err(|_| Error::Protocol("invalid profession export"))?;
        let snapshot = serde_json::from_value(document)
            .map_err(|_| Error::Protocol("invalid profession snapshot"))?;
        Ok(ExportedConfiguration {
            config_json,
            snapshot,
        })
    }
    pub async fn precheck(
        &self,
        import: &ConfigurationImport<'_>,
    ) -> Result<ImportPrecheck, Error> {
        self.post(&["admin", "professions", "config", "precheck"], import)
            .await
    }
    pub async fn import(&self, import: &ConfigurationImport<'_>) -> Result<ImportReceipt, Error> {
        self.post(&["admin", "professions", "config", "import"], import)
            .await
    }
}
