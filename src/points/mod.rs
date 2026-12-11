mod cards;
mod checkin;
mod donation;
mod invitations;
mod ledger;
mod rename;
mod transfer;
pub use rename::{CardRename, NameCardReceipt, PaidNameReceipt, PaidRename};

pub use cards::{
    Bag, BagItem, CheckinCard, ExtensionReceipt, PatchReceipt, PendingCardExtension,
    PendingStreakPatch,
};
pub use checkin::{CheckinStatus, PlatformDate, RewardClaim, RewardReceipt, YesterdayReward};
pub use invitations::{InvitationCode, InvitationPurchase, InvitationReceipt, InvitationStatus};
pub use ledger::{LedgerEntry, LedgerSummary, PointDirection};
pub use transfer::{PendingTransfer, TransferReceipt, TransferRecipient};

use crate::{Error, IdempotencyKey, Session};
use reqwest::Method;
use serde::{Serialize, de::DeserializeOwned};

pub struct AccountPoints<'a>(&'a Session);

scoped!(Session, AccountPoints, points, self);

struct Keyed<'a> {
    session: &'a Session,
    key: IdempotencyKey,
}

impl<'a> AccountPoints<'a> {
    fn keyed(&self, key: IdempotencyKey) -> Keyed<'a> {
        Keyed {
            session: self.0,
            key,
        }
    }
}

impl Keyed<'_> {
    async fn post<R: DeserializeOwned>(
        &self,
        path: &[&str],
        body: &impl Serialize,
    ) -> Result<R, Error> {
        self.session
            .api_write(Method::POST, path, &self.key, body)
            .await
    }
}

#[derive(Serialize)]
struct Empty {}
