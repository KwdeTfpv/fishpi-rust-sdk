use super::{ContentActions, CurrentInteraction};
pub use crate::reading::{ArticleVote as VoteState, Vote};
use crate::{Error, IdempotencyKey};
use reqwest::Method;
use serde::{Deserialize, Serialize};

#[derive(Clone, Copy, Debug)]
pub enum VoteTarget<'a> {
    Article(&'a str),
    Comment(&'a str),
}

impl<'a> VoteTarget<'a> {
    fn path(self) -> [&'a str; 3] {
        match self {
            Self::Article(id) => ["articles", id, "vote"],
            Self::Comment(id) => ["comments", id, "vote"],
        }
    }
}

#[derive(Debug, Clone, Deserialize)]
pub struct VoteReceipt {
    #[serde(flatten)]
    pub result: VoteState,
    #[serde(default)]
    pub interaction: CurrentInteraction<VoteState>,
}

#[derive(Serialize)]
struct SetVote {
    vote: &'static str,
}

impl ContentActions<'_> {
    pub async fn vote_state(&self, target: VoteTarget<'_>) -> Result<VoteState, Error> {
        self.0.api_get(&target.path(), &[]).await
    }

    pub async fn set_vote(
        &self,
        target: VoteTarget<'_>,
        vote: Vote,
        key: &IdempotencyKey,
    ) -> Result<VoteReceipt, Error> {
        let vote = match vote {
            Vote::Up => "up",
            Vote::Down => "down",
        };
        self.0
            .api_write(Method::PUT, &target.path(), key, &SetVote { vote })
            .await
    }

    pub async fn clear_vote(
        &self,
        target: VoteTarget<'_>,
        key: &IdempotencyKey,
    ) -> Result<VoteReceipt, Error> {
        self.0
            .api_write_bodyless(Method::DELETE, &target.path(), key)
            .await
    }
}
