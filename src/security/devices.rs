use super::{AccountSecurity, require_scope};
use crate::{Error, Session};
use reqwest::Method;
use serde::Deserialize;
use crate::validation::has_control;

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct Entry {
    id: String,
    label: String,
    last_active_at: u64,
    current: bool,
}

pub struct WebsiteDevice<'a> {
    session: &'a Session,
    entry: Entry,
}

impl<'a> AccountSecurity<'a> {
    pub async fn website_devices(&self) -> Result<Vec<WebsiteDevice<'a>>, Error> {
        #[derive(Deserialize)]
        struct Devices {
            list: Vec<Entry>,
        }
        self.require(true, "profile.read")?;
        let devices: Devices = self
            .session
            .api_get(&["me", "security", "devices"], &[])
            .await?;
        devices
            .list
            .into_iter()
            .map(|entry| {
                if entry.id.is_empty()
                    || matches!(entry.id.as_str(), "." | "..")
                    || has_control(&entry.id)
                {
                    return Err(Error::Protocol("invalid device identifier"));
                }
                Ok(WebsiteDevice {
                    session: self.session,
                    entry,
                })
            })
            .collect()
    }
}

impl WebsiteDevice<'_> {
    pub fn id(&self) -> &str {
        &self.entry.id
    }
    pub fn label(&self) -> &str {
        &self.entry.label
    }
    pub fn last_active_at(&self) -> u64 {
        self.entry.last_active_at
    }
    pub fn is_current(&self) -> bool {
        self.entry.current
    }

    pub async fn confirm_sign_out(&self) -> Result<(), Error> {
        #[derive(Deserialize)]
        struct Receipt {
            revoked: bool,
        }
        if self.is_current() {
            return Err(Error::InvalidInput(
                "cannot revoke the current website device",
            ));
        }
        require_scope(self.session, "settings.write")?;
        let receipt: Receipt = self
            .session
            .api_command(
                Method::DELETE,
                &["me", "security", "devices", &self.entry.id],
                &[],
                None,
                None::<&()>,
            )
            .await?;
        if !receipt.revoked {
            return Err(Error::Protocol("device revocation not acknowledged"));
        }
        Ok(())
    }
}
