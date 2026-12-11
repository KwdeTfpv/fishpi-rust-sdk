use super::Chatroom;
use crate::{Error, Pagination, community::PageRequest};
use serde::Deserialize;

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct OnlineUser {
    pub id: String,
    pub user_name: String,
    #[serde(rename = "userAvatarURL")]
    pub user_avatar_url: String,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct OnlineUsers {
    pub list: Vec<OnlineUser>,
    pub pagination: Pagination,
    pub has_more: bool,
    pub nodes_sampled_at: i64,
    pub nodes_complete: bool,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MutedUser {
    pub id: String,
    pub user_name: String,
    pub user_nickname: Option<String>,
    #[serde(rename = "userAvatarURL")]
    pub user_avatar_url: Option<String>,
    pub expires_at: i64,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Mutes {
    pub list: Vec<MutedUser>,
    pub pagination: Pagination,
    pub has_more: bool,
}
impl Chatroom<'_> {
    pub async fn online_users(&self, page: PageRequest) -> Result<OnlineUsers, Error> {
        self.session
            .api_get(&["chat", "online-users"], &page.query())
            .await
    }
    pub async fn mutes(&self, page: PageRequest) -> Result<Mutes, Error> {
        self.session
            .api_get(&["chat", "mutes"], &page.query())
            .await
    }
}
