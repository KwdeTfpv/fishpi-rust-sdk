use super::{AccountSecurity, CurrentProof, valid_totp};
use crate::{Error, IdempotencyKey};
use reqwest::Method;
use serde::{Deserialize, Serialize};

const MFA: &[&str] = &["me", "security", "mfa"];

#[derive(Deserialize, Clone, Copy, Debug, Eq, PartialEq)]
pub struct MfaStatus {
    pub enabled: bool,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MfaPreparation {
    preparation_id: String,
    secret: String,
    otpauth_uri: String,
    expires_at: u64,
}

pub struct EnableMfa {
    key: IdempotencyKey,
    preparation_id: String,
    new_totp: String,
}

pub struct DisableMfa {
    key: IdempotencyKey,
}

impl MfaPreparation {
    pub fn secret(&self) -> &str {
        &self.secret
    }
    pub fn otpauth_uri(&self) -> &str {
        &self.otpauth_uri
    }
    pub fn expires_at(&self) -> u64 {
        self.expires_at
    }
    pub fn enable(&self, key: IdempotencyKey, new_totp: &str) -> Result<EnableMfa, Error> {
        if !valid_totp(new_totp) {
            return Err(Error::InvalidInput("new TOTP must be six ASCII digits"));
        }
        Ok(EnableMfa {
            key,
            preparation_id: self.preparation_id.clone(),
            new_totp: new_totp.to_owned(),
        })
    }
}

impl DisableMfa {
    pub fn new(key: IdempotencyKey) -> Self {
        Self { key }
    }
}

impl AccountSecurity<'_> {
    pub async fn mfa_status(&self) -> Result<MfaStatus, Error> {
        self.require(false, "profile.read")?;
        self.session.api_get(MFA, &[]).await
    }

    pub async fn prepare_mfa(&self, proof: &CurrentProof) -> Result<MfaPreparation, Error> {
        self.require(false, "settings.write")?;
        let data: MfaPreparation = self
            .session
            .api_command(
                Method::POST,
                &["me", "security", "mfa", "preparations"],
                &[],
                None,
                Some(proof),
            )
            .await?;
        if data.preparation_id.is_empty()
            || data.secret.is_empty()
            || !data.otpauth_uri.starts_with("otpauth://totp/")
            || data.expires_at == 0
        {
            return Err(Error::Protocol("invalid authenticator preparation"));
        }
        Ok(data)
    }

    pub async fn confirm_enable_mfa(
        &self,
        change: &EnableMfa,
        proof: &CurrentProof,
    ) -> Result<MfaStatus, Error> {
        #[derive(Serialize)]
        #[serde(rename_all = "camelCase")]
        struct Enable<'a> {
            #[serde(flatten)]
            proof: &'a CurrentProof,
            preparation_id: &'a str,
            new_totp: &'a str,
        }
        self.require(false, "settings.write")?;
        let body = Enable {
            proof,
            preparation_id: &change.preparation_id,
            new_totp: &change.new_totp,
        };
        let status: MfaStatus = self
            .session
            .security_change(Method::PUT, MFA, Some(&change.key), &body)
            .await?;
        if !status.enabled {
            return Err(Error::Protocol("MFA activation not acknowledged"));
        }
        Ok(status)
    }

    pub async fn confirm_disable_mfa(
        &self,
        change: &DisableMfa,
        proof: &CurrentProof,
    ) -> Result<MfaStatus, Error> {
        self.require(false, "settings.write")?;
        let status: MfaStatus = self
            .session
            .security_change(Method::DELETE, MFA, Some(&change.key), proof)
            .await?;
        if status.enabled {
            return Err(Error::Protocol("MFA deactivation not acknowledged"));
        }
        Ok(status)
    }
}
