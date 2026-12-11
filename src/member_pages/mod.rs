mod articles;
mod badges;
mod professions;
mod social;

use crate::{Error, FishPi, Session, resource::Reader};
pub use articles::{MemberArticleFilter, MemberComment, WatchingSource};
pub use professions::*;
use serde::Deserialize;
use crate::validation::chars_within;

pub struct MemberPages<'a>(Reader<'a>);

scoped!(FishPi, MemberPages, member_pages, guest);
impl Session {
    pub fn member_pages(&self) -> MemberPages<'_> {
        MemberPages(Reader::Account(self))
    }
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PublicProfile {
    pub id: String,
    pub user_name: String,
    pub user_nickname: String,
    #[serde(rename = "userAvatarURL")]
    pub avatar_url: String,
    pub user_intro: String,
    #[serde(rename = "userURL")]
    pub homepage: String,
    pub user_role: String,
    pub user_role_id: String,
    pub card_bg: String,
    pub user_point: i64,
    pub online_minute: u64,
    pub user_latest_login_time: Option<i64>,
}

impl MemberPages<'_> {
    pub async fn profile(
        &self,
        name: &str,
        include_login_time: bool,
    ) -> Result<PublicProfile, Error> {
        if !chars_within(name, 0..=64) {
            return Err(Error::InvalidInput("user name exceeds 64 characters"));
        }
        let query = if include_login_time {
            vec![("includeLoginTime", "true".into())]
        } else {
            Vec::new()
        };
        let mut profile: PublicProfile = self.0.get(&["users", name], &query).await?;
        if !include_login_time {
            profile.user_latest_login_time = None;
        }
        Ok(profile)
    }
}
