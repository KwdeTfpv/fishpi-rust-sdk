use fishpi_sdk::conversations::{Conversation, Message, Peer};
use serde_json::{Value, json};

pub(super) fn peer(value: Peer) -> Value {
    json!({"id":value.id, "userName":value.user_name, "nickname":value.user_nickname,
        "avatar":value.user_avatar_url, "available":value.available, "builtin":value.builtin})
}

pub(super) fn message(value: Message) -> Value {
    json!({"id":value.id, "fromId":value.from_id, "toId":value.to_id, "fromMe":value.from_me,
        "sentAt":value.sent_at, "content":value.content, "preview":value.preview, "available":value.available})
}

pub(crate) fn conversation(value: Conversation) -> Value {
    json!({"peerId":value.peer_id, "peer":peer(value.peer), "last":message(value.last_message), "unread":value.unread_count})
}
