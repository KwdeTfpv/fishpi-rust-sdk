pub mod domains;
pub mod invite_codes;
pub mod reserved_words;
pub mod roles;
pub mod tags;

use crate::admin::AdminPagination;
use serde::Deserialize;

#[derive(Clone, Debug, Deserialize)]
pub struct AdminPage<T> {
    pub items: Vec<T>,
    pub pagination: AdminPagination,
}
