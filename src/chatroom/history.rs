use super::{ChatMessage, Chatroom, MessageId};
use crate::{Error, community::size_param};
use serde::{Deserialize, Deserializer};

#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub enum HistoryCursor {
    #[default]
    Latest,
    Before(MessageId),
    After(MessageId),
}

impl HistoryCursor {
    pub fn advance(&self, page: &HistoryPage) -> Self {
        match self {
            Self::Latest | Self::Before(_) => page.next_before.clone().map(Self::Before),
            Self::After(_) => page.next_after.clone().map(Self::After),
        }
        .unwrap_or_else(|| self.clone())
    }
}

fn optional_cursor<'de, D: Deserializer<'de>>(de: D) -> Result<Option<MessageId>, D::Error> {
    Option::<String>::deserialize(de)?
        .filter(|id| !id.is_empty())
        .map(MessageId::try_from)
        .transpose()
        .map_err(serde::de::Error::custom)
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct HistoryPage {
    pub list: Vec<ChatMessage>,
    pub has_more: bool,
    #[serde(default, deserialize_with = "optional_cursor")]
    pub next_before: Option<MessageId>,
    #[serde(default, deserialize_with = "optional_cursor")]
    pub next_after: Option<MessageId>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MessageContext {
    pub anchor_id: MessageId,
    pub list: Vec<ChatMessage>,
    pub has_more_before: bool,
    pub has_more_after: bool,
    pub next_before: MessageId,
    pub next_after: MessageId,
}

impl Chatroom<'_> {
    pub async fn history(
        &self,
        cursor: &HistoryCursor,
        size: Option<u8>,
    ) -> Result<HistoryPage, Error> {
        let mut query = Vec::new();
        if let Some(size) = size {
            if !(1..=50).contains(&size) {
                return Err(Error::InvalidInput("chat history size must be 1–50"));
            }
            query.push(size_param(size));
        }
        match cursor {
            HistoryCursor::Latest => (),
            HistoryCursor::Before(id) => query.push(("before", id.as_str().to_owned())),
            HistoryCursor::After(id) => query.push(("after", id.as_str().to_owned())),
        }
        self.session.api_get(&["chat", "messages"], &query).await
    }

    pub async fn message(&self, id: &MessageId) -> Result<ChatMessage, Error> {
        self.session
            .api_get(&["chat", "messages", id.as_str()], &[])
            .await
    }

    pub async fn context(
        &self,
        id: &MessageId,
        radius: Option<u8>,
    ) -> Result<MessageContext, Error> {
        if radius.is_some_and(|r| !(1..=25).contains(&r)) {
            return Err(Error::InvalidInput("chat context radius must be 1–25"));
        }
        let query: Vec<_> = radius
            .map(|r| ("radius", r.to_string()))
            .into_iter()
            .collect();
        self.session
            .api_get(&["chat", "messages", id.as_str(), "context"], &query)
            .await
    }
}
