use super::MyAppearance;
use crate::{Error, FishPi, IdempotencyKey, Session, resource::Reader};
use reqwest::Method;
use serde::{Deserialize, Serialize};

pub struct AppearanceShop<'a>(Reader<'a>);
scoped!(FishPi, AppearanceShop, appearance_shop, guest);
impl Session {
    pub fn appearance_shop(&self) -> AppearanceShop<'_> {
        AppearanceShop(Reader::Account(self))
    }
}

#[derive(Default, Clone, Copy, Debug)]
pub struct ShopOptions {
    pub include_vip_weekly: bool,
    pub include_red_packet_skins: bool,
}
#[derive(Clone, Copy, Debug, PartialEq, Eq, Deserialize)]
#[serde(rename_all = "camelCase")]
pub enum ProductKind {
    Bubble,
    Frame,
    Mount,
    RedPacket,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AppearanceProduct {
    pub id: String,
    pub kind: ProductKind,
    pub style_id: String,
    pub name: String,
    pub version: i64,
    pub price7: u64,
    pub price30: u64,
    pub enabled: bool,
    pub revision: i64,
    #[serde(default)]
    pub vip_included: bool,
}

impl AppearanceShop<'_> {
    pub async fn catalog(&self, options: ShopOptions) -> Result<Vec<AppearanceProduct>, Error> {
        #[derive(Deserialize)]
        struct Catalog {
            list: Vec<AppearanceProduct>,
        }
        let mut query = Vec::new();
        if options.include_vip_weekly {
            query.push(("includeVipWeekly", "1".into()));
        }
        if options.include_red_packet_skins {
            query.push(("includeRedPacketSkins", "1".into()));
        }
        let catalog: Catalog = self.0.get(&["appearance-shop"], &query).await?;
        Ok(catalog.list)
    }
}
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum RentalTerm {
    SevenDays,
    ThirtyDays,
}
#[derive(Clone, Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct RentalQuote {
    product_id: String,
    revision: i64,
    days: u8,
    #[serde(skip)]
    points: u64,
}
impl AppearanceProduct {
    pub fn quote(&self, term: RentalTerm) -> Result<RentalQuote, Error> {
        if !self.enabled || self.id.is_empty() || self.revision < 1 {
            return Err(Error::InvalidInput("product has no available quote"));
        }
        let (days, points) = match term {
            RentalTerm::SevenDays => (7, self.price7),
            RentalTerm::ThirtyDays => (30, self.price30),
        };
        if points == 0 {
            return Err(Error::InvalidInput("rental duration unavailable"));
        }
        Ok(RentalQuote {
            product_id: self.id.clone(),
            revision: self.revision,
            days,
            points,
        })
    }
}
impl RentalQuote {
    pub fn points(&self) -> u64 {
        self.points
    }
    pub fn product_id(&self) -> &str {
        &self.product_id
    }
    pub fn revision(&self) -> i64 {
        self.revision
    }
    pub fn days(&self) -> u8 {
        self.days
    }
}
#[derive(Clone)]
pub struct ConfirmedRental {
    session: Session,
    key: IdempotencyKey,
    quote: RentalQuote,
}
impl ConfirmedRental {
    pub async fn purchase(&self) -> Result<PurchaseReceipt, Error> {
        let receipt: PurchaseReceipt = self
            .session
            .api_write(
                Method::POST,
                &["me", "appearance-purchases"],
                &self.key,
                &self.quote,
            )
            .await?;
        if receipt.product_id != self.quote.product_id || receipt.paid_points != self.quote.points {
            return Err(Error::Protocol(
                "purchase receipt differs from confirmed quote; verify account inventory before another order",
            ));
        }
        Ok(receipt)
    }
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PurchaseReceipt {
    pub id: String,
    pub product_id: String,
    pub paid_points: u64,
    pub expires_at: i64,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Entitlement {
    pub product_id: String,
    pub expires_at: i64,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AppearanceInventory {
    pub list: Vec<Entitlement>,
    pub server_now: i64,
    pub balance: i64,
    pub mount_id: String,
}
impl AppearanceInventory {
    pub fn active_at_snapshot(&self, product_id: &str) -> bool {
        self.list
            .iter()
            .any(|item| item.product_id == product_id && item.expires_at > self.server_now)
    }
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MountReceipt {
    pub mount_id: String,
}

impl MyAppearance<'_> {
    pub async fn inventory(&self) -> Result<AppearanceInventory, Error> {
        self.0.api_get(&["me", "appearance-items"], &[]).await
    }
    pub fn confirm_rental(&self, quote: RentalQuote, key: IdempotencyKey) -> ConfirmedRental {
        ConfirmedRental {
            session: self.0.clone(),
            quote,
            key,
        }
    }
    pub async fn equip_mount(
        &self,
        key: &IdempotencyKey,
        product: &AppearanceProduct,
    ) -> Result<MountReceipt, Error> {
        if product.kind != ProductKind::Mount || product.id.is_empty() {
            return Err(Error::InvalidInput("mount product ID required"));
        }
        self.set_mount(key, &product.id).await
    }
    pub async fn remove_mount(&self, key: &IdempotencyKey) -> Result<MountReceipt, Error> {
        self.set_mount(key, "").await
    }
    async fn set_mount(
        &self,
        key: &IdempotencyKey,
        product_id: &str,
    ) -> Result<MountReceipt, Error> {
        self.0
            .api_write(
                Method::PUT,
                &["me", "appearance-mount"],
                key,
                &serde_json::json!({"productId":product_id}),
            )
            .await
    }
}
