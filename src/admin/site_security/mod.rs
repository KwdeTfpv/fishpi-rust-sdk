mod monitor;
use super::{
    Administration,
    tasks::{Submission, submit},
};
use crate::{Error, IdempotencyKey, Session};
pub use monitor::*;
use serde::{Deserialize, Serialize};
use std::{net::IpAddr, num::NonZeroU64};

pub struct SiteSecurity<'a>(&'a Session);
scoped!(Administration<'a>, SiteSecurity, site_security, self.0);
#[derive(Clone, Debug, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Switches {
    pub firewall_enabled: bool,
    pub verification_enabled: bool,
    pub first_visit_captcha_enabled: bool,
    pub threshold: NonZeroU64,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RuntimeSwitches {
    #[serde(flatten)]
    pub switches: Switches,
    pub runtime_mode: Option<String>,
    pub editable: Option<bool>,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct FirewallSummary {
    #[serde(flatten)]
    pub switches: Switches,
    pub default_threshold: u64,
}
#[derive(Clone, Copy, Debug, Serialize)]
#[serde(rename_all = "lowercase")]
pub enum AddressAction {
    Ban,
    Unban,
}
impl SiteSecurity<'_> {
    pub async fn firewall_summary(&self) -> Result<FirewallSummary, Error> {
        self.0.api_get(&["admin", "ips"], &[]).await
    }
    pub async fn change_addresses(
        &self,
        action: AddressAction,
        addresses: &[IpAddr],
        key: &IdempotencyKey,
    ) -> Result<Submission, Error> {
        if !(1..=500).contains(&addresses.len()) {
            return Err(Error::InvalidInput("expected 1 to 500 IP addresses"));
        }
        #[derive(Serialize)]
        #[serde(rename_all = "camelCase")]
        struct Change<'a> {
            action: AddressAction,
            ip_list: &'a [IpAddr],
        }
        submit(
            self.0,
            &["admin", "ips"],
            key,
            Some(&Change {
                action,
                ip_list: addresses,
            }),
        )
        .await
    }
    pub async fn update_temporary_switches(
        &self,
        switches: &Switches,
        key: &IdempotencyKey,
    ) -> Result<Submission, Error> {
        submit(
            self.0,
            &["admin", "security", "switches"],
            key,
            Some(switches),
        )
        .await
    }
}
