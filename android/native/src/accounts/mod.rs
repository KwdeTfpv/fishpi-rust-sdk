mod bridge;
mod error;
mod identity;
mod observer;
mod registry;
mod slot;

pub(crate) use bridge::{account_reply, api, reply, run, text};
pub(crate) use error::{NativeError, NativeResult};
pub(crate) use identity::adopt_exchanged;
pub(crate) use registry::{ensure_active, with_session};
pub(crate) use slot::NativeStore;

use fishpi_sdk::{LoginOutcome, PasswordLogin};
use jni::{
    JNIEnv,
    objects::{JObject, JString},
    sys::{jboolean, jlong, jstring},
};
use serde_json::{Value, json};
use std::sync::Arc;

pub(crate) fn optional_totp(env: &mut JNIEnv, value: &JString) -> NativeResult<Option<String>> {
    let totp = text(env, value)?;
    if totp.is_empty() {
        return Ok(None);
    }
    if totp.len() != 6 || !totp.bytes().all(|b| b.is_ascii_digit()) {
        return Err(NativeError::invalid("动态验证码必须是 6 位数字"));
    }
    Ok(Some(totp))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_fishpi_mobile_data_account_AccountNative_password(
    mut env: JNIEnv,
    _object: JObject,
    slot: JObject,
    name: JString,
    password: JString,
    mfa: JString,
    device_id: JString,
) -> jstring {
    account_reply(&mut env, |env| {
        let store = NativeStore::new(env, &slot)?;
        let name = text(env, &name)?;
        let password = text(env, &password)?;
        let mfa = if mfa.is_null() {
            None
        } else {
            Some(text(env, &mfa)?)
        };
        let device_id = text(env, &device_id)?;
        run(async {
            let login = PasswordLogin {
                name_or_email: &name,
                password: &password,
                mfa_code: mfa.as_deref(),
                device_id: Some(&device_id),
            };
            match api()?.login_with_store(login, store.clone()).await? {
                LoginOutcome::MfaRequired => Err(NativeError::mfa()),
                LoginOutcome::Authenticated(session) => {
                    identity::adopt_fresh(session, None, &store).await
                }
            }
        })
    })
}

enum Source {
    Website,
    OfficialApp,
}

async fn restore(source: Source, store: Arc<NativeStore>, expected: String) -> NativeResult<Value> {
    if expected.trim().is_empty() {
        return Err(NativeError::invalid("缺少待恢复账号的标识"));
    }
    let _permit = registry::ready_to_restore(&expected).await?;
    let session = match source {
        Source::Website => api()?.restore_website_session(store.clone()).await?,
        Source::OfficialApp => {
            api()?
                .restore_delegated_session("fishpi_app_v3", store.clone())
                .await?
        }
    };
    let profile = identity::read(&session, Some(&expected)).await?;
    identity::publish(session, profile, &store)
}

fn restore_reply(env: &mut JNIEnv, slot: &JObject, expected: &JString, source: Source) -> jstring {
    account_reply(env, |env| {
        let store = NativeStore::new(env, slot)?;
        run(restore(source, store, text(env, expected)?))
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_fishpi_mobile_data_account_AccountNative_restore(
    mut env: JNIEnv,
    _object: JObject,
    slot: JObject,
    expected: JString,
) -> jstring {
    restore_reply(&mut env, &slot, &expected, Source::Website)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_fishpi_mobile_data_account_AccountNative_restoreDelegated(
    mut env: JNIEnv,
    _object: JObject,
    slot: JObject,
    expected: JString,
) -> jstring {
    restore_reply(&mut env, &slot, &expected, Source::OfficialApp)
}

call!(Java_dev_fishpi_mobile_data_account_AccountNative_logout, _e, handle => {
    run(async {
        registry::logout(handle).await?;
        Ok(json!({}))
    })
});

call!(Java_dev_fishpi_mobile_data_account_AccountNative_current, _e, handle => {
    run(registry::current(handle))
});

call_session!(Java_dev_fishpi_mobile_data_account_AccountNative_websiteCookies, _e, handle, session => {
    Ok(json!(session.website_cookies().await?))
});

call_session!(Java_dev_fishpi_mobile_data_account_AccountNative_websiteRefresh, _e, handle, session => {
    session.refresh().await?;
    let access_token = session.access_token().await?;
    let cookies = session.website_cookies().await?;
    Ok(json!({"accessToken": access_token, "cookies": cookies}))
});

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_fishpi_mobile_data_account_AccountNative_isEnded(
    _env: JNIEnv,
    _object: JObject,
    handle: jlong,
) -> jboolean {
    registry::is_ended(handle).into()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_fishpi_mobile_data_account_AccountNative_release(
    _env: JNIEnv,
    _object: JObject,
    handle: jlong,
) {
    registry::release(handle)
}
