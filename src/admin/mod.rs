pub mod accounts;
pub mod audit;
pub mod bubbles;
pub mod console;
pub mod content;
pub mod entitlements;
pub mod medals;
pub mod oauth_clients;
pub mod professions;
pub mod publication;
pub mod site_options;
pub mod site_security;
pub mod tasks;
pub mod taxonomy;
pub mod users;

use crate::Session;

#[derive(Clone, Copy, Debug, serde::Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AdminPagination {
    pub page: u64,
    pub page_size: u64,
    pub total: u64,
    pub total_pages: u64,
}

pub struct Administration<'a>(&'a Session);

scoped!(Session, Administration, administration, self);
