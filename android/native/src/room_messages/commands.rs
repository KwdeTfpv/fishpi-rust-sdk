use super::*;
use crate::{accounts::ensure_active, streams::chat::reactions};
use fishpi_sdk::{
    chatroom::{
        AnnouncementOutcome, MessageDraft, PreparedMessage, SendBarrage, SendOutcome, TopicChange,
    },
    reactions::CurrentInteraction,
};
use std::{
    collections::HashMap,
    sync::{Arc, LazyLock, Mutex},
};

enum Prepared {
    Message(PreparedMessage),
    Topic(TopicChange),
    Barrage(SendBarrage),
}
type Slot = Arc<tokio::sync::Mutex<Prepared>>;
static PENDING: LazyLock<Mutex<HashMap<(i64, String), Slot>>> = LazyLock::new(Default::default);
pub(crate) fn release_owner(handle: i64) {
    PENDING
        .lock()
        .unwrap_or_else(|p| p.into_inner())
        .retain(|(h, _), _| *h != handle);
}
fn insert(h: i64, b: &Value, op: Prepared) -> NativeResult<Value> {
    let mut map = PENDING.lock().unwrap_or_else(|p| p.into_inner());
    ensure_active(h)?;
    let k = (h, field(b, "key")?.to_owned());
    if map.contains_key(&k) || map.keys().filter(|(owner, _)| *owner == h).count() >= 16 {
        return Err(NativeError::invalid("未决操作已存在或过多"));
    }
    map.insert(k, Arc::new(tokio::sync::Mutex::new(op)));
    Ok(json!({}))
}
pub(super) async fn prepare_message(s: Session, h: i64, b: Value) -> NativeResult<Value> {
    let draft = MessageDraft {
        content: field(&b, "content")?.to_owned(),
        reply_to_message_id: b["replyTo"].as_str().map(MessageId::new).transpose()?,
        client: b["client"].as_str().map(str::to_owned),
    };
    insert(
        h,
        &b,
        Prepared::Message(s.chatroom().prepare_message(key(&b)?, draft)?),
    )
}
pub(super) async fn prepare_topic(s: Session, h: i64, b: Value) -> NativeResult<Value> {
    insert(
        h,
        &b,
        Prepared::Topic(s.chatroom().prepare_topic(key(&b)?, field(&b, "text")?)?),
    )
}
pub(super) async fn prepare_barrage(s: Session, h: i64, b: Value) -> NativeResult<Value> {
    insert(
        h,
        &b,
        Prepared::Barrage(s.chatroom().prepare_barrage(
            key(&b)?,
            field(&b, "content")?,
            b["color"].as_str(),
        )?),
    )
}
fn confirmation(reason: fishpi_sdk::Error) -> Value {
    let message = match reason {
        fishpi_sdk::Error::Api { message, .. } => message,
        _ => String::new(),
    };
    json!({"confirmation":true,"message":message})
}
pub(super) async fn submit(_: Session, h: i64, b: Value) -> NativeResult<Value> {
    let k = (h, field(&b, "key")?.to_owned());
    let slot = PENDING
        .lock()
        .unwrap_or_else(|p| p.into_inner())
        .get(&k)
        .cloned()
        .ok_or_else(|| NativeError::invalid("未决操作已失效"))?;
    let mut op = slot
        .try_lock()
        .map_err(|_| NativeError::invalid("操作正在进行"))?;
    let confirm = b["confirm"]
        .as_bool()
        .ok_or_else(|| NativeError::invalid("缺少确认状态"))?;
    let receipt = match &mut *op {
        Prepared::Message(m) => match if confirm {
            m.confirm().await
        } else {
            m.send().await
        }? {
            SendOutcome::Sent(r) => json!({"id":r.id,"createdAt":r.created_at}),
            SendOutcome::ConfirmationRequired(reason) => return Ok(confirmation(reason)),
        },
        Prepared::Topic(t) => match if confirm {
            t.confirm().await
        } else {
            t.submit().await
        }? {
            AnnouncementOutcome::Accepted(r) => {
                json!({"cost":r.cost,"revision":r.revision,"text":r.text})
            }
            AnnouncementOutcome::ConfirmationRequired(reason) => return Ok(confirmation(reason)),
        },
        Prepared::Barrage(m) => match if confirm {
            m.confirm().await
        } else {
            m.submit().await
        }? {
            AnnouncementOutcome::Accepted(r) => {
                json!({"id":r.id,"createdAt":r.created_at,"cost":r.cost,"unit":r.unit})
            }
            AnnouncementOutcome::ConfirmationRequired(reason) => return Ok(confirmation(reason)),
        },
    };
    PENDING.lock().unwrap_or_else(|p| p.into_inner()).remove(&k);
    Ok(receipt)
}
pub(super) fn discard(h: i64, b: Value) -> NativeResult<Value> {
    let k = (h, field(&b, "key")?.to_owned());
    let mut map = PENDING.lock().unwrap_or_else(|p| p.into_inner());
    if map.get(&k).is_some_and(|slot| slot.try_lock().is_err()) {
        return Err(NativeError::invalid("操作正在进行"));
    }
    map.remove(&k);
    Ok(json!({}))
}
pub(super) async fn withdraw(s: Session, _: i64, b: Value) -> NativeResult<Value> {
    let r = s.chatroom().withdraw(&id(&b)?, &key(&b)?).await?;
    Ok(json!({"id":r.id,"removed":r.removed,"cost":r.cost}))
}
pub(super) async fn reaction(s: Session, _: i64, b: Value) -> NativeResult<Value> {
    let id = id(&b)?;
    let key = key(&b)?;
    let room = s.chatroom();
    let r = match b["value"].as_str() {
        Some(v) => room.set_reaction(&id, v, &key).await?,
        None => room.clear_reaction(&id, &key).await?,
    };
    Ok(match r.interaction {
        CurrentInteraction::Visible(v) => reactions(&v),
        CurrentInteraction::NotVisible => json!({"unavailable":true}),
        CurrentInteraction::NotReported => reactions(&r.original),
    })
}
