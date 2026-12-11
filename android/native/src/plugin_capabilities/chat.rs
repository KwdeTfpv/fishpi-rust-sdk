use base64::Engine as _;
use crate::accounts::{NativeError, NativeResult};
use fishpi_sdk::{
    IdempotencyKey, Session,
    appearance::{ChatAppearanceChange, EffectiveChatAppearance, RedPacketSkin},
    chatroom::{
        AnnouncementOutcome, ChatMessage, HistoryCursor, MessageAuthor, MessageBody, MessageDraft,
        MessageId, SendOutcome,
        packets::{
            ClaimChoice, Distribution, GameOutcome, Gesture, Packet, PacketClaimed,
        },
    },
    reactions::CurrentInteraction,
    uploads::UploadFile,
};
use serde_json::{Value, json};
use std::{
    sync::atomic::{AtomicU64, Ordering},
    time::{SystemTime, UNIX_EPOCH},
};

const MESSAGE_LIMIT: usize = 4096;
const TOPIC_LIMIT: usize = 64;
const BARRAGE_LIMIT: usize = 4096;
const RED_PACKET_MESSAGE_LIMIT: usize = 20;
const APPEARANCE_LIMIT: usize = 128;
const UPLOAD_LIMIT: usize = 20 * 1024 * 1024;

static KEY_SEQUENCE: AtomicU64 = AtomicU64::new(0);

pub(crate) async fn call(
    s: &Session,
    method: &str,
    args: &Value,
) -> Option<Result<Value, NativeError>> {
    Some(match method {
        "getChatRoomHistory" => history(s, args).await,
        "getChatRoomMessagesAround" => around(s, args).await,
        "getChatRoomBarragerCost" => barrage_price(s).await,
        "getChatAppearance" => get_appearance(s).await,
        "setChatAppearance" => set_appearance(s, args).await,
        "sendChatRoomMessage" => send(s, args, false).await,
        "sendChatRoomMessageWithClientType" => send(s, args, true).await,
        "reactChatRoomMessage" => react(s, args).await,
        "revokeChatRoomMessage" => revoke(s, args).await,
        "setChatRoomDiscuss" => discuss(s, args).await,
        "sendChatRoomBarrager" => barrage(s, args).await,
        "sendRedPacket" => send_packet(s, args).await,
        "openRedPacket" => open_packet(s, args).await,
        "uploadChatFile" => upload(s, args).await,
        _ => return None,
    })
}

async fn upload(s: &Session, args: &Value) -> NativeResult<Value> {
    if args.get("path").is_some() || args.get("filePath").is_some() {
        return Err(NativeError::invalid(
            "插件不能按本机路径读取文件，请改用 dataBase64",
        ));
    }
    let name = requested_text(args, &["name", "fileName"], "需要提供文件名")?;
    if name.chars().count() > 128
        || matches!(name, "." | "..")
        || name.contains(['/', '\\'])
        || name.chars().any(char::is_control)
    {
        return Err(NativeError::invalid("文件名无效"));
    }
    let media = optional_text(args, &["mediaType", "type"], "媒体类型无效")?
        .map(str::to_owned)
        .or_else(|| guess_media_type(name))
        .ok_or_else(|| NativeError::invalid("需要提供媒体类型"))?;
    if media.chars().count() > 128
        || !media.contains('/')
        || media.chars().any(|c| c.is_control() || c.is_whitespace())
    {
        return Err(NativeError::invalid("媒体类型无效"));
    }
    let encoded = requested_text(args, &["dataBase64", "data", "base64"], "需要提供文件内容")?;
    let content = base64::engine::general_purpose::STANDARD
        .decode(encoded.trim())
        .map_err(|_| NativeError::invalid("文件内容不是有效的 Base64"))?;
    if content.is_empty() || content.len() > UPLOAD_LIMIT {
        return Err(NativeError::invalid("文件大小超出插件上传限制"));
    }
    let ticket = s.upload_ticket().await?;
    let receipt = ticket
        .upload(vec![UploadFile::bytes(name, &media, content)?])
        .await?;
    let url = receipt.uploaded.values().next().cloned();
    Ok(json!({
        "uploaded": receipt.uploaded,
        "failed": receipt.failed,
        "url": url
    }))
}

