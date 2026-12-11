mod applicant;
mod applications;
mod decision;
mod material;

use crate::{Error, Session};
pub use applicant::{EnterpriseApplication, SubmissionReceipt};
pub use applications::{
    Application, ApplicationPage, ApplicationQuery, ApplicationStatus, ApplicationType,
    ReviewApplication,
};
pub use decision::{Decision, DecisionReceipt, PendingDecision};
pub use material::{MaterialOpen, PrivateImage};

pub struct IdentityApplications<'a>(&'a Session);
pub struct IdentityReview<'a>(&'a Session);

scoped!(Session, IdentityApplications, identity_applications, self);
scoped!(Session, IdentityReview, identity_review, self);

fn require_read(session: &Session) -> Result<(), Error> {
    if session
        .scopes()
        .split_ascii_whitespace()
        .any(|s| s == "profile.read")
    {
        Ok(())
    } else {
        Err(Error::InvalidInput("profile.read scope required"))
    }
}
fn require_write(session: &Session) -> Result<(), Error> {
    if session
        .scopes()
        .split_ascii_whitespace()
        .any(|s| s == "settings.write")
    {
        Ok(())
    } else {
        Err(Error::InvalidInput("settings.write scope required"))
    }
}
