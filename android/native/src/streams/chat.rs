use crate::accounts::{NativeError, NativeResult};
use fishpi_sdk::{
    Session,
    chatroom::{ChatMessage, MessageBody},
    reactions::ReactionState,
    realtime::{ChatEvent, MessageChange, PresenceKind, ReactionUpdate},
};
use serde_json::{Value, json};

pub(crate) fn reactions(r: &ReactionState) -> Value {
    json!({"targetId":r.target_id,"targetType":r.target_type,"groupType":r.group_type,"currentUserReaction":r.current_user_reaction,
        "summary":r.summary.iter().map(|x|json!({"value":x.value,"emoji":x.emoji,"count":x.count,"selected":x.selected,
            "users":x.users,"userDetails":x.user_details.as_ref().map(|us|us.iter().map(|u|json!({"userName":u.user_name,"displayName":u.display_name,"avatarURL":u.avatar_url})).collect::<Vec<_>>())})).collect::<Vec<_>>()})
}

pub(crate) fn message(m: &ChatMessage) -> Value {
    let a = m.author.as_ref();
    let mut v = json!({"oId":m.id.as_str(),"reactionsUnavailable":m.reactions_unavailable == Some(true),"unavailable":matches!(&m.body,MessageBody::Unavailable),"authorId":a.and_then(|x|x.id.as_deref()),"userName":a.and_then(|x|x.user_name.as_deref()).unwrap_or_default(),
        "userNickname":a.and_then(|x|x.user_nickname.as_deref()).unwrap_or_default(),"userAvatarURL":a.and_then(|x|x.user_avatar_url.as_deref()).unwrap_or_default(),
        "schema":2,"contentKind":"markdown","client":m.client.as_deref().unwrap_or_default(),"time":m.created_at.map(|t|t.to_string()).unwrap_or_default(),
        "content":m.content.as_deref().or(m.content_html.as_deref()).unwrap_or_default(),
        "appearance":m.appearance.as_ref().map(|x|json!({"bubbleId":x.bubble_id,"frameId":x.frame_id,"version":x.version,"bubbleRevision":x.bubble_revision,"bubbleStyle":x.bubble_style}))});
    if let Some(r) = m
        .reactions
        .as_ref()
        .filter(|_| m.reactions_unavailable != Some(true))
    {
        let details = reactions(r);
        v["reactionSummary"] = details["summary"].clone();
        v["currentUserReaction"] = details["currentUserReaction"].clone();
    }
    match &m.body {
        MessageBody::Text => (),
        MessageBody::Unavailable => {
            v["contentKind"] = "system".into();
            v["content"] = "此消息不可见".into();
        }
        MessageBody::Music { card: c } => {
            v["contentKind"] = "music".into();
            v["music"] =
                json!({"title":c.title,"source":c.source,"coverURL":c.cover_url,"from":c.from});
        }
        MessageBody::Weather { card: c } => {
            v["contentKind"] = "weather".into();
            v["content"] = format!(
                "{} {} {}–{}° {} {}",
                c.date, c.weather_code, c.min, c.max, c.t, c.st
            )
            .into();
        }
        MessageBody::RedPacket { card: c } => {
            let finished = c.count > 0 && c.got >= c.count;
            let name = match c.kind.as_str() {
                "average" => "普通红包",
                "random" => "拼手气红包",
                "specify" => "专属红包",
                "heartbeat" => "心跳红包",
                "rockPaperScissors" => "猜拳红包",
                _ => "红包",
            };
            v["contentKind"] = "redPacket".into();
            v["redPacket"] = json!({"oId":m.id,"type":c.kind,"typeName":name,"message":c.message,"money":c.money,
                "count":c.count,"got":c.got,"finished":finished,"openable":!finished,"needGesture":c.kind=="rockPaperScissors","summary":c.message,"redPacketSkinId":c.red_packet_skin_id});
        }
    }
    v
}

async fn changed(session: &Session, c: MessageChange, created: bool) -> NativeResult<Value> {
    let m = match c.message {
        Some(m) => *m,
        None => session.chatroom().message(&c.target.message_id).await?,
    };
    if m.id != c.target.message_id {
        return Err(NativeError::protocol("消息编号不匹配"));
    }
    Ok(
        json!({"type":"message","message":message(&m),"created":created,"revision":c.target.revision}),
    )
}

pub(super) async fn event(session: &Session, e: ChatEvent) -> NativeResult<Value> {
    Ok(match e {
        ChatEvent::Created(c) => return changed(session, c, true).await,
        ChatEvent::Updated(c) => return changed(session, c, false).await,
        ChatEvent::Deleted(t) => json!({"type":"delete","id":t.message_id,"revision":t.revision}),
        ChatEvent::Reactions { target, snapshot } => {
            let state = match snapshot {
                ReactionUpdate::Snapshot(r) => Some(r),
                ReactionUpdate::Fetch => {
                    Some(session.chatroom().reactions(&target.message_id).await?)
                }
                ReactionUpdate::Unavailable => None,
            };
            if state
                .as_ref()
                .is_some_and(|r| r.target_id != target.message_id.as_str())
            {
                return Err(NativeError::protocol("表情快照编号不匹配"));
            }
            json!({"type":"reaction","id":target.message_id,"revision":target.revision,"state":state.as_ref().map(reactions)})
        }
        ChatEvent::TopicChanged { revision } => {
            json!({"type":"topic","topic":session.chatroom().topic().await?.text,"revision":revision})
        }
        ChatEvent::SyncRequired => return Err(NativeError::protocol("同步请求应读取当前窗口")),
        ChatEvent::Barrager(b) => {
            json!({"type":"barrage","id":b.id,"message":{"oId":b.id,"time":b.created_at.to_string(),"content":b.content,"contentKind":"barrage","barragerColor":b.color,"userName":b.author.user_name,"userNickname":b.author.user_nickname,"userAvatarURL":b.author.user_avatar_url}})
        }
        ChatEvent::Claimed(c) => {
            json!({"type":"claim","id":c.id,"createdAt":c.created_at,"actor":c.actor.user_name,"actorId":c.actor.id,"sender":c.sender.user_name,"packetId":c.packet_id,"got":c.got,"count":c.count})
        }
        ChatEvent::Presence(p) => {
            json!({"type":"presence","id":p.id,"createdAt":p.created_at,"username":p.actor.user_name,"text":p.text,"joined":matches!(p.kind,PresenceKind::Join),"mountId":p.mount.as_ref().map(|m|&m.id),"mountVersion":p.mount.as_ref().map(|m|m.version),"avatarUrl":p.avatar_url})
        }
    })
}
