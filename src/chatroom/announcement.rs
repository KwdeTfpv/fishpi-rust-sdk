use super::Chatroom;
use crate::{Error, IdempotencyKey, Session};
use reqwest::Method;
use serde::{Deserialize, Serialize};
use crate::validation::utf16_within;

#[derive(Debug, Clone, Deserialize)]
pub struct Topic {
    pub text: String,
}
#[derive(Debug, Clone, Deserialize)]
pub struct TopicReceipt {
    pub text: String,
    pub cost: u64,
    pub revision: String,
}
#[derive(Debug, Clone, Deserialize)]
pub struct BarragePrice {
    pub amount: u64,
    pub unit: String,
}
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct BarrageReceipt {
    pub id: String,
    pub created_at: i64,
    pub cost: u64,
    pub unit: String,
}

pub struct TopicChange(Announcement);
pub struct SendBarrage(Announcement);

#[derive(Debug)]
pub enum AnnouncementOutcome<T> {
    Accepted(T),
    ConfirmationRequired(Error),
}

#[derive(Serialize)]
#[serde(untagged)]
enum AnnouncementBody {
    Topic {
        text: String,
    },
    Barrage {
        content: String,
        #[serde(skip_serializing_if = "Option::is_none")]
        color: Option<String>,
    },
}
struct Announcement {
    session: Session,
    body: AnnouncementBody,
    key: IdempotencyKey,
    needs_confirmation: bool,
}

impl Chatroom<'_> {
    pub async fn topic(&self) -> Result<Topic, Error> {
        self.session.api_get(&["chat", "topic"], &[]).await
    }
    pub async fn barrage_price(&self) -> Result<BarragePrice, Error> {
        self.session
            .api_get(&["chat", "barrager", "price"], &[])
            .await
    }
    pub fn prepare_topic(&self, key: IdempotencyKey, text: &str) -> Result<TopicChange, Error> {
        if text.trim().is_empty() || !utf16_within(text, 0..=64) {
            return Err(Error::InvalidInput("invalid chat topic"));
        }
        Ok(TopicChange(Announcement {
            session: self.session.clone(),
            key,
            body: AnnouncementBody::Topic { text: text.into() },
            needs_confirmation: false,
        }))
    }
    pub fn prepare_barrage(
        &self,
        key: IdempotencyKey,
        content: &str,
        color: Option<&str>,
    ) -> Result<SendBarrage, Error> {
        if content.trim().is_empty() || !utf16_within(content, 0..=4096) {
            return Err(Error::InvalidInput("invalid barrage input"));
        }
        if color.is_some_and(|s| {
            !s.strip_prefix('#')
                .is_some_and(|h| h.len() == 6 && h.bytes().all(|b| b.is_ascii_hexdigit()))
        }) {
            return Err(Error::InvalidInput("invalid barrage color"));
        }
        Ok(SendBarrage(Announcement {
            session: self.session.clone(),
            key,
            body: AnnouncementBody::Barrage {
                content: content.into(),
                color: color.map(str::to_owned),
            },
            needs_confirmation: false,
        }))
    }
}
impl Announcement {
    async fn submit<T: serde::de::DeserializeOwned>(
        &mut self,
        confirmed: bool,
    ) -> Result<AnnouncementOutcome<T>, Error> {
        if self.needs_confirmation != confirmed {
            return Err(Error::InvalidInput(
                "incorrect announcement confirmation state",
            ));
        }
        let (method, resource) = match &self.body {
            AnnouncementBody::Topic { .. } => (Method::PUT, "topic"),
            AnnouncementBody::Barrage { .. } => (Method::POST, "barrager"),
        };
        match self
            .session
            .api_write(method, &["chat", resource], &self.key, &self.body)
            .await
        {
            Ok(receipt) => {
                self.needs_confirmation = false;
                Ok(AnnouncementOutcome::Accepted(receipt))
            }
            Err(e) if e.status() == Some(409) && e.code() == Some("confirmation_required") => {
                self.needs_confirmation = true;
                Ok(AnnouncementOutcome::ConfirmationRequired(e))
            }
            Err(e) => Err(e),
        }
    }
}
impl TopicChange {
    pub async fn submit(&mut self) -> Result<AnnouncementOutcome<TopicReceipt>, Error> {
        self.0.submit(false).await
    }
    pub async fn confirm(&mut self) -> Result<AnnouncementOutcome<TopicReceipt>, Error> {
        self.0.submit(true).await
    }
}
impl SendBarrage {
    pub async fn submit(&mut self) -> Result<AnnouncementOutcome<BarrageReceipt>, Error> {
        self.0.submit(false).await
    }
    pub async fn confirm(&mut self) -> Result<AnnouncementOutcome<BarrageReceipt>, Error> {
        self.0.submit(true).await
    }
}
