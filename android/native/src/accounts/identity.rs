use super::{NativeError, NativeResult, NativeStore, registry};
use fishpi_sdk::{Session, profile::Profile};
use serde_json::{Value, json};
use std::sync::Arc;

pub(super) async fn read(session: &Session, expected: Option<&str>) -> NativeResult<Profile> {
    let profile = session.profile().current().await?;
    if profile.id.trim().is_empty() || profile.user_name.trim().is_empty() {
        return Err(NativeError::protocol("服务未返回有效的账号资料"));
    }
    if expected.is_some_and(|id| id != profile.id) {
        return Err(
            NativeError::protocol("账号身份与已选账号不一致").with_code("identity_mismatch")
        );
    }
    Ok(profile)
}

pub(super) fn user(profile: &Profile) -> Value {
    json!({
        "id": profile.id, "userName": profile.user_name,
        "userNickname": profile.user_nickname, "userAvatarURL": profile.avatar_url,
        "userRole": profile.user_role, "userNo": profile.user_no,
        "userIntro": profile.user_intro, "userCity": profile.user_city, "userURL": profile.homepage,
        "userPoint": profile.user_point, "onlineMinute": profile.online_minute,
        "userLatestLoginTime": profile.user_latest_login_time, "isAdmin": profile.is_admin,
        "chatRevokeOthers": profile.capabilities.chat_revoke_others,
    })
}

pub(super) fn publish(
    session: Session,
    profile: Profile,
    store: &NativeStore,
) -> NativeResult<Value> {
    let data = user(&profile);
    let handle = registry::register(session, &profile.id, store)?;
    Ok(json!({"handle":handle,"user":data}))
}

pub(super) async fn adopt_fresh(
    session: Session,
    expected: Option<&str>,
    store: &NativeStore,
) -> NativeResult<Value> {
    let result = read(&session, expected)
        .await
        .and_then(|profile| publish(session.clone(), profile, store));
    if result.is_err() {
        let _ = session.logout().await;
    }
    result
}

pub(crate) async fn adopt_exchanged(
    session: Session,
    expected_user_id: &str,
    store: Arc<NativeStore>,
) -> NativeResult<Value> {
    if session.is_website() || !session.is_first_party() || expected_user_id.trim().is_empty() {
        return Err(NativeError::invalid("无效的扫码登录会话"));
    }
    adopt_fresh(session, Some(expected_user_id), &store).await
}
