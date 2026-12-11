use super::{Chatroom, MessageId};
use crate::{
    Error, IdempotencyKey,
    reactions::{self, ReactionReceipt, ReactionState},
};

impl Chatroom<'_> {
    pub async fn reactions(&self, id: &MessageId) -> Result<ReactionState, Error> {
        self.session
            .api_get(&["chat", "messages", id.as_str(), "reactions"], &[])
            .await
    }
    pub async fn set_reaction(
        &self,
        id: &MessageId,
        value: &str,
        key: &IdempotencyKey,
    ) -> Result<ReactionReceipt, Error> {
        reactions::set(
            self.session,
            &["chat", "messages", id.as_str(), "reactions"],
            value,
            key,
        )
        .await
    }
    pub async fn clear_reaction(
        &self,
        id: &MessageId,
        key: &IdempotencyKey,
    ) -> Result<ReactionReceipt, Error> {
        reactions::clear(
            self.session,
            &["chat", "messages", id.as_str(), "reactions"],
            key,
        )
        .await
    }
}
