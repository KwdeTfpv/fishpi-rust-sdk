use super::{Preferences, display::view_mode, partial_settings, web_url};
use crate::{Error, IdempotencyKey};
use crate::validation::chars_within;

view_mode!(ListViewMode, Title, TitleAndSummary);
partial_settings!(
    FunctionSettings,
    FunctionChanges {
        list_page_size: u8,
        list_view_mode: ListViewMode,
        notifications: bool,
        subscription_email: bool,
        keyboard_shortcuts: bool,
        auto_subscribe_on_reply: bool,
        external_link_confirmation: bool,
        chat_image_blur: bool,
        #[serde(rename = "indexRedirectURL")]
        index_redirect_url: String,
    }
);

impl Preferences<'_> {
    pub async fn functions(&self) -> Result<FunctionSettings, Error> {
        self.read("functions").await
    }
    pub async fn update_functions(
        &self,
        changes: &FunctionChanges,
        key: &IdempotencyKey,
    ) -> Result<FunctionSettings, Error> {
        changes.require_field()?;
        if changes
            .list_page_size
            .is_some_and(|v| !(10..=96).contains(&v))
        {
            return Err(Error::InvalidInput(
                "list page size must be between 10 and 96",
            ));
        }
        if let Some(url) = changes
            .index_redirect_url
            .as_deref()
            .filter(|s| !s.is_empty())
        {
            let parsed = web_url(url)?;
            if !chars_within(url, 0..=255)
                || parsed.origin() != self.0.transport().url("/").origin()
                || !parsed.username().is_empty()
                || parsed.password().is_some()
            {
                return Err(Error::InvalidInput(
                    "expected a same-site index redirect URL of at most 255 characters",
                ));
            }
        }
        self.save("functions", changes, key).await
    }
}
