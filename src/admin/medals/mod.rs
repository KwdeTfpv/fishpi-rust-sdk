mod definitions;
mod grants;
mod holdings;

pub use crate::medals::MedalId;
pub use definitions::*;
pub use grants::*;
pub use holdings::*;

use crate::{Error, Session};
use serde::{Deserialize, Serialize};

pub struct MedalManagement<'a>(&'a Session);

impl<'a> super::Administration<'a> {
    pub fn medal_management(&self) -> MedalManagement<'a> {
        MedalManagement(self.0)
    }
}

#[derive(Clone, Copy, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ReceiptHistory {
    pub legacy_receipt: Option<bool>,
    pub replayed: Option<bool>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct Targets<'a> {
    medal_id: &'a str,
    targets: &'a [&'a str],
}

impl<'a> Targets<'a> {
    fn new(medal_id: &'a str, targets: &'a [&'a str]) -> Result<Self, Error> {
        if medal_id.is_empty() || targets.is_empty() || targets.iter().any(|t| t.is_empty()) {
            return Err(Error::InvalidInput(
                "expected a medal ID and nonempty targets",
            ));
        }
        Ok(Self { medal_id, targets })
    }
}
