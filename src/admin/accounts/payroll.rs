use super::Payroll;
use crate::{Error, IdempotencyKey};
use reqwest::Method;
use serde::{Deserialize, Serialize};
#[derive(Serialize)]
pub struct Payment<'a> {
    pub target: &'a str,
    pub amount: u32,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub memo: Option<&'a str>,
}
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PaymentResult {
    pub index: usize,
    pub target: String,
    pub ok: bool,
    pub amount: Option<i64>,
    pub user_id: Option<String>,
    pub user_name: Option<String>,
    pub transfer_id: Option<String>,
    pub error: Option<String>,
}
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PayReport {
    pub success_count: usize,
    pub failure_count: usize,
    pub total_amount: i64,
    pub results: Vec<PaymentResult>,
}
impl Payroll<'_> {
    pub async fn pay(
        &self,
        items: &[Payment<'_>],
        key: &IdempotencyKey,
    ) -> Result<PayReport, Error> {
        if !(1..=200).contains(&items.len())
            || items
                .iter()
                .any(|i| i.target.is_empty() || !(1..=1_000_000).contains(&i.amount))
        {
            return Err(Error::InvalidInput(
                "payroll requires 1 to 200 named payments of 1 to 1000000",
            ));
        }
        #[derive(Serialize)]
        struct Batch<'a, 'b> {
            items: &'a [Payment<'b>],
        }
        let r: PayReport = self
            .0
            .api_write(Method::POST, &["admin", "salary", "pay"], key, &Batch { items })
            .await?;
        let successes = r.results.iter().filter(|i| i.ok).count();
        if r.results.len() != items.len()
            || r.success_count != successes
            || r.failure_count != r.results.len() - successes
        {
            return Err(Error::Protocol("inconsistent payroll batch receipt"));
        }
        Ok(r)
    }
}