fn guess_media_type(name: &str) -> Option<String> {
    let extension = name.rsplit_once('.')?.1.to_ascii_lowercase();
    let media = match extension.as_str() {
        "png" => "image/png",
        "jpg" | "jpeg" => "image/jpeg",
        "gif" => "image/gif",
        "webp" => "image/webp",
        "svg" => "image/svg+xml",
        "mp4" => "video/mp4",
        "webm" => "video/webm",
        "mp3" => "audio/mpeg",
        "wav" => "audio/wav",
        "pdf" => "application/pdf",
        "txt" => "text/plain",
        "json" => "application/json",
        "zip" => "application/zip",
        _ => return None,
    };
    Some(media.to_owned())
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

fn message_id(value: &str) -> NativeResult<MessageId> {
    MessageId::new(value).map_err(|_| NativeError::invalid("消息编号无效"))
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

fn optional_text<'a>(
    args: &'a Value,
    keys: &[&str],
    invalid_type: &'static str,
) -> NativeResult<Option<&'a str>> {
    for key in keys {
        if let Some(value) = args.get(*key) {
            if value.is_null() {
                return Ok(None);
            }
            return value
                .as_str()
                .map(Some)
                .ok_or_else(|| NativeError::invalid(invalid_type));
        }
    }
    Ok(None)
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

fn requested_size(
    args: &Value,
    default: u8,
    minimum: u8,
    maximum: u8,
    message: &'static str,
) -> NativeResult<u8> {
    match requested_number(args, "size")? {
        None => Ok(default),
        Some(value) if value >= u64::from(minimum) && value <= u64::from(maximum) => {
            Ok(value as u8)
        }
        Some(_) => Err(NativeError::invalid(message)),
    }
}

fn first_page_only(args: &Value, message: &'static str) -> NativeResult<()> {
    match requested_number(args, "page")? {
        None | Some(1) => Ok(()),
        Some(_) => Err(NativeError::invalid(message)),
    }
}

fn client_tag(args: &Value, required: bool) -> NativeResult<Option<String>> {
    let client = optional_text(args, &["client"], "客户端标识无效")?;
    let version = optional_text(args, &["version"], "客户端版本无效")?;
    match (client, version) {
        (None, None) if !required => Ok(None),
        (Some(client), Some(version)) => {
            let client = client.trim();
            let version = version.trim();
            if client.is_empty() || version.is_empty() {
                return Err(NativeError::invalid("客户端标识不能为空"));
            }
            let tag = format!("{client}/{version}");
            if tag.chars().count() > APPEARANCE_LIMIT {
                return Err(NativeError::invalid("客户端标识不能超过 128 个字符"));
            }
            Ok(Some(tag))
        }
        _ => Err(NativeError::invalid(
            "客户端标识需同时提供 client 与 version",
        )),
    }
}

fn message_type(message: &ChatMessage) -> &'static str {
    match &message.body {
        MessageBody::Text => "text",
        MessageBody::Music { .. } => "music",
        MessageBody::Weather { .. } => "weather",
        MessageBody::RedPacket { .. } => "redPacket",
        MessageBody::Unavailable => "unavailable",
    }
}

fn author_view(author: Option<&MessageAuthor>) -> Value {
    match author {
        Some(author) => json!({
            "id": author.id.as_deref(),
            "userName": author.user_name.as_deref(),
            "userNickname": author.user_nickname.as_deref(),
            "userAvatarURL": author.user_avatar_url.as_deref()
        }),
        None => Value::Null,
    }
}

fn card_view(message: &ChatMessage) -> Value {
    match &message.body {
        MessageBody::Music { card } => json!({
            "title": card.title,
            "source": card.source,
            "coverURL": card.cover_url,
            "from": card.from
        }),
        MessageBody::Weather { card } => json!({
            "date": card.date,
            "weatherCode": card.weather_code,
            "max": card.max,
            "min": card.min,
            "t": card.t,
            "st": card.st
        }),
        MessageBody::RedPacket { card } => json!({
            "type": card.kind,
            "message": card.message,
            "redPacketSkinId": card.red_packet_skin_id,
            "money": card.money,
            "count": card.count,
            "got": card.got
        }),
        _ => Value::Null,
    }
}

