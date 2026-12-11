use super::Channel;
use crate::{
    Error,
    chatroom::{ChatMessage, MessageId},
    community::PublicAuthor,
    reactions::ReactionState,
};
use serde::{Deserialize, de::DeserializeOwned};
use serde_json::Value;

#[derive(Clone, Debug)]
pub enum RealtimeEvent {
    NotificationsChanged,
    MessagesChanged,
    ArticleChanged { article_id: String },
    BreezemoonsChanged,
    Chat(ChatEvent),
}

#[derive(Clone, Debug)]
pub enum ChatEvent {
    Created(MessageChange),
    Updated(MessageChange),
    Deleted(MessageRevision),
    Reactions {
        target: MessageRevision,
        snapshot: ReactionUpdate,
    },
    TopicChanged {
        revision: String,
    },
    SyncRequired,
    Barrager(Barrager),
    Claimed(RedPacketClaim),
    Presence(PresenceChange),
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MessageRevision {
    pub message_id: MessageId,
    pub revision: String,
}

#[derive(Clone, Debug, Deserialize)]
pub struct MessageChange {
    #[serde(flatten)]
    pub target: MessageRevision,
    pub message: Option<Box<ChatMessage>>,
}

#[derive(Clone, Debug)]
pub enum ReactionUpdate {
    Snapshot(ReactionState),
    Fetch,
    Unavailable,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Barrager {
    pub id: String,
    pub created_at: i64,
    pub content: String,
    pub color: String,
    pub author: PublicAuthor,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Actor {
    pub id: String,
    pub user_name: String,
    pub user_nickname: String,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RedPacketClaim {
    pub id: String,
    pub created_at: i64,
    pub actor: Actor,
    pub sender: Actor,
    pub packet_id: String,
    pub got: u64,
    pub count: u64,
}

#[derive(Clone, Debug, Deserialize)]
pub struct Mount {
    pub id: String,
    pub version: u64,
}

#[derive(Clone, Copy, Debug, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum PresenceKind {
    Join,
    Leave,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PresenceChange {
    pub id: String,
    pub created_at: i64,
    pub actor: Actor,
    pub kind: PresenceKind,
    pub text: String,
    pub mount: Option<Mount>,
    #[serde(rename = "avatarURL")]
    pub avatar_url: Option<String>,
}

fn frame<T: DeserializeOwned>(data: Value) -> Result<T, Error> {
    serde_json::from_value(data).map_err(|_| Error::Protocol("invalid realtime event payload"))
}

pub(super) fn parse_event(
    channel: &Channel,
    kind: &str,
    data: Value,
) -> Result<Option<RealtimeEvent>, Error> {
    let mismatch = || Error::Protocol("event belongs to another subscription");
    if !data.is_object() {
        return Err(Error::Protocol("event payload must be an object"));
    }
    let event = match kind {
        "notifications.changed" if channel == &Channel::Notifications => {
            RealtimeEvent::NotificationsChanged
        }
        "messages.changed" if channel == &Channel::Messages => RealtimeEvent::MessagesChanged,
        "breezemoons.changed" if channel == &Channel::Breezemoons => {
            RealtimeEvent::BreezemoonsChanged
        }
        "article.changed" => {
            let Channel::Article(id) = channel else {
                return Err(mismatch());
            };
            if data.get("articleId").and_then(Value::as_str) != Some(id.as_str()) {
                return Err(mismatch());
            }
            RealtimeEvent::ArticleChanged {
                article_id: id.clone(),
            }
        }
        "notifications.changed" | "messages.changed" | "breezemoons.changed" => {
            return Err(mismatch());
        }
        "chat.message.created"
        | "chat.message.updated"
        | "chat.message.deleted"
        | "chat.message.reactions"
        | "chat.topic_changed"
        | "chat.sync_required"
        | "chat.barrager"
        | "chat.red_packet.claimed"
        | "chat.presence.changed" => {
            if channel != &Channel::Chat {
                return Err(mismatch());
            }
            RealtimeEvent::Chat(match kind {
                "chat.message.created" | "chat.message.updated" => {
                    let update: MessageChange = frame(data)?;
                    if update
                        .message
                        .as_ref()
                        .is_some_and(|m| m.id != update.target.message_id)
                    {
                        return Err(Error::Protocol("snapshot belongs to another message"));
                    }
                    if kind == "chat.message.created" {
                        ChatEvent::Created(update)
                    } else {
                        ChatEvent::Updated(update)
                    }
                }
                "chat.message.deleted" => ChatEvent::Deleted(frame(data)?),
                "chat.message.reactions" => {
                    #[derive(Deserialize)]
                    #[serde(rename_all = "camelCase")]
                    struct Change {
                        #[serde(flatten)]
                        target: MessageRevision,
                        reactions: Option<ReactionState>,
                        reactions_unavailable: Option<bool>,
                    }
                    let change: Change = frame(data)?;
                    let snapshot = match (change.reactions_unavailable, change.reactions) {
                        (Some(true), _) => ReactionUpdate::Unavailable,
                        (_, Some(s)) if s.target_id == change.target.message_id.as_str() => {
                            ReactionUpdate::Snapshot(s)
                        }
                        (_, Some(_)) => {
                            return Err(Error::Protocol(
                                "reaction snapshot belongs to another message",
                            ));
                        }
                        (_, None) => ReactionUpdate::Fetch,
                    };
                    ChatEvent::Reactions {
                        target: change.target,
                        snapshot,
                    }
                }
                "chat.topic_changed" => {
                    #[derive(Deserialize)]
                    struct Topic {
                        revision: String,
                    }
                    ChatEvent::TopicChanged {
                        revision: frame::<Topic>(data)?.revision,
                    }
                }
                "chat.sync_required" => ChatEvent::SyncRequired,
                "chat.barrager" => ChatEvent::Barrager(frame(data)?),
                "chat.red_packet.claimed" => ChatEvent::Claimed(frame(data)?),
                _ => ChatEvent::Presence(frame(data)?),
            })
        }
        _ => return Ok(None),
    };
    Ok(Some(event))
}
