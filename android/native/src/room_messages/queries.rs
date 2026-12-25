use super::*;
use crate::streams::chat::message as view;
use fishpi_sdk::{chatroom::HistoryCursor, community::PageRequest};

pub(super) async fn history(s: Session, _: i64, b: Value) -> NativeResult<Value> {
    let cursor = match (b["before"].as_str(), b["after"].as_str()) {
        (None, None) => HistoryCursor::Latest,
        (Some(v), None) => HistoryCursor::Before(MessageId::new(v)?),
        (None, Some(v)) => HistoryCursor::After(MessageId::new(v)?),
        _ => return Err(NativeError::invalid("历史游标不能同时前后翻页")),
    };
    let p = tokio::time::timeout(
        std::time::Duration::from_secs(20),
        s.chatroom().history(&cursor, Some(50)),
    )
    .await
    .map_err(|_| NativeError::protocol("历史消息加载超时，请重试"))??;
    Ok(
        json!({"list":p.list.iter().map(view).collect::<Vec<_>>(),"hasMore":p.has_more,"nextBefore":p.next_before,"nextAfter":p.next_after}),
    )
}
pub(super) async fn context(s: Session, _: i64, b: Value) -> NativeResult<Value> {
    let p = s.chatroom().context(&id(&b)?, Some(25)).await?;
    Ok(
        json!({"list":p.list.iter().map(view).collect::<Vec<_>>(),"anchorId":p.anchor_id,"hasMoreBefore":p.has_more_before,"hasMoreAfter":p.has_more_after,"nextBefore":p.next_before,"nextAfter":p.next_after}),
    )
}
pub(super) async fn message(s: Session, _: i64, b: Value) -> NativeResult<Value> {
    Ok(view(&s.chatroom().message(&id(&b)?).await?))
}
pub(super) async fn members(s: Session, _: i64, b: Value) -> NativeResult<Value> {
    let page = b["page"]
        .as_u64()
        .and_then(|p| u32::try_from(p).ok())
        .ok_or_else(|| NativeError::invalid("无效页码"))?;
    let p = s
        .chatroom()
        .online_users(PageRequest::new(page, 50)?)
        .await?;
    Ok(
        json!({"list":p.list.iter().map(|u|json!({"id":u.id,"name":u.user_name,"avatar":u.user_avatar_url})).collect::<Vec<_>>(),"page":p.pagination.p,"total":p.pagination.total,"hasMore":p.has_more,"complete":p.nodes_complete,"sampledAt":p.nodes_sampled_at}),
    )
}
pub(super) async fn mentions(s: Session, _: i64, b: Value) -> NativeResult<Value> {
    Ok(
        json!({"list":s.suggestions().users(field(&b,"prefix")?).await?.iter().map(|u|json!({"id":u.id,"name":u.user_name,"nickname":u.user_nickname,"avatar":u.user_avatar_url})).collect::<Vec<_>>()}),
    )
}
pub(super) async fn liveness(s: Session, _: i64, _: Value) -> NativeResult<Value> {
    Ok(json!({"value":s.points().checkin_status().await?.liveness}))
}
pub(super) async fn balance(s: Session, _: i64, _: Value) -> NativeResult<Value> {
    Ok(json!({"balance":s.profile().current().await?.user_point}))
}
pub(super) async fn barrage_price(s: Session, _: i64, _: Value) -> NativeResult<Value> {
    let p = s.chatroom().barrage_price().await?;
    Ok(json!({"amount":p.amount,"unit":p.unit}))
}
pub(super) async fn reaction_choices(_: Session, _: i64, _: Value) -> NativeResult<Value> {
    Ok(
        json!({"list":crate::accounts::api()?.community().reaction_emojis().await?.iter().map(|v|json!({"value":v.value,"emoji":v.emoji})).collect::<Vec<_>>()}),
    )
}
