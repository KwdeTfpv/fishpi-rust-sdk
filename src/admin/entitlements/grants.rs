use super::{BenefitsDocument, MemberAccounts};
use crate::{Error, IdempotencyKey, admin::AdminPagination};
use crate::session::checked;
use reqwest::Method;
use serde::{Deserialize, Serialize};

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MemberInstance {
    pub o_id: String,
    pub user_id: String,
    pub user_name: String,
    pub lv_code: String,
    pub state: i64,
    pub expires_at: u64,
    pub config_json: String,
}
#[derive(Clone, Debug, Deserialize)]
pub struct Instances {
    pub items: Vec<MemberInstance>,
    pub pagination: AdminPagination,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Activation {
    pub o_id: String,
    pub user_id: String,
    pub lv_code: String,
    pub price: i64,
    pub duration_type: String,
    pub duration_value: i64,
    pub coupon_code: String,
    pub config_json: String,
    pub created_at: u64,
    pub updated_at: u64,
}
#[derive(Clone, Debug, Deserialize)]
pub struct InitialGrant {
    pub membership: MemberInstance,
    pub activation: Activation,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct GrantReceipt {
    pub user_id: String,
    pub user_name: String,
    pub membership: Option<InitialGrant>,
    pub legacy_receipt: Option<bool>,
    pub replayed: Option<bool>,
}
#[derive(Clone, Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Grant<'a> {
    pub target: &'a str,
    #[serde(rename = "levelOId")]
    pub level_id: &'a str,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub config_json: Option<&'a BenefitsDocument>,
}
#[derive(Clone, Copy, Debug, Serialize)]
#[serde(into = "u8")]
pub enum MemberState {
    Code0,
    Code1,
}
impl From<MemberState> for u8 {
    fn from(state: MemberState) -> Self {
        match state {
            MemberState::Code0 => 0,
            MemberState::Code1 => 1,
        }
    }
}
#[derive(Default, Clone, Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Change<'a> {
    #[serde(skip_serializing_if = "Option::is_none")]
    pub lv_code: Option<&'a str>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub state: Option<MemberState>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub expires_at: Option<u64>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub config_json: Option<&'a BenefitsDocument>,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Extension {
    pub user_id: String,
    pub days: u32,
    pub old_expires_at: u64,
    pub new_expires_at: u64,
    pub membership: MemberInstance,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Refund {
    pub user_id: String,
    pub refund_points: u64,
    pub remaining_days: u64,
    pub total_days: u64,
    pub paid_points: u64,
    pub membership: MemberInstance,
}

impl MemberAccounts<'_> {
    pub async fn default_page(&self) -> Result<Instances, Error> {
        self.0.api_get(&["admin", "vip", "users"], &[]).await
    }
    pub async fn grant_with_initial_benefits(
        &self,
        grant: &Grant<'_>,
        key: &IdempotencyKey,
    ) -> Result<GrantReceipt, Error> {
        if grant.target.is_empty() || grant.level_id.is_empty() {
            return Err(Error::InvalidInput(
                "member grant requires target and level",
            ));
        }
        let result: GrantReceipt = self
            .0
            .api_write(
                Method::POST,
                &["admin", "vip", "users"],
                key,
                grant,
            )
            .await?;
        match result.membership.as_ref() {
            Some(grant)
                if grant.membership.user_id == result.user_id
                    && grant.activation.user_id == result.user_id =>
            {
                ()
            }
            None if result.legacy_receipt == Some(true) && result.replayed == Some(true) => (),
            _ => return Err(Error::Protocol("unexpected initial membership grant")),
        }
        Ok(result)
    }
    pub async fn update(
        &self,
        id: &str,
        change: &Change<'_>,
        key: &IdempotencyKey,
    ) -> Result<MemberInstance, Error> {
        #[derive(Deserialize)]
        #[serde(rename_all = "camelCase")]
        struct Receipt {
            user_id: String,
            membership: MemberInstance,
        }
        if change.expires_at.is_some_and(|n| n > i64::MAX as u64) {
            return Err(Error::InvalidInput("expiration out of range"));
        }
        let r: Receipt = self
            .0
            .api_write(
                Method::PUT,
                &["admin", "vip", "users", id],
                key,
                change,
            )
            .await?;
        checked(
            r,
            |x: &Receipt| x.user_id == id && x.membership.user_id == id,
            "unexpected member update receipt",
        )
        .map(|x| x.membership)
    }
    pub async fn extend_days(
        &self,
        id: &str,
        days: u32,
        key: &IdempotencyKey,
    ) -> Result<Extension, Error> {
        if !(1..=3650).contains(&days) {
            return Err(Error::InvalidInput("extension must be 1 to 3650 days"));
        }
        #[derive(Serialize)]
        struct Days {
            days: u32,
        }
        #[derive(Deserialize)]
        #[serde(rename_all = "camelCase")]
        struct Receipt {
            user_id: String,
            days: u32,
            membership: Extension,
        }
        let r: Receipt = self
            .0
            .api_write(
                Method::POST,
                &["admin", "vip", "users", id, "extend"],
                key,
                &Days { days },
            )
            .await?;
        if r.days != days
            || r.membership.days != days
            || r.user_id != id
            || r.membership.user_id != id
            || r.membership.membership.user_id != id
        {
            return Err(Error::Protocol("unexpected member extension receipt"));
        }
        Ok(r.membership)
    }
    pub async fn deactivate_and_refund(
        &self,
        id: &str,
        key: &IdempotencyKey,
    ) -> Result<Refund, Error> {
        #[derive(Deserialize)]
        #[serde(rename_all = "camelCase")]
        struct Receipt {
            user_id: String,
            refund: Refund,
        }
        let r: Receipt = self
            .0
            .api_write_bodyless(Method::POST, &["admin", "vip", "users", id, "refund"], key)
            .await?;
        if r.user_id != id || r.refund.user_id != id || r.refund.membership.user_id != id {
            return Err(Error::Protocol("unexpected member refund receipt"));
        }
        Ok(r.refund)
    }
}
