use super::NotificationCategory;
use crate::community::{ArticleSummary, PublicAuthor};
use serde::Deserialize;

#[derive(Clone, Debug, Deserialize)]
#[serde(from = "WireNotification")]
pub struct Notification {
    pub id: String,
    pub notification_type: i64,
    pub category: NotificationCategory,
    pub title: String,
    pub has_read: bool,
    pub created_at: i64,
    pub description: String,
    pub description_html: String,
    pub content: Option<NotificationContent>,
}

#[derive(Clone, Debug, Default, Deserialize)]
pub struct NotificationContent {
    pub url: Option<String>,
    pub article: Option<ArticleSummary>,
    pub comment: Option<NotificationComment>,
    pub actor: Option<PublicAuthor>,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct NotificationComment {
    pub id: String,
    pub article_id: String,
    pub parent_id: Option<String>,
    pub content: String,
    pub content_html: String,
    pub content_visible: bool,
    pub created_at: i64,
    pub anonymous: bool,
    pub author: Option<PublicAuthor>,
    #[serde(rename = "type")]
    pub comment_type: Option<i64>,
    pub paragraph: Option<NotificationParagraph>,
    pub permalink: Option<String>,
}

#[derive(Clone, Debug, Deserialize)]
pub struct NotificationParagraph {
    pub id: String,
    pub kind: String,
    pub index: i64,
    pub snapshot: Option<String>,
    pub state: String,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct WireNotification {
    id: String,
    #[serde(rename = "type")]
    notification_type: i64,
    category: NotificationCategory,
    title: String,
    has_read: bool,
    created_at: i64,
    description: String,
    description_html: String,
    content_available: bool,
    #[serde(flatten)]
    related: NotificationContent,
}

impl From<WireNotification> for Notification {
    fn from(wire: WireNotification) -> Self {
        let mut related = wire.related;
        related.url = related.url.filter(|url| !url.is_empty());
        Self {
            id: wire.id,
            notification_type: wire.notification_type,
            category: wire.category,
            title: wire.title,
            has_read: wire.has_read,
            created_at: wire.created_at,
            description: wire.description,
            description_html: wire.description_html,
            content: wire.content_available.then_some(related),
        }
    }
}
