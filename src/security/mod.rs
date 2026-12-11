mod devices;
mod mfa;

pub use devices::WebsiteDevice;
pub use mfa::{DisableMfa, EnableMfa, MfaPreparation, MfaStatus};

use crate::{Error, Session};
use serde::Serialize;
use crate::validation::is_ascii_digits;

pub struct AccountSecurity<'a> {
    session: &'a Session,
}

impl Session {
    pub fn security(&self) -> AccountSecurity<'_> {
        AccountSecurity { session: self }
    }
}

impl AccountSecurity<'_> {
    fn require(&self, website_only: bool, scope: &'static str) -> Result<(), Error> {
        if website_only && !self.session.is_website() {
            return Err(Error::InvalidInput(
                "device management requires a bound website login",
            ));
        }
        if !self.session.is_first_party() {
            return Err(Error::InvalidInput(
                "account security requires a first-party session",
            ));
        }
        require_scope(self.session, scope)
    }
}

fn require_scope(session: &Session, scope: &'static str) -> Result<(), Error> {
    if session
        .scopes()
        .split_ascii_whitespace()
        .any(|s| s == scope)
    {
        Ok(())
    } else {
        Err(Error::InvalidInput(scope))
    }
}

fn valid_totp(code: &str) -> bool {
    code.len() == 6 && is_ascii_digits(code)
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct CurrentProof {
    current_password: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    current_totp: Option<String>,
}

impl CurrentProof {
    pub fn new(password: &str, current_totp: Option<&str>) -> Result<Self, Error> {
        if password.is_empty() {
            return Err(Error::InvalidInput("current password required"));
        }
        if current_totp.is_some_and(|s| !valid_totp(s)) {
            return Err(Error::InvalidInput("current TOTP must be six ASCII digits"));
        }
        Ok(Self {
            current_password: format!("{:x}", md5::compute(password.as_bytes())),
            current_totp: current_totp.map(str::to_owned),
        })
    }
}
