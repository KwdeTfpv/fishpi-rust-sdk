use crate::accounts::{NativeError, NativeResult};
use fishpi_sdk::{
    IdempotencyKey, Pagination, Session,
    conversations::{HistoryCursor, Message, Peer, WithdrawalReceipt},
};
use serde_json::{Value, json};
use std::{
    sync::atomic::{AtomicU64, Ordering},
    time::{SystemTime, UNIX_EPOCH},
};

const PRIVATE_MESSAGE_LIMIT: usize = 10240;
const USER_NAME_LIMIT: usize = 64;
const SESSION_PAGE_SIZE: u8 = 20;
const HISTORY_PAGE_SIZE: u8 = 50;

static KEY_SEQUENCE: AtomicU64 = AtomicU64::new(0);

pub(crate) async fn call(
    s: &Session,
    method: &str,
    args: &Value,
) -> Option<Result<Value, NativeError>> {
    Some(match method {
        "getPrivateChatSessions" => sessions(s, args).await,
        "getPrivateChatHistory" => history(s, args).await,
        "sendPrivateChatMessage" => send(s, args).await,
        "revokePrivateChatMessage" => revoke(s, args).await,
        "markPrivateChatRead" => mark_read(s, args).await,
        "markAllNoticesRead" => mark_all_notices(s).await,
        _ => return None,
    })
}

fn new_key() -> NativeResult<IdempotencyKey> {
    let nanos = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map_err(|_| NativeError::internal())?
        .as_nanos();
    let value = format!(
        "plugin-{nanos:x}-{:x}",
        KEY_SEQUENCE.fetch_add(1, Ordering::Relaxed)
    );
    IdempotencyKey::new(&value).map_err(NativeError::from)
}

fn valid_id(value: &str) -> bool {
    !value.is_empty()
        && value.len() <= 19
        && !value.starts_with('0')
        && value.bytes().all(|byte| byte.is_ascii_digit())
}

fn requested_text<'a>(
    args: &'a Value,
    keys: &[&str],
    missing: &'static str,
) -> NativeResult<&'a str> {
    for key in keys {
        if let Some(value) = args.get(*key) {
            let text = value
                .as_str()
                .ok_or_else(|| NativeError::invalid("参数类型无效"))?;
            if text.trim().is_empty() {
                return Err(NativeError::invalid(missing));
            }
            return Ok(text);
        }
    }
    Err(NativeError::invalid(missing))
}

fn requested_peer(args: &Value) -> NativeResult<String> {
    for key in ["peer", "username"] {
        if let Some(value) = args.get(key) {
            return match value {
                Value::String(text) if !text.trim().is_empty() => Ok(text.trim().to_owned()),
                Value::Number(number) if number.as_u64().is_some() => Ok(number.to_string()),
                _ => Err(NativeError::invalid("私信对象无效")),
            };
        }
    }
    Err(NativeError::invalid("未提供私信对象"))
}

fn requested_id(
    args: &Value,
    keys: &[&str],
    missing: &'static str,
) -> NativeResult<String> {
    for key in keys {
        if let Some(value) = args.get(*key) {
            return match value {
                Value::String(text) if !text.is_empty() => Ok(text.clone()),
                Value::Number(number) if number.as_u64().is_some() => Ok(number.to_string()),
                _ => Err(NativeError::invalid("编号格式无效")),
            };
        }
    }
    Err(NativeError::invalid(missing))
}

fn optional_id(args: &Value, keys: &[&str]) -> NativeResult<Option<String>> {
    for key in keys {
        if let Some(value) = args.get(*key) {
            if value.is_null() {
                return Ok(None);
            }
            return match value {
                Value::String(text) if !text.is_empty() => Ok(Some(text.clone())),
                Value::Number(number) if number.as_u64().is_some() => {
                    Ok(Some(number.to_string()))
                }
                _ => Err(NativeError::invalid("编号格式无效")),
            };
        }
    }
    Ok(None)
}

fn requested_number(args: &Value, key: &str) -> NativeResult<Option<u64>> {
    match args.get(key) {
        None | Some(Value::Null) => Ok(None),
        Some(value) => value
            .as_u64()
            .or_else(|| value.as_str().and_then(|text| text.parse::<u64>().ok()))
            .map(Some)
            .ok_or_else(|| NativeError::invalid("数值参数无效")),
    }
}

fn requested_page(args: &Value, default: u64, maximum: u64) -> NativeResult<u64> {
    match requested_number(args, "page")? {
        None => Ok(default),
        Some(value) if (1..=maximum).contains(&value) => Ok(value),
        Some(_) => Err(NativeError::invalid("页码超出范围")),
    }
}

fn first_page_only(args: &Value, message: &'static str) -> NativeResult<()> {
    match requested_number(args, "page")? {
        None | Some(1) => Ok(()),
        Some(_) => Err(NativeError::invalid(message)),
    }
}

fn page_view(pagination: &Pagination) -> Value {
    json!({
        "page": pagination.p,
        "size": pagination.size,
        "total": pagination.total,
        "pageCount": pagination.page_count,
        "hasMore": pagination.p < pagination.page_count
    })
}

fn peer_view(peer: &Peer) -> Value {
    json!({
        "id": peer.id,
        "userName": peer.user_name,
        "userNickname": peer.user_nickname,
        "nickname": peer.user_nickname,
        "avatar": peer.user_avatar_url,
        "userAvatarURL": peer.user_avatar_url,
        "available": peer.available,
        "builtin": peer.builtin
    })
}