fn message_view(message: &ChatMessage) -> Value {
    let mut value = crate::streams::chat::message(message);
    value["id"] = json!(message.id.as_str());
    value["createdAt"] = json!(message.created_at);
    value["contentHtml"] = json!(message.content_html);
    value["type"] = json!(message_type(message));
    value["author"] = author_view(message.author.as_ref());
    value["card"] = card_view(message);
    value["medals"] = match &message.medals {
        Some(medals) => json!(medals
            .iter()
            .map(|medal| json!({
                "id": medal.id.as_deref(),
                "name": medal.name,
                "type": medal.kind,
                "description": medal.description
            }))
            .collect::<Vec<_>>()),
        None => Value::Null,
    };
    value["tail"] = match &message.tail {
        Some(tail) => json!({"text": tail.text}),
        None => Value::Null,
    };
    value["petStatus"] = match &message.pet_status {
        Some(pet) => json!({
            "name": pet.name,
            "state": pet.state,
            "level": pet.level,
            "speciesId": pet.species_id,
            "petId": pet.pet_id
        }),
        None => Value::Null,
    };
    value["reactions"] = if message.reactions_unavailable == Some(true) {
        Value::Null
    } else {
        message
            .reactions
            .as_ref()
            .map(crate::streams::chat::reactions)
            .unwrap_or(Value::Null)
    };
    let nickname = value["userNickname"].clone();
    let avatar = value["userAvatarURL"].clone();
    value["nickname"] = nickname;
    value["avatar"] = avatar.clone();
    value["userAvatar"] = avatar;
    value
}

async fn history(s: &Session, args: &Value) -> NativeResult<Value> {
    first_page_only(
        args,
        "聊天室历史仅支持第一页，请使用 before 游标继续翻页",
    )?;
    let size = requested_size(args, 50, 1, 50, "历史条数需在 1 到 50 之间")?;
    let before = optional_id(args, &["before", "oId", "OId"])?;
    let cursor = match before {
        Some(before) => HistoryCursor::Before(message_id(&before)?),
        None => HistoryCursor::Latest,
    };
    let page = s.chatroom().history(&cursor, Some(size)).await?;
    let list = page
        .list
        .iter()
        .map(message_view)
        .collect::<Vec<Value>>();
    let next_before = page.next_before.as_ref().map(MessageId::as_str);
    let next_after = page.next_after.as_ref().map(MessageId::as_str);
    Ok(json!({
        "list": list,
        "pagination": {
            "page": 1,
            "size": size,
            "hasMore": page.has_more,
            "nextBefore": next_before,
            "nextAfter": next_after
        },
        "hasMore": page.has_more,
        "nextBefore": next_before,
        "nextAfter": next_after
    }))
}

async fn around(s: &Session, args: &Value) -> NativeResult<Value> {
    let id = requested_id(args, &["id", "messageId"], "未提供消息编号")?;
    let size = requested_size(args, 25, 1, 25, "上下文条数需在 1 到 25 之间")?;
    let page = s.chatroom().context(&message_id(&id)?, Some(size)).await?;
    let list = page
        .list
        .iter()
        .map(message_view)
        .collect::<Vec<Value>>();
    let next_before = page.next_before.as_str();
    let next_after = page.next_after.as_str();
    Ok(json!({
        "list": list,
        "pagination": {
            "page": 1,
            "size": size,
            "radius": size,
            "hasMoreBefore": page.has_more_before,
            "hasMoreAfter": page.has_more_after,
            "nextBefore": next_before,
            "nextAfter": next_after
        },
        "anchorId": page.anchor_id.as_str(),
        "hasMoreBefore": page.has_more_before,
        "hasMoreAfter": page.has_more_after,
        "nextBefore": next_before,
        "nextAfter": next_after
    }))
}

async fn barrage_price(s: &Session) -> NativeResult<Value> {
    let price = s.chatroom().barrage_price().await?;
    Ok(json!({"cost": price.amount, "amount": price.amount, "unit": price.unit}))
}

fn appearance_view(value: EffectiveChatAppearance) -> Value {
    json!({
        "bubbleId": value.bubble_id,
        "frameId": value.frame_id,
        "redPacketSkinId": value.red_packet_skin_id,
        "version": value.version
    })
}

