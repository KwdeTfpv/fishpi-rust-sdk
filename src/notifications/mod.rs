mod commands;
mod inbox;
mod item;

use crate::Session;
pub use commands::NotificationChange;
pub use inbox::{CategoryCounts, NotificationPage, NotificationQuery, ReadStatus, UnreadCount};
pub use item::{Notification, NotificationComment, NotificationContent, NotificationParagraph};
use serde::{Deserialize, Serialize};

pub struct Notifications<'a>(pub(crate) &'a Session);

scoped!(Session, Notifications, notifications, self);

#[derive(Clone, Copy, Debug, Eq, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "kebab-case")]
pub enum NotificationCategory {
    Commented,
    Reply,
    At,
    Following,
    Point,
    Broadcast,
    SysAnnounce,
    Other,
}

impl NotificationCategory {
    fn wire(self) -> &'static str {
        match self {
            Self::Commented => "commented",
            Self::Reply => "reply",
            Self::At => "at",
            Self::Following => "following",
            Self::Point => "point",
            Self::Broadcast => "broadcast",
            Self::SysAnnounce => "sys-announce",
            Self::Other => "other",
        }
    }
}
