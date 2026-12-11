use super::{AccountPoints, Keyed};
use crate::{Error, IdempotencyKey};
use serde::{Deserialize, Serialize};

#[derive(Clone, Copy, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CheckinStatus {
    pub checked_in: bool,
    pub liveness: f64,
    pub threshold: u32,
    pub streak: u32,
}

#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub struct PlatformDate(u32);
impl PlatformDate {
    pub fn new(yyyymmdd: u32) -> Result<Self, Error> {
        let year = yyyymmdd / 10000;
        let month = yyyymmdd / 100 % 100;
        let day = yyyymmdd % 100;
        let max_day = match month {
            1 | 3 | 5 | 7 | 8 | 10 | 12 => 31,
            4 | 6 | 9 | 11 => 30,
            2 if year % 4 == 0 && (year % 100 != 0 || year % 400 == 0) => 29,
            2 => 28,
            _ => 0,
        };
        if !(1000..=9999).contains(&year) || day == 0 || day > max_day {
            return Err(Error::InvalidInput("日期须为有效的八位 YYYYMMDD"));
        }
        Ok(Self(yyyymmdd))
    }
    pub fn yyyymmdd(self) -> u32 {
        self.0
    }
}
impl<'de> Deserialize<'de> for PlatformDate {
    fn deserialize<D: serde::Deserializer<'de>>(d: D) -> Result<Self, D::Error> {
        #[derive(Deserialize)]
        #[serde(untagged)]
        enum Wire {
            Number(u32),
            Text(String),
        }
        let value = match Wire::deserialize(d)? {
            Wire::Number(n) => n,
            Wire::Text(s) if s.len() == 8 && s.bytes().all(|b| b.is_ascii_digit()) => {
                s.parse().map_err(serde::de::Error::custom)?
            }
            Wire::Text(_) => return Err(serde::de::Error::custom("无效的平台日期")),
        };
        Self::new(value).map_err(serde::de::Error::custom)
    }
}

#[derive(Clone, Copy, Debug, Deserialize)]
pub struct YesterdayReward {
    pub date: PlatformDate,
    pub amount: u64,
    pub claimed: bool,
    pub claimable: bool,
}
#[derive(Clone, Copy, Debug, Deserialize)]
pub struct RewardReceipt {
    pub date: PlatformDate,
    pub amount: u64,
    pub claimed: bool,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct ClaimBody {
    #[serde(skip_serializing_if = "Option::is_none")]
    expected_date: Option<String>,
}
#[must_use = "奖励仅在提交领取后发放"]
pub struct RewardClaim<'a> {
    request: Keyed<'a>,
    body: ClaimBody,
}
impl<'a> AccountPoints<'a> {
    pub async fn checkin_status(&self) -> Result<CheckinStatus, Error> {
        self.0.api_get(&["me", "checkin"], &[]).await
    }
    pub async fn yesterday_reward(&self) -> Result<YesterdayReward, Error> {
        self.0
            .api_get(&["me", "activity", "yesterday-reward"], &[])
            .await
    }
    pub fn prepare_reward_claim(
        &self,
        expected_date: Option<PlatformDate>,
        key: IdempotencyKey,
    ) -> RewardClaim<'a> {
        RewardClaim {
            request: self.keyed(key),
            body: ClaimBody {
                expected_date: expected_date.map(|d| d.yyyymmdd().to_string()),
            },
        }
    }
}
impl RewardClaim<'_> {
    pub async fn claim(&self) -> Result<RewardReceipt, Error> {
        self.request
            .post(&["me", "activity", "yesterday-reward"], &self.body)
            .await
    }
}
