mod contact;
mod password;

use crate::{Error, Session};
pub use contact::{ContactChange, VerificationWindow};
use reqwest::Method;
use serde::{Deserialize, Serialize};

pub struct AccountSettings<'a>(&'a Session);

#[must_use]
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct ReauthenticationRequired(());

scoped!(Session, AccountSettings, account_settings, self);

fn require_write(session: &Session) -> Result<(), Error> {
    if !session.is_first_party() {
        return Err(Error::InvalidInput(
            "first-party access required for account settings",
        ));
    }
    if !session
        .scopes()
        .split_ascii_whitespace()
        .any(|s| s == "settings.write")
    {
        return Err(Error::InvalidInput("settings.write scope required"));
    }
    Ok(())
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct ChangeReceipt {
    changed: bool,
    reauthentication_required: bool,
}

async fn change(
    session: &Session,
    setting: &str,
    body: &impl Serialize,
) -> Result<ReauthenticationRequired, Error> {
    require_write(session)?;
    let result: ChangeReceipt = session
        .security_change(Method::PUT, &["me", "settings", setting], None, body)
        .await?;
    if !result.changed || !result.reauthentication_required {
        return Err(Error::Protocol(
            "invalid account change receipt; reauthenticate and verify",
        ));
    }
    Ok(ReauthenticationRequired(()))
}
