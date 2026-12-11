use super::{Membership, MembershipLevel, MembershipStatus};
use crate::{
    Error, IdempotencyKey, Session,
    community::{Listing, PageRequest},
    points::{Bag, LedgerEntry},
};
use reqwest::Method;
use serde::{Deserialize, Serialize};
use crate::validation::{is_ascii_digits, utf16_within};

#[must_use = "确认档位、积分标价与用券选择后才执行开通"]
pub struct PendingActivation<'a> {
    session: &'a Session,
    key: IdempotencyKey,
    level: MembershipLevel,
    coupon: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ActivationReceipt {
    pub id: String,
    pub level_code: String,
    pub paid_points: u64,
    pub expires_at: u64,
}

pub struct ActivationReview {
    pub membership: Result<MembershipStatus, Error>,
    pub bag: Result<Bag, Error>,
    pub ledger: Result<Listing<LedgerEntry>, Error>,
}

impl<'a> Membership<'a> {
    pub fn prepare_activation(
        &self,
        level: &MembershipLevel,
        coupon_code: Option<&str>,
        key: IdempotencyKey,
    ) -> Result<PendingActivation<'a>, Error> {
        if !(1..=19).contains(&level.id.len()) || !is_ascii_digits(&level.id) {
            return Err(Error::InvalidInput("levelId must contain 1 to 19 digits"));
        }
        let coupon = coupon_code
            .map(|c| c.trim_matches(|ch: char| ch.is_ascii_whitespace()))
            .filter(|c| !c.is_empty());
        if coupon.is_some_and(|c| !utf16_within(c, 8..=32)) {
            return Err(Error::InvalidInput(
                "couponCode must contain 8 to 32 UTF-16 units",
            ));
        }
        Ok(PendingActivation {
            session: self.0,
            key,
            level: level.clone(),
            coupon: coupon.map(str::to_owned),
        })
    }
    pub async fn review_activation(&self, page: PageRequest) -> ActivationReview {
        ActivationReview {
            membership: self.current().await,
            bag: self.0.points().bag().await,
            ledger: self.0.points().ledger(page).await,
        }
    }
}

impl PendingActivation<'_> {
    pub fn selected_level(&self) -> &MembershipLevel {
        &self.level
    }
    pub fn coupon_code(&self) -> Option<&str> {
        self.coupon.as_deref()
    }
    pub fn key(&self) -> &IdempotencyKey {
        &self.key
    }
    pub async fn confirm(&self) -> Result<ActivationReceipt, Error> {
        #[derive(Serialize)]
        #[serde(rename_all = "camelCase")]
        struct Body<'a> {
            level_id: &'a str,
            #[serde(skip_serializing_if = "Option::is_none")]
            coupon_code: Option<&'a str>,
        }
        self.session
            .api_write(
                Method::POST,
                &["me", "membership"],
                &self.key,
                &Body {
                    level_id: &self.level.id,
                    coupon_code: self.coupon_code(),
                },
            )
            .await
    }
}
