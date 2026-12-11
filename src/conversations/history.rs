use super::{Conversations, Message, Peer, size_query, validate_id};
use crate::Error;
use serde::{Deserialize, Deserializer};

#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub enum HistoryCursor {
    #[default]
    Latest,
    Before(String),
    After(String),
}

impl HistoryCursor {
    pub fn advance(&self, page: &HistoryPage) -> Option<Self> {
        if !page.has_more {
            return None;
        }
        match self {
            Self::Latest | Self::Before(_) => page.next_before.clone().map(Self::Before),
            Self::After(_) => page.next_after.clone().map(Self::After),
        }
    }
}

fn optional_cursor<'de, D: Deserializer<'de>>(de: D) -> Result<Option<String>, D::Error> {
    let cursor = Option::<String>::deserialize(de)?.filter(|v| !v.is_empty());
    if let Some(value) = &cursor {
        validate_id(value).map_err(serde::de::Error::custom)?;
    }
    Ok(cursor)
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct HistoryPage {
    pub peer_id: String,
    pub peer: Peer,
    pub list: Vec<Message>,
    pub has_more: bool,
    #[serde(deserialize_with = "optional_cursor")]
    pub next_before: Option<String>,
    #[serde(deserialize_with = "optional_cursor")]
    pub next_after: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MessageDetail {
    pub peer_id: String,
    pub peer: Peer,
    pub message: Message,
}

impl Conversations<'_> {
    pub async fn history(
        &self,
        peer_id: &str,
        cursor: &HistoryCursor,
        size: Option<u8>,
    ) -> Result<HistoryPage, Error> {
        validate_id(peer_id)?;
        let mut query = size_query(size)?;
        let bound = match cursor {
            HistoryCursor::Latest => None,
            HistoryCursor::Before(id) => Some(("before", id)),
            HistoryCursor::After(id) => Some(("after", id)),
        };
        if let Some((name, id)) = bound {
            validate_id(id)?;
            query.push((name, id.clone()));
        }
        self.session
            .api_get(&["me", "conversations", peer_id, "messages"], &query)
            .await
    }

    pub async fn message(&self, message_id: &str) -> Result<MessageDetail, Error> {
        validate_id(message_id)?;
        self.session
            .api_get(&["me", "messages", message_id], &[])
            .await
    }
}
