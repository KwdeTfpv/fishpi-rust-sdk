use super::{AccountPoints, Empty, Keyed};
use crate::{Error, IdempotencyKey};
use reqwest::Method;
use serde::{Deserialize, Serialize};

pub struct InvitationCode(String);
impl InvitationCode {
    pub fn new(input: &str) -> Result<Self, Error> {
        let code = input.trim();
        if code.len() != 16 || !code.bytes().all(|b| b.is_ascii_alphanumeric()) {
            return Err(Error::InvalidInput("邀请码须为 16 位字母或数字"));
        }
        Ok(Self(code.to_owned()))
    }
    pub fn expose(&self) -> &str {
        &self.0
    }
}
impl<'de> Deserialize<'de> for InvitationCode {
    fn deserialize<D: serde::Deserializer<'de>>(d: D) -> Result<Self, D::Error> {
        Self::new(&String::deserialize(d)?).map_err(serde::de::Error::custom)
    }
}
#[derive(Deserialize, Debug, Clone, Copy, Eq, PartialEq)]
#[serde(rename_all = "lowercase")]
pub enum InvitationStatus {
    Unused,
    Used,
    Stopped,
}
#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct InvitationReceipt {
    pub code: InvitationCode,
    pub expires_at: i64,
    pub paid_points: u64,
}

#[must_use = "确认购买后扣除 100 积分"]
pub struct InvitationPurchase<'a>(Keyed<'a>);
impl<'a> AccountPoints<'a> {
    pub async fn invitation_status(
        &self,
        code: &InvitationCode,
    ) -> Result<InvitationStatus, Error> {
        #[derive(Serialize)]
        struct Body<'a> {
            code: &'a str,
        }
        #[derive(Deserialize)]
        struct Status {
            status: InvitationStatus,
        }
        let response: Status = self
            .0
            .api_command(
                Method::POST,
                &["invitation-codes", "status"],
                &[],
                None,
                Some(&Body {
                    code: code.expose(),
                }),
            )
            .await?;
        Ok(response.status)
    }
    pub fn prepare_invitation_purchase(&self, key: IdempotencyKey) -> InvitationPurchase<'a> {
        InvitationPurchase(self.keyed(key))
    }
}
impl InvitationPurchase<'_> {
    pub fn cost_points(&self) -> u64 {
        100
    }
    pub async fn confirm(&self) -> Result<InvitationReceipt, Error> {
        self.0.post(&["me", "invitation-codes"], &Empty {}).await
    }
}
