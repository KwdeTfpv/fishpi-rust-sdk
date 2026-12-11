mod account;
mod display;
mod purchase;
mod styles;

pub use account::{Benefits, MembershipExpiration, MembershipLevel, MembershipStatus};
pub use display::{DisplayColor, DisplayConfig, DisplayReceipt, PendingDisplayChange, VipEffect};
pub use purchase::{ActivationReceipt, ActivationReview, PendingActivation};
pub use styles::{MemberStyle, StyleCache, StyleSnapshot};

use crate::{Error, Session};

pub struct Membership<'a>(&'a Session);

scoped!(Session, Membership, membership, self);

fn permit_cached_read(session: &Session, scope: &'static str) -> Result<(), Error> {
    if *session.watch_end().borrow() {
        return Err(Error::SessionExpired);
    }
    if !session
        .scopes()
        .split_ascii_whitespace()
        .any(|s| s == scope)
    {
        return Err(Error::MissingScope(scope));
    }
    Ok(())
}
