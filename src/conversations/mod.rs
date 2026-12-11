mod history;
mod messages;
mod unread;

pub use history::{HistoryCursor, HistoryPage, MessageDetail};
pub use messages::{Message, PreparedMessage, SendReceipt, WithdrawalReceipt};
pub use unread::ReadReceipt;

use crate::{
    Error, Session,
    community::{Listing, page_param, size_param},
};
use crate::validation::is_ascii_digits;
use serde::Deserialize;

pub const FILE_TRANSFER_PEER_ID: &str = "1000000000086";

pub struct Conversations<'a> {
    session: &'a Session,
}

impl Session {
    pub fn conversations(&self) -> Conversations<'_> {
        Conversations { session: self }
    }
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Peer {
    pub id: String,
    pub user_name: String,
    pub user_nickname: String,
    #[serde(rename = "userAvatarURL")]
    pub user_avatar_url: String,
    pub available: bool,
    pub builtin: bool,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Conversation {
    pub peer_id: String,
    pub peer: Peer,
    pub last_message: Message,
    pub unread_count: u64,
}

pub type ConversationPage = Listing<Conversation>;

fn validate_id(id: &str) -> Result<(), Error> {
    if id.is_empty()
        || id.len() > 19
        || id.starts_with('0')
        || !is_ascii_digits(id)
    {
        return Err(Error::InvalidInput(
            "ID must be a positive decimal string of at most 19 digits without leading zeroes",
        ));
    }
    Ok(())
}

fn size_query(size: Option<u8>) -> Result<Vec<(&'static str, String)>, Error> {
    if size.is_some_and(|s| !(1..=50).contains(&s)) {
        return Err(Error::InvalidInput(
            "private conversation page size must be 1–50",
        ));
    }
    Ok(size.map(size_param).into_iter().collect())
}

impl Conversations<'_> {
    pub async fn list(
        &self,
        page: Option<u64>,
        size: Option<u8>,
    ) -> Result<ConversationPage, Error> {
        let mut query = size_query(size)?;
        if let Some(p) = page {
            if p == 0 {
                return Err(Error::InvalidInput("page must be positive"));
            }
            query.push(page_param(p));
        }
        self.session.api_get(&["me", "conversations"], &query).await
    }

    pub async fn conversation(&self, peer_id: &str) -> Result<Conversation, Error> {
        validate_id(peer_id)?;
        self.session
            .api_get(&["me", "conversations", peer_id], &[])
            .await
    }
}
