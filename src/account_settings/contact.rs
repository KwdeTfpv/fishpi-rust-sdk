use super::{AccountSettings, ReauthenticationRequired, change, require_write};
use crate::{Error, Session, enrollment::CaptchaProof, security::CurrentProof};
use reqwest::Method;
use serde::{Deserialize, Serialize};
use std::time::{Duration, Instant};
use crate::validation::{chars_within, has_control_or_whitespace, is_ascii_digits};

enum Destination {
    Email(String),
    Phone(String),
}

impl Destination {
    fn parts(&self) -> (&'static str, &str) {
        match self {
            Self::Email(address) => ("email", address),
            Self::Phone(number) => ("phone", number),
        }
    }
}

pub struct ContactChange<'a> {
    session: &'a Session,
    destination: Destination,
}

#[derive(Clone, Copy, Debug)]
pub struct VerificationWindow {
    requested_at: Instant,
}

impl VerificationWindow {
    pub const LIFETIME: Duration = Duration::from_secs(600);

    pub fn estimated_time_remaining(&self) -> Duration {
        Self::LIFETIME.saturating_sub(self.requested_at.elapsed())
    }
}

impl<'a> AccountSettings<'a> {
    pub fn change_email(&self, new_address: &str) -> Result<ContactChange<'a>, Error> {
        let address = new_address.trim().to_lowercase();
        let valid = address.split_once('@').is_some_and(|(local, domain)| {
            !local.is_empty() && !domain.is_empty() && !domain.contains('@')
        });
        if !valid
            || !chars_within(&address, 0..=255)
            || has_control_or_whitespace(&address)
        {
            return Err(Error::InvalidInput(
                "expected a new email address of at most 255 characters",
            ));
        }
        Ok(ContactChange {
            session: self.0,
            destination: Destination::Email(address),
        })
    }

    pub fn change_phone(&self, new_number: &str) -> Result<ContactChange<'a>, Error> {
        let bytes = new_number.as_bytes();
        if bytes.len() != 11
            || bytes[0] != b'1'
            || !(b'3'..=b'9').contains(&bytes[1])
            || !is_ascii_digits(new_number)
        {
            return Err(Error::InvalidInput(
                "expected an 11-digit mainland mobile number",
            ));
        }
        Ok(ContactChange {
            session: self.0,
            destination: Destination::Phone(new_number.to_owned()),
        })
    }
}

#[derive(Serialize)]
struct VerificationRequest<'a> {
    target: &'a str,
    #[serde(flatten)]
    current: &'a CurrentProof,
    captcha: String,
}

#[derive(Serialize)]
struct Confirmation<'a> {
    target: &'a str,
    #[serde(flatten)]
    current: &'a CurrentProof,
    code: &'a str,
}

#[derive(Deserialize)]
struct Acceptance {
    accepted: bool,
}

impl ContactChange<'_> {
    pub fn target(&self) -> &str {
        self.destination.parts().1
    }

    pub async fn send_verification(
        &self,
        current: &CurrentProof,
        captcha: &CaptchaProof<'_>,
    ) -> Result<VerificationWindow, Error> {
        require_write(self.session)?;
        let (kind, target) = self.destination.parts();
        let body = VerificationRequest {
            target,
            current,
            captcha: captcha.encode()?,
        };
        let requested_at = Instant::now();
        let receipt: Acceptance = self
            .session
            .api_command(
                Method::POST,
                &["me", "settings", kind, "verification"],
                &[],
                None,
                Some(&body),
            )
            .await?;
        if !receipt.accepted {
            return Err(Error::Protocol("verification request was not accepted"));
        }
        Ok(VerificationWindow { requested_at })
    }

    pub async fn confirm(
        &self,
        current: &CurrentProof,
        code_from_new_contact: &str,
    ) -> Result<ReauthenticationRequired, Error> {
        if code_from_new_contact.len() != 6
            || !is_ascii_digits(code_from_new_contact)
        {
            return Err(Error::InvalidInput(
                "expected six digits sent to the new contact",
            ));
        }
        let (kind, target) = self.destination.parts();
        change(
            self.session,
            kind,
            &Confirmation {
                target,
                current,
                code: code_from_new_contact,
            },
        )
        .await
    }
}
