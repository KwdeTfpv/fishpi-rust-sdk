use super::{Notification, NotificationCategory, Notifications};
use crate::{
    Error,
    community::{Listing, PageRequest},
};
use serde::Deserialize;

#[derive(Clone, Copy, Debug, Eq, PartialEq, Default)]
pub enum ReadStatus {
    #[default]
    All,
    Read,
    Unread,
}

#[derive(Clone, Copy, Debug)]
pub struct NotificationQuery {
    pub category: Option<NotificationCategory>,
    pub status: ReadStatus,
    page: PageRequest,
}

impl Default for NotificationQuery {
    fn default() -> Self {
        Self {
            category: None,
            status: ReadStatus::All,
            page: PageRequest::default(),
        }
    }
}

impl NotificationQuery {
    pub fn with_page(mut self, page: u32, size: u8) -> Result<Self, Error> {
        self.page = PageRequest::new(page, size)?;
        Ok(self)
    }
}

pub type NotificationPage = Listing<Notification>;

#[derive(Clone, Debug, Deserialize)]
pub struct UnreadCount {
    pub total: u64,
    pub categories: CategoryCounts,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "kebab-case")]
pub struct CategoryCounts {
    pub commented: u64,
    pub reply: u64,
    pub at: u64,
    pub following: u64,
    pub point: u64,
    pub broadcast: u64,
    pub sys_announce: u64,
    pub other: u64,
}

impl Notifications<'_> {
    pub async fn list(&self, query: NotificationQuery) -> Result<NotificationPage, Error> {
        let status = match query.status {
            ReadStatus::All => "all",
            ReadStatus::Read => "read",
            ReadStatus::Unread => "unread",
        };
        let mut params: Vec<(&'static str, String)> = vec![
            (
                "type",
                query
                    .category
                    .map_or("all", NotificationCategory::wire)
                    .into(),
            ),
            ("status", status.into()),
        ];
        params.extend(query.page.query());
        self.0
            .api_get(&["me", "notifications"], &params)
            .await
    }

    pub async fn detail(&self, id: &str) -> Result<Notification, Error> {
        self.0.api_get(&["me", "notifications", id], &[]).await
    }

    pub async fn unread_count(&self) -> Result<UnreadCount, Error> {
        self.0
            .api_get(&["me", "notifications", "unread-count"], &[])
            .await
    }
}
