use super::{Conversations, validate_id};
use crate::{Error, IdempotencyKey, Session};
use reqwest::Method;
use serde::{Deserialize, Serialize};
use crate::validation::utf16_within;

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Message {
    pub id: String,
    pub from_id: String,
    pub to_id: String,
    pub from_me: bool,
    pub sent_at: String,
    pub content: String,
    pub content_html: String,
    pub preview: String,
    pub available: bool,
}

#[derive(Serialize)]
struct MessageBody {
    content: String,
}

pub struct PreparedMessage {
    session: Session,
    peer_id: String,
    body: MessageBody,
    key: IdempotencyKey,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SendReceipt {
    pub id: String,
    pub peer_id: String,
    pub sent_at: String,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct WithdrawalReceipt {
    pub id: String,
    pub peer_id: String,
    pub removed: bool,
}

impl Conversations<'_> {
    pub fn prepare_message(
        &self,
        peer_id: &str,
        key: IdempotencyKey,
        content: String,
    ) -> Result<PreparedMessage, Error> {
        validate_id(peer_id)?;
        if content.trim().is_empty() || !utf16_within(&content, 0..=10_240) {
            return Err(Error::InvalidInput(
                "private message content must be nonblank and at most 10240 UTF-16 units",
            ));
        }
        Ok(PreparedMessage {
            session: self.session.clone(),
            peer_id: peer_id.to_owned(),
            key,
            body: MessageBody { content },
        })
    }

    pub async fn withdraw(
        &self,
        message_id: &str,
        key: &IdempotencyKey,
    ) -> Result<WithdrawalReceipt, Error> {
        validate_id(message_id)?;
        self.session
            .api_write_bodyless(Method::DELETE, &["me", "messages", message_id], key)
            .await
    }
}

impl PreparedMessage {
    pub async fn send(&self) -> Result<SendReceipt, Error> {
        self.session
            .api_write(
                Method::POST,
                &["me", "conversations", &self.peer_id, "messages"],
                &self.key,
                &self.body,
            )
            .await
    }
}
