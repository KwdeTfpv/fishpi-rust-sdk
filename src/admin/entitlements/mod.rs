pub mod coupons;
pub mod grants;
pub mod levels;

use super::Administration;
use crate::{Error, Session};
use serde::{Deserialize, Serialize, Serializer};
use serde_json::{Map, Value};

pub struct Coupons<'a>(&'a Session);
pub struct Plans<'a>(&'a Session);
pub struct MemberAccounts<'a>(&'a Session);
scoped!(Administration<'a>, Coupons, coupons, self.0);
scoped!(Administration<'a>, Plans, membership_plans, self.0);
scoped!(Administration<'a>, MemberAccounts, member_accounts, self.0);

#[derive(Clone, Debug, Deserialize)]
#[serde(try_from = "String")]
pub struct BenefitsDocument(String);
impl TryFrom<String> for BenefitsDocument {
    type Error = Error;
    fn try_from(text: String) -> Result<Self, Error> {
        serde_json::from_str::<Map<String, Value>>(&text)
            .map_err(|_| Error::InvalidInput("expected a JSON object for membership benefits"))?;
        Ok(Self(text))
    }
}
impl BenefitsDocument {
    pub fn as_text(&self) -> &str {
        &self.0
    }
}
impl Serialize for BenefitsDocument {
    fn serialize<S: Serializer>(&self, serializer: S) -> Result<S::Ok, S::Error> {
        serializer.serialize_str(&self.0)
    }
}
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Created {
    pub o_id: String,
    pub legacy_receipt: Option<bool>,
    pub replayed: Option<bool>,
}
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
struct Removed {
    o_id: String,
    removed: bool,
}
impl Removed {
    fn confirm(self, id: &str) -> Result<(), Error> {
        if self.o_id == id && self.removed {
            Ok(())
        } else {
            Err(Error::Protocol("unexpected removal receipt"))
        }
    }
}
