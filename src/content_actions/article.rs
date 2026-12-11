use super::{ContentActions, CurrentInteraction, PendingPayment};
pub use crate::reading::ArticleThanks;
use crate::{Error, IdempotencyKey};
use reqwest::Method;
use serde::Deserialize;

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ArticleReward {
    pub id: String,
    pub rewarded: bool,
    pub reward_point: i64,
}

#[derive(Clone, Debug, Deserialize)]
pub struct RewardReceipt {
    pub id: String,
    pub rewarded: bool,
}

#[derive(Clone, Debug, Deserialize)]
pub struct ArticleThanksReceipt {
    pub id: String,
    pub thanked: bool,
    #[serde(default)]
    pub interaction: CurrentInteraction<ArticleThanks>,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PaidStickReceipt {
    pub id: String,
    pub stuck_at: i64,
    pub paid_points: u64,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ArticleReadReceipt {
    pub article_id: String,
    pub recorded: bool,
}

impl<'s> ContentActions<'s> {
    pub async fn article_reward(&self, id: &str) -> Result<ArticleReward, Error> {
        self.0.api_get(&["articles", id, "reward"], &[]).await
    }

    pub fn prepare_article_reward<'a>(
        &self,
        id: &'a str,
        key: &'a IdempotencyKey,
    ) -> PendingPayment<'a, RewardReceipt>
    where
        's: 'a,
    {
        PendingPayment::new(self.0, ["articles", id, "reward"], key)
    }

    pub async fn article_thanks(&self, id: &str) -> Result<ArticleThanks, Error> {
        self.0.api_get(&["articles", id, "thanks"], &[]).await
    }

    pub fn prepare_article_thanks<'a>(
        &self,
        id: &'a str,
        key: &'a IdempotencyKey,
    ) -> PendingPayment<'a, ArticleThanksReceipt>
    where
        's: 'a,
    {
        PendingPayment::new(self.0, ["articles", id, "thanks"], key)
    }

    pub fn prepare_paid_stick<'a>(
        &self,
        id: &'a str,
        key: &'a IdempotencyKey,
    ) -> PendingPayment<'a, PaidStickReceipt>
    where
        's: 'a,
    {
        PendingPayment::new(self.0, ["articles", id, "stick"], key)
    }

    pub async fn record_displayed_article(&self, id: &str) -> Result<ArticleReadReceipt, Error> {
        self.0
            .api_command(
                Method::POST,
                &["articles", id, "reads"],
                &[],
                None,
                None::<&()>,
            )
            .await
    }
}