fn website(s: &Session) -> NativeResult<()> {
    if !s.is_website() {
        return Err(
            NativeError::invalid("聊天外观设置仅支持网站第一方会话").with_code("website_only")
        );
    }
    Ok(())
}

async fn get_appearance(s: &Session) -> NativeResult<Value> {
    website(s)?;
    Ok(appearance_view(s.appearance().effective_chat().await?))
}

fn red_packet_skin(value: &str) -> Option<RedPacketSkin> {
    match value {
        "classic" => Some(RedPacketSkin::Classic),
        "pet-momota" => Some(RedPacketSkin::PetMomota),
        "pet-hexiaotun" => Some(RedPacketSkin::PetHexiaotun),
        "pet-yubingmiao" => Some(RedPacketSkin::PetYubingmiao),
        "sakura-letter" => Some(RedPacketSkin::SakuraLetter),
        "sakura-moon" => Some(RedPacketSkin::SakuraMoon),
        _ => None,
    }
}

async fn set_appearance(s: &Session, args: &Value) -> NativeResult<Value> {
    let bubble = optional_text(args, &["bubbleId", "bubble"], "聊天气泡标识无效")?;
    let frame = optional_text(args, &["frameId", "frame"], "聊天边框标识无效")?;
    let skin = optional_text(
        args,
        &["redPacketSkinId", "redPacketSkin"],
        "红包皮肤标识无效",
    )?;
    if bubble.is_some_and(|value| value.trim().is_empty())
        || frame.is_some_and(|value| value.trim().is_empty())
    {
        return Err(NativeError::invalid("外观标识不能为空"));
    }
    if bubble.is_some_and(|value| value.chars().count() > APPEARANCE_LIMIT)
        || frame.is_some_and(|value| value.chars().count() > APPEARANCE_LIMIT)
    {
        return Err(NativeError::invalid("外观标识不能超过 128 个字符"));
    }
    let skin = match skin {
        Some(value) => Some(
            red_packet_skin(value)
                .ok_or_else(|| NativeError::invalid("红包皮肤标识无效"))?,
        ),
        None => None,
    };
    let change = if bubble.is_some() || frame.is_some() {
        let bubble =
            bubble.ok_or_else(|| NativeError::invalid("保存外观需同时提供 bubbleId 与 frameId"))?;
        let frame =
            frame.ok_or_else(|| NativeError::invalid("保存外观需同时提供 bubbleId 与 frameId"))?;
        ChatAppearanceChange::BubbleAndFrame {
            bubble_id: bubble.to_owned(),
            frame_id: frame.to_owned(),
            red_packet_skin_id: skin,
        }
    } else if let Some(skin) = skin {
        ChatAppearanceChange::RedPacketOnly {
            red_packet_skin_id: skin,
        }
    } else {
        return Err(NativeError::invalid("未提供可保存的聊天外观字段"));
    };
    website(s)?;
    let receipt = s.appearance().set_chat(&new_key()?, &change).await?;
    Ok(appearance_view(receipt.0))
}

fn confirmation() -> NativeError {
    NativeError::invalid("服务要求二次确认，本次未发送").with_code("confirmation_required")
}

async fn send(s: &Session, args: &Value, typed: bool) -> NativeResult<Value> {
    let content = requested_text(args, &["content"], "消息内容不能为空")?;
    if content.chars().count() > MESSAGE_LIMIT {
        return Err(NativeError::invalid("消息内容不能超过 4096 个字符"));
    }
    let client = client_tag(args, typed)?;
    if typed && client.is_none() {
        return Err(NativeError::invalid("未提供客户端标识"));
    }
    let draft = MessageDraft {
        content: content.to_owned(),
        reply_to_message_id: None,
        client: client.clone(),
    };
    let mut prepared = s
        .chatroom()
        .prepare_message(new_key()?, draft)
        .map_err(NativeError::from)?;
    match prepared.send().await? {
        SendOutcome::Sent(receipt) => Ok(json!({
            "id": receipt.id.as_str(),
            "oId": receipt.id.as_str(),
            "createdAt": receipt.created_at,
            "time": receipt.created_at.to_string(),
            "client": client
        })),
        SendOutcome::ConfirmationRequired(_) => Err(confirmation()),
    }
}

