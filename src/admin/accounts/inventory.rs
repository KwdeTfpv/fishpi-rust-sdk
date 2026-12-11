use super::Inventory;
use crate::{Error, IdempotencyKey};
use reqwest::Method;
use serde::{Deserialize, Serialize};
#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ItemAdjustment<'a> {
    pub target: &'a str,
    pub item: &'a str,
    pub number: i32,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub max_take: Option<u32>,
}
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ItemReceipt {
    pub user_id: String,
    pub user_name: String,
    pub item: String,
    pub number: i64,
}
impl Inventory<'_> {
    pub async fn adjust(
        &self,
        change: &ItemAdjustment<'_>,
        key: &IdempotencyKey,
    ) -> Result<ItemReceipt, Error> {
        if change.target.is_empty()
            || change.item.is_empty()
            || !(-100_000..=100_000).contains(&change.number)
            || change.max_take.is_some_and(|n| n > 1_000_000)
        {
            return Err(Error::InvalidInput("invalid inventory adjustment"));
        }
        self.0
            .api_write(Method::POST, &["admin", "bags", "adjust"], key, change)
            .await
    }
}
