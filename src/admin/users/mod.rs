mod changes;
use super::{
    Administration,
    audit::{Operation, page_query},
};
use crate::{Error, Pagination, Session};
use crate::session::checked;
pub use changes::*;
use serde::Deserialize;
use std::num::NonZeroU32;
use crate::validation::utf16_within;

pub struct ManagedUsers<'a>(&'a Session);
scoped!(Administration<'a>, ManagedUsers, users, self.0);
#[derive(Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct UserSummary {
    pub o_id: String,
    pub user_no: String,
    pub user_name: String,
    pub user_nickname: String,
    pub user_email: Option<String>,
    pub user_phone_masked: Option<String>,
    #[serde(rename = "userAvatarURL")]
    pub user_avatar_url: Option<String>,
    pub user_role: String,
    pub role_name: String,
    #[serde(rename = "userLatestLoginIP")]
    pub user_latest_login_ip: Option<String>,
    pub user_status: i32,
    pub user_point: i64,
    pub user_used_point: i64,
    pub user_latest_login_time: Option<i64>,
    pub created_at: i64,
    pub has_mfa: bool,
    pub is_self: bool,
}
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RoleOption {
    pub o_id: String,
    pub role_name: String,
}
#[derive(Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct UserPage {
    pub list: Vec<UserSummary>,
    pub pagination: Pagination,
    pub role_options: Vec<RoleOption>,
}
#[derive(Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Profile {
    #[serde(flatten)]
    pub summary: UserSummary,
    #[serde(rename = "userURL")]
    pub user_url: Option<String>,
    pub user_intro: Option<String>,
    pub user_tags: Option<String>,
    pub user_article_count: u64,
    pub user_comment_count: u64,
    pub user_tag_count: u64,
    pub user_comment_status: i32,
    pub user_point_status: i32,
    pub user_follower_status: i32,
    pub user_following_user_status: i32,
    pub user_online_flag: bool,
}
#[derive(Clone, Debug, Deserialize)]
pub struct BagItem {
    pub name: String,
    pub count: i64,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DisplayMedal {
    pub id: String,
    pub name: String,
    pub description: String,
    pub attr: String,
    pub data: String,
    pub expire_date: Option<String>,
    #[serde(rename = "type")]
    pub kind: String,
    pub enabled: bool,
    pub order: i64,
}
#[derive(Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Detail {
    pub user: Profile,
    pub recent_operations: Vec<Operation>,
    pub role_options: Vec<RoleOption>,
    pub bag_items: Vec<BagItem>,
    pub medals: Vec<DisplayMedal>,
}
#[derive(Clone, Copy, Debug)]
#[repr(u8)]
pub enum StatusFilter {
    Normal = 0,
    Banned = 1,
    Unverified = 2,
    LoginExpired = 3,
    PermanentlyDeactivated = 4,
}
#[derive(Default)]
pub struct UserFilter<'a> {
    pub keyword: Option<&'a str>,
    pub role_id: Option<&'a str>,
    pub status: Option<StatusFilter>,
}
impl ManagedUsers<'_> {
    pub async fn list(
        &self,
        page: NonZeroU32,
        size: u8,
        filter: UserFilter<'_>,
    ) -> Result<UserPage, Error> {
        let mut q = page_query(page, size)?;
        if let Some(k) = filter.keyword {
            if !utf16_within(k, 0..=64) {
                return Err(Error::InvalidInput(
                    "user search keyword exceeds 64 characters",
                ));
            }
            q.push(("keyword", k.into()))
        }
        if let Some(role) = filter.role_id {
            q.push(("roleId", role.into()))
        }
        if let Some(s) = filter.status {
            q.push(("status", (s as u8).to_string()))
        }
        self.0.api_get(&["admin", "users"], &q).await
    }
    pub async fn detail(&self, id: &str) -> Result<Detail, Error> {
        let d: Detail = self.0.api_get(&["admin", "users", id], &[]).await?;
        checked(d, |d| d.user.summary.o_id == id, "unexpected managed user")
    }
}