async fn react(s: &Session, args: &Value) -> NativeResult<Value> {
    let id = requested_id(args, &["id", "messageId"], "未提供消息编号")?;
    let emoji = requested_text(args, &["emoji", "value"], "回应内容不能为空")?;
    if emoji.encode_utf16().count() > 64 {
        return Err(NativeError::invalid("回应内容不能超过 64 个字符"));
    }
    let receipt = s
        .chatroom()
        .set_reaction(&message_id(&id)?, emoji, &new_key()?)
        .await?;
    let state = match &receipt.interaction {
        CurrentInteraction::Visible(state) => Some(state),
        _ => None,
    };
    let interaction = match &receipt.interaction {
        CurrentInteraction::NotReported => "notReported",
        CurrentInteraction::NotVisible => "notVisible",
        CurrentInteraction::Visible(_) => "visible",
    };
    Ok(json!({
        "changed": receipt.changed,
        "state": state.map(crate::streams::chat::reactions),
        "reactions": state.map(crate::streams::chat::reactions),
        "currentUserReaction": state.map(|value| value.current_user_reaction.as_str()),
        "interaction": interaction
    }))
}

async fn revoke(s: &Session, args: &Value) -> NativeResult<Value> {
    let id = requested_id(args, &["id", "messageId"], "未提供消息编号")?;
    let receipt = s
        .chatroom()
        .withdraw(&message_id(&id)?, &new_key()?)
        .await?;
    Ok(json!({
        "id": receipt.id.as_str(),
        "oId": receipt.id.as_str(),
        "removed": receipt.removed,
        "cost": receipt.cost
    }))
}

async fn discuss(s: &Session, args: &Value) -> NativeResult<Value> {
    let text = requested_text(args, &["content"], "聊天室主题不能为空")?;
    if text.encode_utf16().count() > TOPIC_LIMIT {
        return Err(NativeError::invalid("聊天室主题不能超过 64 个字符"));
    }
    let mut change = s
        .chatroom()
        .prepare_topic(new_key()?, text)
        .map_err(NativeError::from)?;
    match change.submit().await? {
        AnnouncementOutcome::Accepted(receipt) => Ok(json!({
            "text": receipt.text,
            "cost": receipt.cost,
            "revision": receipt.revision
        })),
        AnnouncementOutcome::ConfirmationRequired(_) => Err(confirmation()),
    }
}

fn barrage_color(value: &str) -> NativeResult<()> {
    let valid = value.strip_prefix('#').is_some_and(|hex| {
        hex.len() == 6 && hex.bytes().all(|byte| byte.is_ascii_hexdigit())
    });
    if valid {
        Ok(())
    } else {
        Err(NativeError::invalid("弹幕颜色需为 #RRGGBB 格式"))
    }
}

async fn barrage(s: &Session, args: &Value) -> NativeResult<Value> {
    let content = requested_text(args, &["content"], "弹幕内容不能为空")?;
    if content.encode_utf16().count() > BARRAGE_LIMIT {
        return Err(NativeError::invalid("弹幕内容不能超过 4096 个字符"));
    }
    let color = optional_text(args, &["color"], "弹幕颜色无效")?;
    if let Some(color) = color {
        barrage_color(color)?;
    }
    if let Some(cost) = requested_number(args, "cost")? {
        let price = s.chatroom().barrage_price().await?;
        if price.amount != cost {
            return Err(
                NativeError::invalid("弹幕价格已变化，请重新确认").with_code("price_changed")
            );
        }
    }
    let mut prepared = s
        .chatroom()
        .prepare_barrage(new_key()?, content, color)
        .map_err(NativeError::from)?;
    match prepared.submit().await? {
        AnnouncementOutcome::Accepted(receipt) => Ok(json!({
            "id": receipt.id,
            "createdAt": receipt.created_at,
            "cost": receipt.cost,
            "unit": receipt.unit
        })),
        AnnouncementOutcome::ConfirmationRequired(_) => Err(confirmation()),
    }
}

