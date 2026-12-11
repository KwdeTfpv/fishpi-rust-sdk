use super::PointsDesk;
use crate::{Error, IdempotencyKey};
use reqwest::Method;
use serde::{Deserialize, Serialize};

#[derive(Clone, Copy, Debug, Serialize)]
#[serde(rename_all = "lowercase")]
pub enum ChargeMode {
    Sponsor,
    Direct,
}
#[derive(Serialize)]
pub struct Charge<'a> {
    pub target: &'a str,
    pub amount: u32,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub mode: Option<ChargeMode>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub memo: Option<&'a str>,
}
#[derive(Serialize)]
pub struct AdjustPoints<'a> {
    pub target: &'a str,
    pub point: u32,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub memo: Option<&'a str>,
}
impl AdjustPoints<'_> {
    fn validate(&self) -> Result<(), Error> {
        if self.target.is_empty() || !(1..=10_000_000).contains(&self.point) {
            return Err(Error::InvalidInput(
                "point operation requires a target and 1 to 10000000 points",
            ));
        }
        Ok(())
    }
}
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AdjustmentReceipt {
    pub user_id: String,
    pub user_name: String,
    pub amount: i64,
    pub mode: String,
    pub legacy_receipt: Option<bool>,
    pub replayed: Option<bool>,
}
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ExchangeReceipt {
    pub transfer_id: String,
    pub user_id: String,
    pub user_name: String,
    pub point: i64,
}
impl PointsDesk<'_> {
    pub async fn charge(
        &self,
        entry: &Charge<'_>,
        key: &IdempotencyKey,
    ) -> Result<AdjustmentReceipt, Error> {
        if entry.target.is_empty() || !(1..=1_000_000).contains(&entry.amount) {
            return Err(Error::InvalidInput(
                "charge requires a target and amount in 1 to 1000000",
            ));
        }
        self.0
            .api_write(Method::POST, &["admin", "points", "charge"], key, entry)
            .await
    }
    pub async fn deduct(
        &self,
        entry: &AdjustPoints<'_>,
        key: &IdempotencyKey,
    ) -> Result<AdjustmentReceipt, Error> {
        entry.validate()?;
        self.0
            .api_write(Method::POST, &["admin", "points", "deduct"], key, entry)
            .await
    }
    pub async fn initialize(
        &self,
        entry: &AdjustPoints<'_>,
        key: &IdempotencyKey,
    ) -> Result<AdjustmentReceipt, Error> {
        entry.validate()?;
        self.0
            .api_write(Method::POST, &["admin", "points", "init"], key, entry)
            .await
    }
    pub async fn exchange(
        &self,
        entry: &AdjustPoints<'_>,
        key: &IdempotencyKey,
    ) -> Result<ExchangeReceipt, Error> {
        entry.validate()?;
        self.0
            .api_write(Method::POST, &["admin", "points", "exchange"], key, entry)
            .await
    }
}
