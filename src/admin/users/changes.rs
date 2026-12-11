use super::{Detail, ManagedUsers};
use crate::{Error, IdempotencyKey};
use reqwest::Method;
use crate::validation::{has_control_or_whitespace, is_http_url, utf16_within};
use serde::{Deserialize, Serialize};

#[derive(Default, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct UserEdit<'a> {
    #[serde(skip_serializing_if = "Option::is_none")]
    pub user_nickname: Option<&'a str>,
    #[serde(rename = "userURL", skip_serializing_if = "Option::is_none")]
    pub user_url: Option<&'a str>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub user_intro: Option<&'a str>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub user_tags: Option<&'a str>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub user_email: Option<&'a str>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub user_role: Option<&'a str>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub user_status: Option<u8>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub user_comment_status: Option<u8>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub user_point_status: Option<u8>,
}
impl UserEdit<'_> {
    fn validate(&self) -> Result<(), Error> {
        let strings = [
            (self.user_nickname, 32),
            (self.user_intro, 255),
            (self.user_tags, 255),
            (self.user_url, 255),
            (self.user_email, 128),
            (self.user_role, 64),
        ];
        if strings.iter().all(|(s, _)| s.is_none())
            && [
                self.user_status,
                self.user_comment_status,
                self.user_point_status,
            ]
            .iter()
            .all(Option::is_none)
        {
            return Err(Error::InvalidInput("choose at least one user field"));
        }
        if strings
            .iter()
            .any(|(s, max)| s.is_some_and(|s| !utf16_within(s, 0..=*max)))
            || self.user_role == Some("")
        {
            return Err(Error::InvalidInput(
                "managed user field outside allowed length",
            ));
        }
        if self.user_status.is_some_and(|s| s > 3)
            || [self.user_comment_status, self.user_point_status]
                .iter()
                .any(|s| s.is_some_and(|s| s > 1))
        {
            return Err(Error::InvalidInput("invalid editable user status"));
        }
        if self.user_url.is_some_and(|s| !s.is_empty() && !is_http_url(s)) {
            return Err(Error::InvalidInput("expected a web URL or empty string"));
        }
        if let Some(s) = self.user_email
            && (!s
                .split_once('@')
                .is_some_and(|(l, r)| !l.is_empty() && !r.is_empty() && !r.contains('@'))
                || has_control_or_whitespace(s))
        {
            return Err(Error::InvalidInput("invalid managed email address"));
        }
        Ok(())
    }
}
#[derive(Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Updated {
    pub user_id: String,
    pub replayed: bool,
    pub detail: Detail,
    pub updated_fields: Vec<String>,
    pub updated_at: u64,
}
#[derive(Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Deactivated {
    pub user_id: String,
    pub replayed: bool,
    pub detail: Detail,
    pub user_status: i32,
    pub user_name: String,
    pub deactivated_at: u64,
}
#[derive(Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MfaRemoved {
    pub user_id: String,
    pub replayed: bool,
    pub detail: Detail,
    pub has_mfa: bool,
    pub updated_at: u64,
}
#[derive(Serialize)]
struct Empty {}
fn matches_target(id: &str, result: &str, d: &Detail) -> Result<(), Error> {
    if id == result && result == d.user.summary.o_id {
        Ok(())
    } else {
        Err(Error::Protocol("unexpected user in administration receipt"))
    }
}
impl ManagedUsers<'_> {
    pub async fn edit(
        &self,
        id: &str,
        change: &UserEdit<'_>,
        key: &IdempotencyKey,
    ) -> Result<Updated, Error> {
        change.validate()?;
        let r: Updated = self
            .0
            .api_write(Method::PUT, &["admin", "users", id], key, change)
            .await?;
        matches_target(id, &r.user_id, &r.detail)?;
        Ok(r)
    }
    pub async fn permanently_deactivate(
        &self,
        id: &str,
        key: &IdempotencyKey,
    ) -> Result<Deactivated, Error> {
        let r: Deactivated = self
            .0
            .api_write(Method::POST, &["admin", "users", id, "deactivate"], key, &Empty {})
            .await?;
        matches_target(id, &r.user_id, &r.detail)?;
        if r.user_status != 4 {
            return Err(Error::Protocol("unexpected deactivation receipt"));
        }
        Ok(r)
    }
    pub async fn remove_mfa(&self, id: &str, key: &IdempotencyKey) -> Result<MfaRemoved, Error> {
        let r: MfaRemoved = self
            .0
            .api_write(Method::POST, &["admin", "users", id, "remove-mfa"], key, &Empty {})
            .await?;
        matches_target(id, &r.user_id, &r.detail)?;
        if r.has_mfa {
            return Err(Error::Protocol("MFA removal was not acknowledged"));
        }
        Ok(r)
    }
}
