use super::PageRequest;
use crate::{Error, Pagination, Session};
use serde::Deserialize;

#[derive(Clone, Debug, Deserialize)]
pub struct PublicActivity {
    pub id: String,
    pub time: String,
    pub category: String,
}
#[derive(Clone, Debug, Deserialize)]
pub struct ActivityLog {
    pub list: Vec<PublicActivity>,
    #[serde(flatten)]
    pub pagination: Pagination,
}
impl Session {
    pub async fn public_activity(&self, page: PageRequest) -> Result<ActivityLog, Error> {
        self.api_get(&["logs"], &page.query()).await
    }
}
