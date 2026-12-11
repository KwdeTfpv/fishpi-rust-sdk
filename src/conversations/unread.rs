use super::{Conversations, validate_id};
use crate::{Error, IdempotencyKey};
use reqwest::Method;
use serde::Deserialize;

#[derive(Debug, Clone, Deserialize)]
pub struct ReadReceipt {
    pub changed: u64,
}

impl Conversations<'_> {
    pub async fn unread_count(&self) -> Result<u64, Error> {
        #[derive(Deserialize)]
        struct Unread {
            count: u64,
        }
        self.session
            .api_get::<Unread>(&["me", "messages", "unread-count"], &[])
            .await
            .map(|data| data.count)
    }

    pub async fn mark_read(
        &self,
        peer_id: &str,
        key: &IdempotencyKey,
    ) -> Result<ReadReceipt, Error> {
        validate_id(peer_id)?;
        self.session
            .api_write_bodyless(Method::POST, &["me", "conversations", peer_id, "read"], key)
            .await
    }

    pub async fn mark_all_read(&self, key: &IdempotencyKey) -> Result<ReadReceipt, Error> {
        self.session
            .api_write_bodyless(Method::POST, &["me", "conversations", "read"], key)
            .await
    }
}
