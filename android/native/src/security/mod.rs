use std::{
    collections::HashMap,
    sync::{LazyLock, Mutex, MutexGuard},
    time::{Duration, Instant, SystemTime, UNIX_EPOCH},
};

use crate::accounts::{NativeError, NativeResult, optional_totp, text};
use fishpi_sdk::{
    IdempotencyKey, Session,
    security::{CurrentProof, DisableMfa, MfaPreparation},
};
use serde_json::{Value, json};

const PREPARATION_LIFETIME: Duration = Duration::from_secs(600);

struct Binding {
    key: String,
    prepared: Option<(MfaPreparation, Instant)>,
}

static PREPARATIONS: LazyLock<Mutex<HashMap<i64, Binding>>> =
    LazyLock::new(|| Mutex::new(HashMap::new()));

fn table() -> MutexGuard<'static, HashMap<i64, Binding>> {
    PREPARATIONS
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner())
}

pub(crate) fn release_owner(owner: i64) {
    table().remove(&owner);
}

fn forget(owner: i64, key: &str) {
    let mut records = table();
    if records.get(&owner).is_some_and(|entry| entry.key == key) {
        records.remove(&owner);
    }
}

fn stale() -> NativeError {
    NativeError::invalid("验证器密钥已失效，请重新获取").with_code("preparation_expired")
}

call!(Java_dev_fishpi_mobile_data_SecurityNative_beginMfa, env, owner, key: str => {
    let mut records = table();
    crate::accounts::ensure_active(owner)?;
    records.insert(owner, Binding { key, prepared: None });
    Ok(json!({}))
});

call!(Java_dev_fishpi_mobile_data_SecurityNative_discardMfa, env, owner, key: str => {
    forget(owner, &key);
    Ok(json!({}))
});

fn readable(session: &Session) -> NativeResult<()> {
    if !session.is_first_party() {
        return Err(NativeError::invalid("账号安全设置仅支持从账号密码登录的会话"));
    }
    Ok(())
}

fn writable(session: &Session) -> NativeResult<()> {
    readable(session)?;
    if !session
        .scopes()
        .split_ascii_whitespace()
        .any(|scope| scope == "settings.write")
    {
        return Err(NativeError::invalid("当前登录缺少修改账号设置的权限，请重新登录")
            .with_code("insufficient_scope"));
    }
    Ok(())
}

fn device_access(session: &Session) -> NativeResult<()> {
    readable(session)?;
    if !session.is_website() {
        return Err(NativeError::invalid("登录设备管理需要账号密码登录，当前会话不支持该操作"));
    }
    Ok(())
}

call_session!(Java_dev_fishpi_mobile_data_SecurityNative_devices, _e, owner, session => {
    device_access(&session)?;
    let security = session.security();
    let devices = security.website_devices().await?;
    let rows: Vec<Value> = devices
        .iter()
        .map(|device| {
            json!({
                "id": device.id(),
                "label": device.label(),
                "lastActiveAt": device.last_active_at(),
                "current": device.is_current(),
            })
        })
        .collect();
    Ok(json!({"list": rows}))
});

call_session!(Java_dev_fishpi_mobile_data_SecurityNative_revokeDevice, env, owner, session, id: str => {
    device_access(&session)?;
    let security = session.security();
    let devices = security.website_devices().await?;
    let device = devices
        .iter()
        .find(|device| device.id() == id.as_str())
        .ok_or_else(|| NativeError::invalid("设备列表已变化，请刷新后重试"))?;
    device.confirm_sign_out().await?;
    Ok(json!({"id": id}))
});

call_session!(Java_dev_fishpi_mobile_data_SecurityNative_mfaStatus, _e, owner, session => {
    readable(&session)?;
    let status = session.security().mfa_status().await?;
    Ok(json!({"enabled": status.enabled}))
});

call_session!(Java_dev_fishpi_mobile_data_SecurityNative_prepareMfa, env, owner, session, key: str, password: str, totp: jstr => {
    let totp = optional_totp(env, &totp)?;
    let proof = CurrentProof::new(&password, totp.as_deref())?;
    writable(&session)?;
    if !table().get(&owner).is_some_and(|entry| entry.key == key) {
        return Err(stale());
    }
    let preparation = session.security().prepare_mfa(&proof).await?;
    let expiry = match preparation.expires_at() {
        seconds @ 1..=9_999_999_999 => Duration::from_secs(seconds),
        millis => Duration::from_millis(millis),
    };
    let now = SystemTime::now().duration_since(UNIX_EPOCH).map_err(|_| stale())?;
    let ttl = expiry.saturating_sub(now).min(PREPARATION_LIFETIME);
    if ttl.is_zero() {
        return Err(stale());
    }
    let deadline = Instant::now() + ttl;
    let response = json!({
        "secret": preparation.secret(),
        "otpauthUri": preparation.otpauth_uri(),
        "expiresAt": (now + ttl).as_millis() as u64,
    });
    let mut records = table();
    let entry = records.get_mut(&owner).filter(|entry| entry.key == key).ok_or_else(stale)?;
    entry.prepared = Some((preparation, deadline));
    tokio::spawn(async move {
        tokio::time::sleep_until(deadline.into()).await;
        forget(owner, &key);
    });
    Ok(response)
});

call_session!(Java_dev_fishpi_mobile_data_SecurityNative_enableMfa, env, owner, session, key: jstr, code: jstr, password: jstr, totp: jstr => {
    let binding = text(env, &key)?;
    let key = IdempotencyKey::new(&binding)?;
    let code = text(env, &code)?;
    let password = text(env, &password)?;
    let totp = optional_totp(env, &totp)?;
    let proof = CurrentProof::new(&password, totp.as_deref())?;
    writable(&session)?;
    if code.len() != 6 || !code.bytes().all(|b| b.is_ascii_digit()) {
        return Err(NativeError::invalid("请输入 6 位动态验证码"));
    }
    let change = {
        let records = table();
        let (preparation, _) = records.get(&owner)
            .filter(|entry| entry.key == binding)
            .and_then(|entry| entry.prepared.as_ref())
            .filter(|(_, deadline)| Instant::now() < *deadline)
            .ok_or_else(stale)?;
        preparation.enable(key, &code)?
    };
    let status = session.security().confirm_enable_mfa(&change, &proof).await?;
    forget(owner, &binding);
    Ok(json!({"enabled": status.enabled}))
});

call_session!(Java_dev_fishpi_mobile_data_SecurityNative_disableMfa, env, owner, session, key: jstr, password: jstr, totp: jstr => {
    let key = IdempotencyKey::new(&text(env, &key)?)?;
    let password = text(env, &password)?;
    let totp = optional_totp(env, &totp)?;
    let proof = CurrentProof::new(&password, totp.as_deref())?;
    writable(&session)?;
    let change = DisableMfa::new(key);
    let status = session.security().confirm_disable_mfa(&change, &proof).await?;
    release_owner(owner);
    Ok(json!({"enabled": status.enabled}))
});
