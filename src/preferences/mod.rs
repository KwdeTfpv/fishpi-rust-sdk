mod display;
mod functions;
mod identity;
mod images;
mod locale;
mod personality;
mod visibility;

pub use display::*;
pub use functions::*;
use crate::validation::has_control_or_whitespace;
pub use identity::*;
pub use images::*;
pub use locale::*;
pub use personality::*;
pub use visibility::*;

use crate::{Error, IdempotencyKey, Session};
use reqwest::{Method, Url};
use serde::{Deserialize, Serialize, de::DeserializeOwned};

pub struct Preferences<'a>(&'a Session);

scoped!(Session, Preferences, preferences, self);

#[derive(Deserialize)]
pub struct SettingsOverview {
    pub profile: ProfileSettings,
    pub privacy: PrivacyOverview,
    pub display: DisplaySettings,
}

impl Preferences<'_> {
    pub async fn overview(&self) -> Result<SettingsOverview, Error> {
        self.0.api_get(&["me", "settings"], &[]).await
    }
    async fn read<T: DeserializeOwned>(&self, section: &'static str) -> Result<T, Error> {
        self.0.api_get(&["me", "settings", section], &[]).await
    }
    async fn save<T: DeserializeOwned>(
        &self,
        section: &'static str,
        body: &impl Serialize,
        key: &IdempotencyKey,
    ) -> Result<T, Error> {
        self.0
            .api_write(Method::PUT, &["me", "settings", section], key, body)
            .await
    }
}

fn web_url(text: &str) -> Result<Url, Error> {
    let invalid = || Error::InvalidInput("expected an absolute HTTP or HTTPS URL");
    let (scheme, rest) = text.split_once("://").ok_or_else(invalid)?;
    if !(scheme.eq_ignore_ascii_case("https") || scheme.eq_ignore_ascii_case("http"))
        || rest
            .split(['/', '?', '#'])
            .next()
            .unwrap_or_default()
            .is_empty()
        || text.contains('\\')
        || has_control_or_whitespace(text)
    {
        return Err(invalid());
    }
    Url::parse(text).map_err(|_| invalid())
}

macro_rules! partial_settings {
    ($current:ident, $change:ident { $( $(#[$attr:meta])* $field:ident: $ty:ty ),+ $(,)? }) => {
        #[derive(serde::Deserialize)]
        #[serde(rename_all = "camelCase")]
        pub struct $current { $( $(#[$attr])* pub $field: $ty, )+ }
        #[derive(Default, serde::Serialize)]
        #[serde(rename_all = "camelCase")]
        pub struct $change { $( $(#[$attr])* #[serde(skip_serializing_if = "Option::is_none")] pub $field: Option<$ty>, )+ }
        impl $change {
            fn require_field(&self) -> Result<(), crate::Error> {
                if false $( || self.$field.is_some() )+ { Ok(()) } else { Err(crate::Error::InvalidInput("at least one setting is required")) }
            }
        }
    };
}
pub(crate) use partial_settings;
