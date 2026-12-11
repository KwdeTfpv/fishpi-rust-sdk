use super::page;
use crate::accounts::{NativeError, text};
use fishpi_sdk::IdempotencyKey;
use serde_json::json;

call_session!(Java_dev_fishpi_mobile_data_MemberProfileNative_socialCount, env, handle, s, name: str, followers: flag => {
    let first = page(1,1)?;
    let pages = s.member_pages();
    let rows = if followers != 0 { pages.followers(&name,first).await? } else { pages.followed_users(&name,first).await? };
    if rows.pagination.p != 1 { return Err(NativeError::protocol("关系数量页码不符")); }
    Ok(json!({"total":rows.pagination.total}))
});

call_session!(Java_dev_fishpi_mobile_data_MemberProfileNative_relations, env, handle, s, name: str, followers: flag, number: int => {
    let request = super::page(number, 20)?;
    let pages = s.member_pages();
    let rows = if followers != 0 { pages.followers(&name, request).await? } else { pages.followed_users(&name, request).await? };
    super::listing(number, rows.pagination, rows.list.into_iter().map(|u| json!({
        "uid": u.id,
        "name": u.user_name,
        "label": if u.user_nickname.is_empty() { u.user_name.clone() } else { u.user_nickname.clone() },
        "avatar": u.user_avatar_url,
    })).collect())
});

call_session!(Java_dev_fishpi_mobile_data_MemberProfileNative_followState, env, handle, s, uid: str => {
    let state = s.relationships().user_follow_state(&uid).await?;
    if state.target_id != uid { return Err(NativeError::protocol("关系所属用户不符")); }
    Ok(json!({"following":state.following}))
});

call_session!(Java_dev_fishpi_mobile_data_MemberProfileNative_changeFollow, env, handle, s, uid: str, follow: flag, key: jstr => {
    let key = IdempotencyKey::new(&text(env,&key)?)?;
    let relations = s.relationships();
    let result = if follow != 0 { relations.follow_user(&uid,&key).await? } else { relations.unfollow_user(&uid,&key).await? };
    Ok(json!({"following":result.following,"changed":result.changed}))
});
