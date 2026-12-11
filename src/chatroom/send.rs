use super::{Chatroom, MessageId};
use crate::{Error, IdempotencyKey, Session};
use reqwest::Method;
use serde::{Deserialize, Serialize};
use crate::validation::chars_within;

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct MessageDraft {
    pub content: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub reply_to_message_id: Option<MessageId>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub client: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MessageReceipt {
    pub id: MessageId,
    pub created_at: i64,
}

#[derive(Debug, Clone, Deserialize)]
pub struct WithdrawalReceipt {
    pub id: MessageId,
    pub removed: bool,
    pub cost: u64,
}

pub struct PreparedMessage(PreparedSend<MessageDraft>);

pub(super) struct PreparedSend<B> {
    session: Session,
    path: &'static [&'static str],
    body: B,
    key: IdempotencyKey,
    confirmation_required: bool,
}

#[derive(Debug)]
pub enum SendOutcome {
    Sent(MessageReceipt),
    ConfirmationRequired(Error),
}

impl Chatroom<'_> {
    pub fn prepare_message(
        &self,
        key: IdempotencyKey,
        draft: MessageDraft,
    ) -> Result<PreparedMessage, Error> {
        if !chars_within(&draft.content, 0..=4096)
            || (draft.content.trim().is_empty() && draft.reply_to_message_id.is_none())
        {
            return Err(Error::InvalidInput("invalid message content"));
        }
        if draft
            .reply_to_message_id
            .as_ref()
            .is_some_and(|id| id.as_str().len() > 32)
        {
            return Err(Error::InvalidInput("reply message ID exceeds 32 digits"));
        }
        if draft.client.as_deref().is_some_and(|v| {
            !chars_within(v, 0..=128)
                || !v.split_once('/').is_some_and(|(brand, version)| {
                    !brand.trim().is_empty() && !version.trim().is_empty()
                })
        }) {
            return Err(Error::InvalidInput(
                "client must be brand/version, at most 128 characters",
            ));
        }
        Ok(PreparedMessage(PreparedSend::new(
            self.session.clone(),
            &["chat", "messages"],
            key,
            draft,
        )))
    }

    pub async fn withdraw(
        &self,
        id: &MessageId,
        key: &IdempotencyKey,
    ) -> Result<WithdrawalReceipt, Error> {
        self.session
            .api_write_bodyless(Method::DELETE, &["chat", "messages", id.as_str()], key)
            .await
    }
}

impl PreparedMessage {
    pub async fn send(&mut self) -> Result<SendOutcome, Error> {
        self.0.send().await
    }
    pub async fn confirm(&mut self) -> Result<SendOutcome, Error> {
        self.0.confirm().await
    }
}

impl<B: Serialize> PreparedSend<B> {
    pub(super) fn new(
        session: Session,
        path: &'static [&'static str],
        key: IdempotencyKey,
        body: B,
    ) -> Self {
        Self {
            session,
            path,
            key,
            body,
            confirmation_required: false,
        }
    }
    pub(super) async fn send(&mut self) -> Result<SendOutcome, Error> {
        if self.confirmation_required {
            return Err(Error::InvalidInput(
                "message requires explicit confirmation",
            ));
        }
        self.submit().await
    }

    pub(super) async fn confirm(&mut self) -> Result<SendOutcome, Error> {
        if !self.confirmation_required {
            return Err(Error::InvalidInput(
                "message confirmation was not requested",
            ));
        }
        self.submit().await
    }

    async fn submit(&mut self) -> Result<SendOutcome, Error> {
        match self
            .session
            .api_write(Method::POST, self.path, &self.key, &self.body)
            .await
        {
            Ok(receipt) => {
                self.confirmation_required = false;
                Ok(SendOutcome::Sent(receipt))
            }
            Err(err)
                if err.status() == Some(409) && err.code() == Some("confirmation_required") =>
            {
                self.confirmation_required = true;
                Ok(SendOutcome::ConfirmationRequired(err))
            }
            Err(err) => Err(err),
        }
    }
}
