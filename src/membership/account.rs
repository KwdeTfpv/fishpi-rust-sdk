use super::Membership;
use crate::{
    Error,
    community::{Listing, PageRequest},
};
use serde::Deserialize;
use std::num::NonZeroU64;

#[derive(Debug, Clone, Default, Eq, PartialEq, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Benefits {
    pub bold: Option<bool>,
    pub underline: Option<bool>,
    pub color: Option<String>,
    pub auto_checkin: Option<bool>,
    pub checkin_card: Option<u64>,
    pub metal: Option<bool>,
    pub joint_vip: Option<bool>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MembershipLevel {
    pub id: String,
    pub code: String,
    pub name: String,
    pub price: u64,
    pub duration_type: String,
    pub duration_value: u64,
    pub benefits: Benefits,
}

#[derive(Debug, Clone, Copy, Eq, PartialEq)]
pub enum MembershipExpiration {
    Permanent,
    AtMillis(NonZeroU64),
}

#[derive(Debug, Clone, Eq, PartialEq)]
pub enum MembershipStatus {
    Inactive,
    Active {
        level_code: String,
        expiration: MembershipExpiration,
        config: Benefits,
    },
}

impl Membership<'_> {
    pub async fn levels(&self, page: PageRequest) -> Result<Listing<MembershipLevel>, Error> {
        self.0
            .api_get(&["membership", "levels"], &page.query())
            .await
    }
    pub async fn current(&self) -> Result<MembershipStatus, Error> {
        #[derive(Deserialize)]
        #[serde(rename_all = "camelCase")]
        struct State {
            active: bool,
            level_code: String,
            expires_at: u64,
            config: Benefits,
        }
        let state: State = self.0.api_get(&["me", "membership"], &[]).await?;
        if !state.active {
            if !state.level_code.is_empty()
                || state.expires_at != 0
                || state.config != Benefits::default()
            {
                return Err(Error::Protocol("invalid inactive membership"));
            }
            return Ok(MembershipStatus::Inactive);
        }
        if state.level_code.is_empty() {
            return Err(Error::Protocol("missing active membership level"));
        }
        Ok(MembershipStatus::Active {
            level_code: state.level_code,
            expiration: NonZeroU64::new(state.expires_at).map_or(
                MembershipExpiration::Permanent,
                MembershipExpiration::AtMillis,
            ),
            config: state.config,
        })
    }
}
