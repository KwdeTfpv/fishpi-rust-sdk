use crate::{Error, Session};
use serde::{Deserialize, Serialize};

#[derive(Clone, Debug, Deserialize, Serialize)]
#[serde(untagged)]
pub enum MemberNumber {
    Text(String),
    Number(u64),
}

pub struct AccountProfile<'a>(&'a Session);

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Profile {
    pub id: String,
    pub user_name: String,
    #[serde(default)]
    pub user_nickname: String,
    #[serde(rename = "userAvatarURL")]
    pub avatar_url: Option<String>,
    pub user_intro: Option<String>,
    #[serde(rename = "userURL")]
    pub homepage: Option<String>,
    pub user_point: Option<i64>,
    pub user_guide_step: Option<i64>,
    pub user_role: Option<String>,
    pub user_role_id: Option<String>,
    pub user_no: Option<MemberNumber>,
    pub user_app_role: Option<i64>,
    pub user_city: Option<String>,
    pub user_online_flag: Option<bool>,
    pub online_minute: Option<u64>,
    pub user_latest_login_time: Option<i64>,
    #[serde(default)]
    pub is_admin: bool,
    #[serde(default)]
    pub capabilities: Capabilities,
}

#[derive(Clone, Debug, Default, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct Capabilities {
    pub can_access_admin: bool,
    pub chat_revoke_others: bool,
    pub view_article_history: bool,
    pub view_comment_history: bool,
}

scoped!(Session, AccountProfile, profile, self);

impl AccountProfile<'_> {
    pub async fn current(&self) -> Result<Profile, Error> {
        self.0.api_get(&["me"], &[]).await
    }
}
