use super::{MedalManagement, ReceiptHistory, Targets};
use crate::{Error, IdempotencyKey};
use crate::session::checked;
use reqwest::Method;
use serde::{Deserialize, Serialize};

#[derive(Clone, Copy, Debug, Default, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct GrantTerms<'a> {
    #[serde(skip_serializing_if = "Option::is_none")]
    pub expire_time: Option<i64>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub data: Option<&'a str>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct Target<'a> {
    medal_id: &'a str,
    target: &'a str,
}

impl<'a> Target<'a> {
    fn new(medal_id: &'a str, target: &'a str) -> Result<Self, Error> {
        if medal_id.is_empty() || target.is_empty() {
            return Err(Error::InvalidInput("expected a medal ID and a target"));
        }
        Ok(Self { medal_id, target })
    }
}

#[derive(Serialize)]
struct Grant<'a, T> {
    #[serde(flatten)]
    recipients: T,
    #[serde(flatten)]
    terms: GrantTerms<'a>,
}

impl<'a, T> Grant<'a, T> {
    fn new(recipients: T, terms: GrantTerms<'a>) -> Result<Self, Error> {
        if terms.expire_time.is_some_and(|time| time < 0) {
            return Err(Error::InvalidInput("medal expiration must be nonnegative"));
        }
        Ok(Self { recipients, terms })
    }
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct GrantReceipt {
    pub user_id: String,
    pub user_name: String,
    pub medal_id: String,
    pub expire_time: i64,
    #[serde(flatten)]
    pub history: ReceiptHistory,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct BatchGrantResult {
    pub target: String,
    pub user_id: Option<String>,
    pub user_name: Option<String>,
    pub ok: bool,
    pub error: Option<String>,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct BatchGrantReceipt {
    pub medal_id: String,
    pub success_count: usize,
    pub failure_count: usize,
    pub results: Vec<BatchGrantResult>,
    #[serde(flatten)]
    pub history: ReceiptHistory,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RevocationReceipt {
    pub user_id: String,
    pub user_name: String,
    pub medal_id: String,
    pub revoked: bool,
}

impl MedalManagement<'_> {
    pub async fn grant(
        &self,
        medal_id: &str,
        target: &str,
        terms: GrantTerms<'_>,
        key: &IdempotencyKey,
    ) -> Result<GrantReceipt, Error> {
        let grant = Grant::new(Target::new(medal_id, target)?, terms)?;
        let receipt: GrantReceipt = self
            .0
            .api_write(
                Method::POST,
                &["admin", "medals", "grant"],
                key,
                &grant,
            )
            .await?;
        checked(receipt, |r| r.medal_id == medal_id, "unexpected medal in grant receipt")
    }

    pub async fn grant_batch(
        &self,
        medal_id: &str,
        targets: &[&str],
        terms: GrantTerms<'_>,
        key: &IdempotencyKey,
    ) -> Result<BatchGrantReceipt, Error> {
        let grant = Grant::new(Targets::new(medal_id, targets)?, terms)?;
        let receipt: BatchGrantReceipt = self
            .0
            .api_write(
                Method::POST,
                &["admin", "medals", "batch-grant"],
                key,
                &grant,
            )
            .await?;
        let successes = receipt.results.iter().filter(|r| r.ok).count();
        if receipt.medal_id != medal_id
            || receipt.success_count != successes
            || receipt.failure_count != receipt.results.len() - successes
        {
            return Err(Error::Protocol("inconsistent batch medal grant receipt"));
        }
        Ok(receipt)
    }

    pub async fn revoke(
        &self,
        medal_id: &str,
        target: &str,
        key: &IdempotencyKey,
    ) -> Result<RevocationReceipt, Error> {
        let recipient = Target::new(medal_id, target)?;
        let receipt: RevocationReceipt = self
            .0
            .api_write(
                Method::POST,
                &["admin", "medals", "revoke"],
                key,
                &recipient,
            )
            .await?;
        checked(
            receipt,
            |r| r.revoked && r.medal_id == medal_id,
            "unexpected medal revocation receipt",
        )
    }
}
