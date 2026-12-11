use super::{AccountPoints, Empty, Keyed, PlatformDate};
use crate::{Error, IdempotencyKey};
use serde::Deserialize;

#[derive(Clone, Debug, Deserialize)]
pub struct Bag {
    pub list: Vec<BagItem>,
}
#[derive(Clone, Debug, Deserialize)]
pub struct BagItem {
    pub code: String,
    pub count: u64,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Deserialize)]
pub enum CheckinCard {
    #[serde(rename = "checkin1day")]
    OneDay,
    #[serde(rename = "checkin2days")]
    TwoDays,
}
impl CheckinCard {
    pub fn code(self) -> &'static str {
        match self {
            Self::OneDay => "checkin1day",
            Self::TwoDays => "checkin2days",
        }
    }
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ExtensionReceipt {
    pub item_code: CheckinCard,
    pub remaining_days: u32,
    pub bag: Bag,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PatchReceipt {
    pub item_code: String,
    pub streak: u32,
    pub streak_start: PlatformDate,
    pub streak_end: PlatformDate,
    pub longest_streak: u32,
    pub bag: Bag,
}

#[must_use = "确认后消耗一张所选免签卡"]
pub struct PendingCardExtension<'a> {
    request: Keyed<'a>,
    card: CheckinCard,
}
#[must_use = "确认后消耗一张补签卡"]
pub struct PendingStreakPatch<'a>(Keyed<'a>);

impl<'a> AccountPoints<'a> {
    pub async fn bag(&self) -> Result<Bag, Error> {
        self.0.api_get(&["me", "bag"], &[]).await
    }
    pub fn prepare_card_extension(
        &self,
        card: CheckinCard,
        key: IdempotencyKey,
    ) -> PendingCardExtension<'a> {
        PendingCardExtension {
            request: self.keyed(key),
            card,
        }
    }
    pub fn prepare_streak_patch(&self, key: IdempotencyKey) -> PendingStreakPatch<'a> {
        PendingStreakPatch(self.keyed(key))
    }
}
impl PendingCardExtension<'_> {
    pub fn card(&self) -> CheckinCard {
        self.card
    }
    pub async fn confirm(&self) -> Result<ExtensionReceipt, Error> {
        self.request
            .post(&["me", "bag", self.card.code(), "use"], &Empty {})
            .await
    }
}
impl PendingStreakPatch<'_> {
    pub async fn confirm(&self) -> Result<PatchReceipt, Error> {
        self.0
            .post(&["me", "bag", "patchCheckinCard", "use"], &Empty {})
            .await
    }
}