fn packet_text(value: &str) -> NativeResult<String> {
    if value.chars().any(char::is_control) {
        return Err(NativeError::invalid("红包留言包含非法字符"));
    }
    let kept = value
        .chars()
        .filter(|character| {
            character.is_ascii_alphanumeric()
                || ('\u{4e00}'..='\u{9fff}').contains(character)
                || character.is_whitespace()
                || ",，.。！!?？《》".contains(*character)
        })
        .map(char::len_utf16)
        .sum::<usize>();
    if kept > RED_PACKET_MESSAGE_LIMIT {
        return Err(NativeError::invalid("红包留言不能超过 20 个字符"));
    }
    Ok(value.to_owned())
}

async fn send_packet(s: &Session, args: &Value) -> NativeResult<Value> {
    let kind = optional_text(args, &["type"], "红包类型无效")?.unwrap_or("random");
    let kind = match kind {
        "random" | "average" => kind,
        "specify" | "heartbeat" | "rockPaperScissors" => {
            return Err(NativeError::invalid("该红包类型暂不支持插件发放"));
        }
        _ => return Err(NativeError::invalid("红包类型无效")),
    };
    let money = requested_number(args, "money")?
        .ok_or_else(|| NativeError::invalid("未提供红包金额"))?;
    if !(32..=10240).contains(&money) {
        return Err(NativeError::invalid("红包金额需在 32 到 10240 之间"));
    }
    let count = requested_number(args, "count")?.unwrap_or(1);
    if !(1..=100).contains(&count) {
        return Err(NativeError::invalid("红包数量需在 1 到 100 之间"));
    }
    let message = packet_text(requested_text(args, &["content"], "红包留言不能为空")?)?;
    let distribution = if kind == "average" {
        Distribution::Average { count: count as u8 }
    } else {
        Distribution::Random { count: count as u8 }
    };
    let created = s
        .chatroom()
        .red_packets()
        .prepare_creation(
            new_key()?,
            distribution,
            money as u32,
            Some(message.as_str()),
        )
        .map_err(NativeError::from)?
        .submit()
        .await?;
    Ok(json!({
        "id": created.id.as_str(),
        "oId": created.id.as_str(),
        "createdAt": created.created_at,
        "principal": created.principal_points,
        "pool": created.pool_points,
        "tax": created.tax_points,
        "type": kind,
        "money": money,
        "count": count,
        "message": message
    }))
}

fn claim_view(claimed: PacketClaimed) -> Value {
    let gesture = claimed.result.gesture.map(|value| match value {
        Gesture::Rock => "rock",
        Gesture::Scissors => "scissors",
        Gesture::Paper => "paper",
    });
    let outcome = claimed.result.outcome.map(|value| match value {
        GameOutcome::Win => "win",
        GameOutcome::Lose => "lose",
        GameOutcome::Tie => "tie",
    });
    json!({
        "id": claimed.id.as_str(),
        "oId": claimed.id.as_str(),
        "amount": claimed.result.amount,
        "claimedAt": claimed.result.claimed_at,
        "gesture": gesture,
        "outcome": outcome,
        "senderRefundPoints": claimed.result.sender_refund_points
    })
}

async fn open_packet(s: &Session, args: &Value) -> NativeResult<Value> {
    let id = requested_id(args, &["id", "messageId"], "未提供红包编号")?;
    let id = message_id(&id)?;
    let packet = s.chatroom().red_packets().detail(&id).await?;
    match packet {
        Packet::Historical(_) => Err(NativeError::invalid("红包已过期或不可领取")),
        Packet::Current(packet) => {
            if packet.current_user_claim.is_some() {
                return Err(NativeError::invalid("已领取过该红包"));
            }
            if packet.count > 0 && packet.got >= packet.count {
                return Err(NativeError::invalid("红包已领完"));
            }
            match packet.kind.as_str() {
                "random" | "average" | "specify" => {
                    let claimed = s
                        .chatroom()
                        .red_packets()
                        .prepare_claim(new_key()?, id, ClaimChoice::Ordinary)
                        .submit()
                        .await?;
                    Ok(claim_view(claimed))
                }
                "heartbeat" | "rockPaperScissors" => Err(NativeError::invalid(
                    "该红包需要在客户端完成风险确认后领取",
                )),
                _ => Err(NativeError::invalid("红包类型无效")),
            }
        }
    }
}
