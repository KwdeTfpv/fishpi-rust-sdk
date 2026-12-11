use std::{
    collections::HashMap,
    sync::{Arc, LazyLock, Mutex, MutexGuard},
    time::{Duration, Instant},
};

use crate::accounts::{NativeError, NativeResult, text};
use fishpi_sdk::{
    IdempotencyKey, Session,
    security::{CurrentProof, DisableMfa, MfaPreparation},
};
use jni::{
    JNIEnv,
    objects::JString,
};
use serde_json::{Value, json};

const PREPARATION_LIFETIME: Duration = Duration::from_secs(600);

struct Prepared {
    preparation: MfaPreparation,
    created: Instant,
}

static PREPARATIONS: LazyLock<Mutex<HashMap<i64, Arc<Prepared>>>> =
    LazyLock::new(|| Mutex::new(HashMap::new()));

fn table() -> MutexGuard<'static, HashMap<i64, Arc<Prepared>>> {
    PREPARATIONS
        .lock()
        .unwrap_or_else(|poisoned| poisoned.into_inner())
}

fn forget(owner: i64) {
    table().remove(&owner);
}

fn prepared(owner: i64) -> NativeResult<Arc<Prepared>> {
    let mut table = table();
    if let Some(entry) = table.get(&owner) {
        if entry.created.elapsed() < PREPARATION_LIFETIME {
            return Ok(Arc::clone(entry));
        }
    }
    if table.remove(&owner).is_some() {
        return Err(NativeError::invalid("验证器密钥已过期，请重新获取"));
    }
    Err(NativeError::invalid("请先获取验证器密钥"))
}

fn optional_totp(env: &mut JNIEnv, value: &JString) -> NativeResult<Option<String>> {
    let totp = text(env, value)?;
    if totp.is_empty() {
        return Ok(None);
    }
    if totp.len() != 6 || !totp.bytes().all(|b| b.is_ascii_digit()) {
        return Err(NativeError::invalid("动态验证码必须是 6 位数字"));
    }
    Ok(Some(totp))
}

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

call_session!(Java_dev_fishpi_mobile_data_SecurityNative_prepareMfa, env, owner, session, password: str, totp: jstr => {
    let totp = optional_totp(env, &totp)?;
    let proof = CurrentProof::new(&password, totp.as_deref())?;
    writable(&session)?;
    let preparation = session.security().prepare_mfa(&proof).await?;
    let response = json!({
        "secret": preparation.secret(),
        "otpauthUri": preparation.otpauth_uri(),
        "expiresAt": preparation.expires_at(),
    });
    table().insert(
        owner,
        Arc::new(Prepared {
            preparation,
            created: Instant::now(),
        }),
    );
    Ok(response)
});

call_session!(Java_dev_fishpi_mobile_data_SecurityNative_enableMfa, env, owner, session, key: jstr, code: jstr, password: jstr, totp: jstr => {
    let key = IdempotencyKey::new(&text(env, &key)?)?;
    let code = text(env, &code)?;
    let password = text(env, &password)?;
    let totp = optional_totp(env, &totp)?;
    let proof = CurrentProof::new(&password, totp.as_deref())?;
    writable(&session)?;
    if code.len() != 6 || !code.bytes().all(|b| b.is_ascii_digit()) {
        return Err(NativeError::invalid("请输入 6 位动态验证码"));
    }
    let entry = prepared(owner)?;
    let change = entry.preparation.enable(key, &code)?;
    let status = session.security().confirm_enable_mfa(&change, &proof).await?;
    forget(owner);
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
    forget(owner);
    Ok(json!({"enabled": status.enabled}))
});
