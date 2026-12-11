mod scan;
mod website;

pub use scan::{AppLoginScan, TargetAccount};
pub use website::WebsiteLoginRequest;

use crate::Error;
use serde::Deserialize;

#[derive(Clone, Copy, Debug, PartialEq, Eq, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum LoginState {
    Waiting,
    Claimed,
    AppConfirmed,
    WebApproved,
    Consumed,
    Denied,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct LoginStatus {
    pub state: LoginState,
    pub expires_at: u64,
}

impl LoginStatus {
    fn check_next(self, next: Self) -> Result<(), Error> {
        use LoginState::*;
        if self.expires_at != next.expires_at
            || !match self.state {
                Waiting => true,
                Claimed => next.state != Waiting,
                AppConfirmed => {
                    matches!(next.state, AppConfirmed | WebApproved | Consumed | Denied)
                }
                WebApproved => matches!(next.state, WebApproved | Consumed | Denied),
                Consumed | Denied => next.state == self.state,
            }
        {
            return Err(Error::Protocol("inconsistent app login status"));
        }
        Ok(())
    }
}

fn parse_payload(payload: &str) -> Option<&str> {
    let id = payload.strip_prefix("fishpi-login:v3:")?;
    (!id.is_empty()
        && id
            .bytes()
            .all(|b| b.is_ascii_alphanumeric() || matches!(b, b'-' | b'_')))
    .then_some(id)
}
