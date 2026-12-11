use super::{AccountPoints, Bag, Keyed};
use crate::{Error, IdempotencyKey};
use crate::session::checked;
use reqwest::Method;
use serde::{Deserialize, Serialize};

#[derive(Serialize)]
struct Name {
    #[serde(rename = "userName")]
    value: String,
}
impl Name {
    fn parse(name: &str) -> Result<Self, Error> {
        if !(1..=64).contains(&name.len())
            || !name.bytes().all(|c| c.is_ascii_alphanumeric() || c == b'-')
        {
            return Err(Error::InvalidInput(
                "expected 1 to 64 ASCII letters, digits or hyphens in user name",
            ));
        }
        Ok(Self { value: name.into() })
    }
}
pub struct PaidRename<'a> {
    request: Keyed<'a>,
    name: Name,
}
pub struct CardRename<'a> {
    request: Keyed<'a>,
    name: Name,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PaidNameReceipt {
    pub user_name: String,
    pub paid_points: u64,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct NameCardReceipt {
    pub item_code: String,
    pub user_name: String,
    pub bag: Bag,
}
impl<'a> AccountPoints<'a> {
    pub fn prepare_paid_rename(
        &self,
        key: IdempotencyKey,
        name: &str,
    ) -> Result<PaidRename<'a>, Error> {
        Ok(PaidRename {
            request: self.keyed(key),
            name: Name::parse(name)?,
        })
    }
    pub fn prepare_name_card(
        &self,
        key: IdempotencyKey,
        name: &str,
    ) -> Result<CardRename<'a>, Error> {
        Ok(CardRename {
            request: self.keyed(key),
            name: Name::parse(name.trim())?,
        })
    }
}
impl PaidRename<'_> {
    pub fn new_name(&self) -> &str {
        &self.name.value
    }
    pub async fn confirm_point_charge(&self) -> Result<PaidNameReceipt, Error> {
        let receipt: PaidNameReceipt = self
            .request
            .session
            .api_write(
                Method::PUT,
                &["me", "settings", "user-name"],
                &self.request.key,
                &self.name,
            )
            .await?;
        checked(
            receipt,
            |r| r.user_name == self.name.value,
            "unexpected user name in paid rename receipt",
        )
    }
}
impl CardRename<'_> {
    pub fn new_name(&self) -> &str {
        &self.name.value
    }
    pub async fn confirm_use_card(&self) -> Result<NameCardReceipt, Error> {
        let receipt: NameCardReceipt = self
            .request
            .post(&["me", "bag", "nameCard", "use"], &self.name)
            .await?;
        if receipt.item_code != "nameCard" || receipt.user_name != self.name.value {
            return Err(Error::Protocol("unexpected name card receipt"));
        }
        Ok(receipt)
    }
}
