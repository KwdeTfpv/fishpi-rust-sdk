mod authorization;
pub(crate) mod protocol;

pub use authorization::{AuthorizationOutcome, PendingAuthorization};
pub(crate) use authorization::validate_redirect;
