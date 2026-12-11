use super::GameDirectoryActions;
use crate::{Error, IdempotencyKey};
use reqwest::Method;
use serde::{Deserialize, Serialize};

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize)]
#[serde(rename_all = "lowercase")]
pub enum Ballot {
    Like,
    Dislike,
}
#[derive(Clone, Copy, Debug, PartialEq, Eq, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum ViewerVote {
    Like,
    Dislike,
    #[serde(rename = "")]
    None,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct VoteReceipt {
    pub user_vote: ViewerVote,
    pub up_count: u64,
    pub down_count: u64,
    pub changed: bool,
}
impl GameDirectoryActions<'_> {
    pub async fn set_vote(
        &self,
        game_id: &str,
        value: Ballot,
        key: &IdempotencyKey,
    ) -> Result<VoteReceipt, Error> {
        #[derive(Serialize)]
        struct SetBallot {
            value: Ballot,
        }
        self.0
            .api_write(
                Method::PUT,
                &["fish-games", game_id, "vote"],
                key,
                &SetBallot { value },
            )
            .await
    }
    pub async fn clear_vote(
        &self,
        game_id: &str,
        key: &IdempotencyKey,
    ) -> Result<VoteReceipt, Error> {
        self.0
            .api_write_bodyless(Method::DELETE, &["fish-games", game_id, "vote"], key)
            .await
    }
}
