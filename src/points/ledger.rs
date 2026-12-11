use super::AccountPoints;
use crate::{
    Error,
    community::{Community, Listing, PageRequest},
};
use serde::Deserialize;

#[derive(Debug, Clone, Copy, Deserialize)]
pub enum PointDirection {
    #[serde(rename = "+")]
    Credit,
    #[serde(rename = "-")]
    Debit,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct LedgerSummary {
    pub time: i64,
    pub amount: i64,
    pub operation: PointDirection,
    pub balance: i64,
    #[serde(rename = "type")]
    pub type_code: i64,
    pub display_type: String,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct LedgerEntry {
    #[serde(flatten)]
    pub summary: LedgerSummary,
    pub description_html: String,
}

impl AccountPoints<'_> {
    pub async fn ledger(&self, page: PageRequest) -> Result<Listing<LedgerEntry>, Error> {
        self.0.api_get(&["me", "points"], &page.query()).await
    }
}

impl Community<'_> {
    pub async fn member_point_history(
        &self,
        user_name: &str,
        page: PageRequest,
    ) -> Result<Listing<LedgerSummary>, Error> {
        self.0
            .get(&["users", user_name, "points"], &page.query())
            .await
    }
}
