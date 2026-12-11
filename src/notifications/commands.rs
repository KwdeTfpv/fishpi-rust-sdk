use super::{NotificationCategory, Notifications};
use crate::{Error, IdempotencyKey};
use reqwest::Method;
use serde::{Deserialize, Serialize};

#[derive(Clone, Copy, Debug, Deserialize)]
pub struct NotificationChange {
    pub changed: u64,
}

#[derive(Serialize)]
struct Selection {
    #[serde(rename = "type")]
    category: NotificationCategory,
}

impl Notifications<'_> {
    pub async fn mark_read(
        &self,
        id: &str,
        key: &IdempotencyKey,
    ) -> Result<NotificationChange, Error> {
        self.0
            .api_write_bodyless(Method::POST, &["me", "notifications", id, "read"], key)
            .await
    }

    pub async fn mark_many_read(
        &self,
        category: Option<NotificationCategory>,
        key: &IdempotencyKey,
    ) -> Result<NotificationChange, Error> {
        let body = category.map(|category| Selection { category });
        self.0
            .api_command(
                Method::POST,
                &["me", "notifications", "read"],
                &[],
                Some(key),
                body.as_ref(),
            )
            .await
    }

    pub async fn delete(
        &self,
        id: &str,
        key: &IdempotencyKey,
    ) -> Result<NotificationChange, Error> {
        self.0
            .api_write_bodyless(Method::DELETE, &["me", "notifications", id], key)
            .await
    }

    pub async fn delete_category(
        &self,
        category: NotificationCategory,
        key: &IdempotencyKey,
    ) -> Result<NotificationChange, Error> {
        self.0
            .api_write(
                Method::DELETE,
                &["me", "notifications"],
                key,
                &Selection { category },
            )
            .await
    }
}
