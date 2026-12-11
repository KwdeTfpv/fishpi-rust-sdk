use super::{ContentActions, CurrentInteraction, PendingPayment};
use crate::{Error, IdempotencyKey};
use serde::Deserialize;

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CommentThanksState {
    pub id: String,
    pub thanked: bool,
    pub can_thank: bool,
    pub thank_count: u64,
    pub thank_point: u64,
}

#[derive(Clone, Debug, Deserialize)]
pub struct CommentThanksReceipt {
    pub id: String,
    pub thanked: bool,
    #[serde(default)]
    pub interaction: CurrentInteraction<CommentThanksState>,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AcceptanceState {
    pub id: String,
    pub accepted: bool,
    pub can_accept: bool,
    pub offer_point: u64,
}

#[derive(Clone, Debug, Deserialize)]
pub struct AcceptanceReceipt {
    pub id: String,
    pub accepted: bool,
}

impl<'s> ContentActions<'s> {
    pub async fn comment_thanks(&self, id: &str) -> Result<CommentThanksState, Error> {
        self.0.api_get(&["comments", id, "thanks"], &[]).await
    }

    pub fn prepare_comment_thanks<'a>(
        &self,
        id: &'a str,
        key: &'a IdempotencyKey,
    ) -> PendingPayment<'a, CommentThanksReceipt>
    where
        's: 'a,
    {
        PendingPayment::new(self.0, ["comments", id, "thanks"], key)
    }

    pub async fn comment_acceptance(&self, id: &str) -> Result<AcceptanceState, Error> {
        self.0.api_get(&["comments", id, "accept"], &[]).await
    }

    pub fn prepare_acceptance<'a>(
        &self,
        id: &'a str,
        key: &'a IdempotencyKey,
    ) -> PendingPayment<'a, AcceptanceReceipt>
    where
        's: 'a,
    {
        PendingPayment::new(self.0, ["comments", id, "accept"], key)
    }
}
