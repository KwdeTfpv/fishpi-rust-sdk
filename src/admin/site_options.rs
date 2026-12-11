use super::Administration;
use crate::{Error, IdempotencyKey, Session};
use reqwest::Method;
use serde::{Deserialize, Serialize};
use std::collections::BTreeMap;

pub struct SiteOptions<'a>(&'a Session);
scoped!(Administration<'a>, SiteOptions, site_options, self.0);
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SiteOption {
    pub o_id: String,
    pub option_value: String,
    pub writable: bool,
    pub allowed_values: Vec<String>,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct UpdateReceipt {
    pub updated_count: u64,
    pub updated_at: u64,
    pub replayed: bool,
    pub options: Vec<SiteOption>,
}
#[derive(Clone, Debug, Default, Serialize)]
pub struct ChangeSet {
    options: BTreeMap<String, String>,
}
impl ChangeSet {
    pub fn set(&mut self, option: &SiteOption, value: &str) -> Result<(), Error> {
        if !option.allowed_values.iter().any(|v| v == value) {
            return Err(Error::InvalidInput(
                "select one of this site's allowed option values",
            ));
        }
        self.options.insert(option.o_id.clone(), value.into());
        Ok(())
    }
}
impl SiteOptions<'_> {
    pub async fn list(&self) -> Result<Vec<SiteOption>, Error> {
        #[derive(Deserialize)]
        struct Options {
            options: Vec<SiteOption>,
        }
        let r: Options = self.0.api_get(&["admin", "settings"], &[]).await?;
        Ok(r.options)
    }
    pub async fn update(
        &self,
        changes: &ChangeSet,
        key: &IdempotencyKey,
    ) -> Result<UpdateReceipt, Error> {
        if changes.options.is_empty() {
            return Err(Error::InvalidInput("choose at least one site option"));
        }
        self.0
            .api_write(Method::PUT, &["admin", "settings"], key, changes)
            .await
    }
}
