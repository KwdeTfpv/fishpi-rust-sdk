mod relations;
mod transfer;

use crate::accounts::{NativeError, NativeResult, text};
use base64::{Engine, engine::general_purpose::STANDARD};
use fishpi_sdk::{IdempotencyKey, Pagination, community::PageRequest, medals::{Medal, MedalId, MedalSize}, member_pages::MemberArticleFilter};
use jni::sys::jint;
use serde_json::{Value, json};

fn page(number: jint, size: u8) -> NativeResult<PageRequest> {
    Ok(PageRequest::new(number.try_into().map_err(|_| NativeError::invalid("页码无效"))?, size)?)
}

fn listing(number: jint, meta: Pagination, rows: Vec<Value>) -> NativeResult<Value> {
    if meta.p != number as u64 {
        return Err(NativeError::protocol("服务返回的页码不符"));
    }
    Ok(json!({"rows": rows, "page": meta.p, "hasMore": meta.p < meta.page_count && number < 42_949_672}))
}

call_session!(Java_dev_fishpi_mobile_data_MemberProfileNative_profile, env, handle, s, name: str => {
    let u = s.member_pages().profile(&name, true).await?;
    if u.id.trim().is_empty() || u.user_name.trim().is_empty() {
        return Err(NativeError::protocol("用户标识为空"));
    }
    Ok(json!({"id":u.id, "userName":u.user_name, "userNickname":u.user_nickname,
        "userAvatarURL":u.avatar_url, "userIntro":u.user_intro, "userRole":u.user_role,
        "userURL":u.homepage, "userPoint":u.user_point, "onlineMinute":u.online_minute,
        "userLatestLoginTime":u.user_latest_login_time, "cardBg":u.card_bg}))
});

call_session!(Java_dev_fishpi_mobile_data_MemberProfileNative_articles, env, handle, s, name: str, number: int => {
    let filter = MemberArticleFilter { page:page(number,20)?, ..Default::default() };
    let rows = s.member_pages().articles(&name, filter).await?;
    listing(number, rows.pagination, rows.list.into_iter().map(|a| json!({
        "id":a.id, "authorId":a.author.id, "title":a.title, "preview":a.preview,
        "createdAt":a.created_at, "comments":a.comment_count, "tags":a.tags,
        "viewCount":a.view_count, "stick":a.stick.as_ref().is_some_and(|s| s.active),
        "perfect":a.perfect.unwrap_or(false), "anonymous":a.anonymous
    })).collect())
});

fn medal(m: Medal, displayed: Option<bool>) -> Value {
    json!({"id":m.id.as_str(), "name":m.name, "type":m.kind, "description":m.description, "expiresAt":m.expires_at, "displayed":displayed})
}

call_session!(Java_dev_fishpi_mobile_data_MemberProfileNative_medals, env, handle, s, public_name: jstr, number: int => {
    let name = (!public_name.is_null()).then(|| text(env,&public_name)).transpose()?;
    let request = page(number,20)?;
    if let Some(name) = name {
        let rows = s.member_pages().medals(&name, request).await?;
        listing(number, rows.pagination, rows.list.into_iter().map(|m| medal(m,None)).collect())
    } else {
        let rows = s.medals().list(request).await?;
        listing(number, rows.pagination, rows.list.into_iter().map(|m| medal(m.medal,Some(m.displayed))).collect())
    }
});

call_session!(Java_dev_fishpi_mobile_data_MemberProfileNative_setMedalDisplayed, env, handle, s, id: str, displayed: bool, key: jstr => {
    let id = MedalId::new(id)?;
    let key = IdempotencyKey::new(&text(env, &key)?)?;
    let receipt = s.medals().prepare_display(id, key, displayed).submit().await?;
    Ok(json!({"id": receipt.id.as_str(), "displayed": receipt.displayed}))
});

call_session!(Java_dev_fishpi_mobile_data_MemberProfileNative_medalImage, env, handle, s, public_name: jstr, id: jstr => {
    let name = (!public_name.is_null()).then(|| text(env,&public_name)).transpose()?;
    let id = MedalId::new(text(env, &id)?)?;
    let image = if let Some(name) = name {
        s.member_pages().medal_image(&name,&id,MedalSize::Full).await?
    } else { s.medals().image(&id,MedalSize::Full).await? };
    Ok(json!({"svg":STANDARD.encode(image.into_bytes(1024 * 1024).await?)}))
});
