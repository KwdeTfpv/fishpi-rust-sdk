use super::AdminPage;
use crate::{Error, IdempotencyKey, Session, admin::Administration};
use crate::session::checked;
use reqwest::Method;
use serde::{Deserialize, Serialize};

pub struct InviteCodes<'a>(&'a Session);
scoped!(Administration<'a>, InviteCodes, invite_codes, self.0);

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize)]
#[serde(transparent)]
pub struct InviteCodeStatus(u8);
impl InviteCodeStatus {
    pub fn new(code: u8) -> Result<Self, Error> {
        if code > 2 {
            return Err(Error::InvalidInput("invite code status must be 0, 1, or 2"));
        }
        Ok(Self(code))
    }
    pub fn code(self) -> u8 {
        self.0
    }
}

#[derive(Clone, Debug, Default)]
pub struct InviteCodeFilter<'a> {
    pub status: Option<InviteCodeStatus>,
    pub keyword: Option<&'a str>,
}

#[derive(Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct InviteCode {
    #[serde(rename = "oId")]
    pub id: String,
    pub code: String,
    pub memo: Option<String>,
    pub status: i64,
    pub status_label: String,
    pub generator_id: Option<String>,
    pub generator_name: Option<String>,
    pub user_id: Option<String>,
    pub user_name: Option<String>,
    pub time: i64,
    pub use_time: Option<i64>,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct GeneratedBatch {
    pub quantity: u64,
    pub memo: Option<String>,
    pub generated_at: i64,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct UpdatedInviteCode {
    #[serde(rename = "oId")]
    pub id: String,
    pub status: i64,
    pub status_label: String,
    pub memo: Option<String>,
}

impl InviteCodes<'_> {
    pub async fn list(&self, filter: InviteCodeFilter<'_>) -> Result<AdminPage<InviteCode>, Error> {
        let mut query = Vec::new();
        if let Some(status) = filter.status {
            query.push(("status", status.code().to_string()));
        }
        if let Some(keyword) = filter.keyword {
            query.push(("keyword", keyword.to_owned()));
        }
        self.0.api_get(&["admin", "invitecodes"], &query).await
    }

    pub async fn generate(
        &self,
        quantity: u8,
        memo: Option<&str>,
        key: &IdempotencyKey,
    ) -> Result<GeneratedBatch, Error> {
        #[derive(Serialize)]
        struct Batch<'a> {
            quantity: u8,
            #[serde(skip_serializing_if = "Option::is_none")]
            memo: Option<&'a str>,
        }
        if !(1..=100).contains(&quantity) {
            return Err(Error::InvalidInput(
                "invite code quantity must be within 1..=100",
            ));
        }
        self.0
            .api_write(
                Method::POST,
                &["admin", "invitecodes", "generate"],
                key,
                &Batch { quantity, memo },
            )
            .await
    }

    pub async fn update(
        &self,
        id: &str,
        status: InviteCodeStatus,
        memo: Option<&str>,
        key: &IdempotencyKey,
    ) -> Result<UpdatedInviteCode, Error> {
        #[derive(Serialize)]
        struct Update<'a> {
            status: InviteCodeStatus,
            #[serde(skip_serializing_if = "Option::is_none")]
            memo: Option<&'a str>,
        }
        let receipt: UpdatedInviteCode = self
            .0
            .api_write(
                Method::PUT,
                &["admin", "invitecodes", id],
                key,
                &Update { status, memo },
            )
            .await?;
        checked(
            receipt,
            |r| r.id == id && r.status == i64::from(status.code()),
            "unexpected invite code update receipt",
        )
    }
}
