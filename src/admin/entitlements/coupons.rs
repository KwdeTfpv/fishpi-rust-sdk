use super::{Coupons, Created, Removed};
use crate::{Error, IdempotencyKey};
use crate::session::checked;
use reqwest::Method;
use serde::{Deserialize, Serialize};

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(try_from = "i32", into = "i32")]
pub struct Uses(i32);
impl Uses {
    pub const UNLIMITED: Self = Self(-1);
    pub fn remaining(self) -> Option<u32> {
        u32::try_from(self.0).ok()
    }
}
impl TryFrom<i32> for Uses {
    type Error = Error;
    fn try_from(n: i32) -> Result<Self, Error> {
        if (-1..=1_000_000).contains(&n) {
            Ok(Self(n))
        } else {
            Err(Error::InvalidInput("invalid coupon use count"))
        }
    }
}
impl From<Uses> for i32 {
    fn from(value: Uses) -> i32 {
        value.0
    }
}
#[derive(Clone, Copy, Debug, Deserialize, Serialize)]
#[serde(try_from = "u8", into = "u8")]
pub enum CouponType {
    Code0,
    Code1,
}
impl TryFrom<u8> for CouponType {
    type Error = Error;
    fn try_from(n: u8) -> Result<Self, Error> {
        match n {
            0 => Ok(Self::Code0),
            1 => Ok(Self::Code1),
            _ => Err(Error::InvalidInput("invalid coupon type")),
        }
    }
}
impl From<CouponType> for u8 {
    fn from(t: CouponType) -> u8 {
        match t {
            CouponType::Code0 => 0,
            CouponType::Code1 => 1,
        }
    }
}
#[derive(Clone, Debug, Deserialize)]
pub struct Coupon {
    #[serde(rename = "oId")]
    pub id: String,
    pub coupon_code: String,
    pub coupon_type: CouponType,
    pub discount: i64,
    pub times: Uses,
    #[serde(rename = "creater")]
    pub creator: String,
    #[serde(rename = "createdAt")]
    pub created_at: u64,
    #[serde(rename = "updatedAt")]
    pub updated_at: u64,
}
#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct NewCoupon<'a> {
    #[serde(skip_serializing_if = "Option::is_none")]
    pub coupon_code: Option<&'a str>,
    pub coupon_type: CouponType,
    pub discount: u32,
    pub times: Uses,
}
impl Coupons<'_> {
    pub async fn list(&self) -> Result<Vec<Coupon>, Error> {
        #[derive(Deserialize)]
        struct List {
            items: Vec<Coupon>,
        }
        Ok(self
            .0
            .api_get::<List>(&["admin", "coupons"], &[])
            .await?
            .items)
    }
    pub async fn create(
        &self,
        coupon: &NewCoupon<'_>,
        key: &IdempotencyKey,
    ) -> Result<Created, Error> {
        if !(1..=1_000_000).contains(&coupon.discount) {
            return Err(Error::InvalidInput("invalid coupon discount"));
        }
        self.0
            .api_write(Method::POST, &["admin", "coupons"], key, coupon)
            .await
    }
    pub async fn set_uses(&self, id: &str, times: Uses, key: &IdempotencyKey) -> Result<(), Error> {
        #[derive(Serialize)]
        struct Set {
            times: Uses,
        }
        #[derive(Deserialize)]
        #[serde(rename_all = "camelCase")]
        struct Receipt {
            o_id: String,
            times: Uses,
        }
        let result: Receipt = self
            .0
            .api_write(Method::PUT, &["admin", "coupons", id], key, &Set { times })
            .await?;
        checked(result, |r| r.times == times && r.o_id == id, "unexpected coupon use receipt")?;
        Ok(())
    }
    pub async fn remove(&self, id: &str, key: &IdempotencyKey) -> Result<(), Error> {
        self.0
            .api_write_bodyless::<Removed>(Method::DELETE, &["admin", "coupons", id], key)
            .await?
            .confirm(id)
    }
}