fn message_view(message: &Message) -> Value {
    json!({
        "id": message.id,
        "oId": message.id,
        "fromId": message.from_id,
        "toId": message.to_id,
        "fromMe": message.from_me,
        "sentAt": message.sent_at,
        "time": message.sent_at,
        "content": message.content,
        "contentHtml": message.content_html,
        "preview": message.preview,
        "available": message.available
    })
}

async fn resolve_peer(s: &Session, raw: &str) -> NativeResult<String> {
    if raw.bytes().all(|byte| byte.is_ascii_digit()) {
        return if valid_id(raw) {
            Ok(raw.to_owned())
        } else {
            Err(NativeError::invalid("用户编号无效"))
        };
    }
    if raw.chars().count() > USER_NAME_LIMIT {
        return Err(NativeError::invalid("用户名不能超过 64 个字符"));
    }
    let profile = s
        .member_pages()
        .profile(raw, false)
        .await
        .map_err(NativeError::from)?;
    if !valid_id(&profile.id) {
        return Err(NativeError::protocol("用户编号异常"));
    }
    Ok(profile.id)
}

async fn sessions(s: &Session, args: &Value) -> NativeResult<Value> {
    let page = requested_page(args, 1, 1_000_000)?;
    let page = s
        .conversations()
        .list(Some(page), Some(SESSION_PAGE_SIZE))
        .await?;
    let pagination = page_view(&page.pagination);
    let list = page
        .list
        .into_iter()
        .map(|conversation| {
            let mut value = crate::direct_messages::conversation(conversation);
            let peer = value["peer"].clone();
            let last = value["last"].clone();
            value["userName"] = peer["userName"].clone();
            value["userNickname"] = peer["userNickname"].clone();
            value["nickname"] = peer["nickname"].clone();
            value["avatar"] = peer["avatar"].clone();
            value["userAvatarURL"] = peer["userAvatarURL"].clone();
            value["unreadCount"] = value["unread"].clone();
            value["lastMessage"] = last.clone();
            value["lastMessagePreview"] = last["preview"].clone();
            value["lastMessageTime"] = last["sentAt"].clone();
            value
        })
        .collect::<Vec<Value>>();
    Ok(json!({"list": list, "pagination": pagination}))
}

async fn history(s: &Session, args: &Value) -> NativeResult<Value> {
    let peer = requested_peer(args)?;
    let peer = resolve_peer(s, &peer).await?;
    first_page_only(args, "私信历史仅支持第一页，请使用 before 游标继续翻页")?;
    let size = match requested_number(args, "size")? {
        None => HISTORY_PAGE_SIZE,
        Some(value) if (1..=50).contains(&value) => value as u8,
        Some(_) => return Err(NativeError::invalid("历史条数需在 1 到 50 之间")),
    };
    let before = optional_id(args, &["before"])?;
    let cursor = match before {
        Some(before) => {
            if !valid_id(&before) {
                return Err(NativeError::invalid("消息编号无效"));
            }
            HistoryCursor::Before(before)
        }
        None => HistoryCursor::Latest,
    };
    let page = s
        .conversations()
        .history(&peer, &cursor, Some(size))
        .await?;
    let list = page
        .list
        .iter()
        .map(message_view)
        .collect::<Vec<Value>>();
    let peer = peer_view(&page.peer);
    let next_before = page.next_before.as_deref();
    let next_after = page.next_after.as_deref();
    Ok(json!({
        "list": list,
        "pagination": {
            "page": 1,
            "size": size,
            "hasMore": page.has_more,
            "nextBefore": next_before,
            "nextAfter": next_after
        },
        "peer": peer,
        "peerId": page.peer_id,
        "hasMore": page.has_more,
        "nextBefore": next_before,
        "nextAfter": next_after
    }))
}

async fn send(s: &Session, args: &Value) -> NativeResult<Value> {
    let peer = requested_peer(args)?;
    let content = requested_text(args, &["content"], "私信内容不能为空")?;
    if content.encode_utf16().count() > PRIVATE_MESSAGE_LIMIT {
        return Err(NativeError::invalid("私信内容不能超过 10240 个字符"));
    }
    let peer = resolve_peer(s, &peer).await?;
    let receipt = s
        .conversations()
        .prepare_message(&peer, new_key()?, content.to_owned())
        .map_err(NativeError::from)?
        .send()
        .await?;
    Ok(json!({
        "id": receipt.id,
        "oId": receipt.id,
        "peerId": receipt.peer_id,
        "sentAt": receipt.sent_at,
        "time": receipt.sent_at
    }))
}

async fn revoke(s: &Session, args: &Value) -> NativeResult<Value> {
    let id = requested_id(args, &["id", "messageId"], "未提供消息编号")?;
    if !valid_id(&id) {
        return Err(NativeError::invalid("消息编号无效"));
    }
    let receipt: WithdrawalReceipt = s.conversations().withdraw(&id, &new_key()?).await?;
    Ok(json!({
        "id": receipt.id,
        "oId": receipt.id,
        "peerId": receipt.peer_id,
        "removed": receipt.removed
    }))
}

async fn mark_read(s: &Session, args: &Value) -> NativeResult<Value> {
    let peer = requested_peer(args)?;
    let peer = resolve_peer(s, &peer).await?;
    let receipt = s.conversations().mark_read(&peer, &new_key()?).await?;
    Ok(json!({"changed": receipt.changed, "peerId": peer}))
}

async fn mark_all_notices(s: &Session) -> NativeResult<Value> {
    let receipt = s
        .notifications()
        .mark_many_read(None, &new_key()?)
        .await?;
    Ok(json!({"changed": receipt.changed}))
}
