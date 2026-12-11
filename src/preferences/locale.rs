use super::{Preferences, partial_settings};
use crate::{Error, IdempotencyKey};
use serde::Deserialize;

partial_settings!(
    LocaleSettings,
    LocaleChanges {
        language: String,
        timezone: String
    }
);
#[derive(Deserialize)]
#[serde(untagged)]
pub enum TimezoneOption {
    Named { id: String, name: String },
    Id(String),
}
impl TimezoneOption {
    pub fn id(&self) -> &str {
        match self {
            Self::Named { id, .. } | Self::Id(id) => id,
        }
    }
    pub fn name(&self) -> Option<&str> {
        match self {
            Self::Named { name, .. } => Some(name),
            Self::Id(_) => None,
        }
    }
}
#[derive(Deserialize)]
pub struct LocaleOptions {
    pub languages: Vec<String>,
    pub timezones: Vec<TimezoneOption>,
}

impl Preferences<'_> {
    pub async fn locale(&self) -> Result<LocaleSettings, Error> {
        self.read("locale").await
    }
    pub async fn locale_options(&self) -> Result<LocaleOptions, Error> {
        self.read("locale-options").await
    }
    pub async fn update_locale(
        &self,
        changes: &LocaleChanges,
        key: &IdempotencyKey,
    ) -> Result<LocaleSettings, Error> {
        changes.require_field()?;
        if [changes.language.as_deref(), changes.timezone.as_deref()]
            .into_iter()
            .flatten()
            .any(|s| s.is_empty())
        {
            return Err(Error::InvalidInput(
                "expected a language or timezone from locale options",
            ));
        }
        self.save("locale", changes, key).await
    }
}
