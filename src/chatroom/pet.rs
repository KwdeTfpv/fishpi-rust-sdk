use super::{Chatroom, MessageAuthor, MessageId};
use crate::Error;
use serde::Deserialize;

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PetSnapshot {
    pub name: String,
    pub state: String,
    pub level: Option<u8>,
    pub species_id: Option<String>,
    pub pet_id: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MessagePet {
    pub name: String,
    pub state: String,
    pub user: MessageAuthor,
    pub id: Option<String>,
    pub pet_id: Option<String>,
    pub species_id: Option<String>,
    pub level: Option<u8>,
    pub experience: Option<u64>,
    pub learning: Option<Vec<PetProgress>>,
    pub career: Option<Vec<PetProgress>>,
    pub archived: Option<bool>,
}

#[derive(Debug, Clone, Deserialize)]
pub struct PetProgress {
    pub id: String,
    pub name: String,
    pub level: u32,
}

impl Chatroom<'_> {
    pub async fn message_pet(&self, id: &MessageId) -> Result<MessagePet, Error> {
        self.session
            .api_get(&["chat", "messages", id.as_str(), "pet"], &[])
            .await
    }
}
