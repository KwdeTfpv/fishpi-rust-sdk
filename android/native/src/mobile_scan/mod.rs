mod flows;

use crate::accounts::{NativeResult, NativeStore, account_reply, reply, run, text};
use flows::WebsiteAction;
pub(crate) use flows::release_owner;
use jni::{
    JNIEnv,
    objects::{JObject, JString},
    sys::{jboolean, jlong, jstring},
};

fn open_reply(
    env: &mut JNIEnv,
    issuer: bool,
    open: impl FnOnce(&mut JNIEnv) -> NativeResult<i64>,
) -> jstring {
    let mut handle = None;
    let response = reply(env, |env| {
        let next = open(env)?;
        handle = Some(next);
        Ok(serde_json::json!({"flow":next}))
    });
    if response.is_null()
        && let Some(handle) = handle
    {
        flows::close(handle, issuer);
    }
    response
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_fishpi_mobile_data_account_ScanNative_openApp(
    mut env: JNIEnv,
    _: JObject,
    payload: JString,
) -> jstring {
    open_reply(&mut env, false, |env| {
        flows::open_app(&text(env, &payload)?)
    })
}

call!(Java_dev_fishpi_mobile_data_account_ScanNative_claim, _e, flow => {
    run(flows::claim(flow))
});

call!(Java_dev_fishpi_mobile_data_account_ScanNative_appStatus, _e, flow => {
    run(flows::app_status(flow))
});

call!(Java_dev_fishpi_mobile_data_account_ScanNative_confirmAccount, env, flow, reviewed: jstr => {
    run(flows::app_decide(flow, Some(text(env, &reviewed)?)))
});

call!(Java_dev_fishpi_mobile_data_account_ScanNative_denyApp, _e, flow => {
    run(flows::app_decide(flow, None))
});

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_fishpi_mobile_data_account_ScanNative_exchange(
    mut env: JNIEnv,
    _: JObject,
    flow: jlong,
    slot: JObject,
) -> jstring {
    account_reply(&mut env, |env| {
        run(flows::exchange(flow, NativeStore::new(env, &slot)?))
    })
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_fishpi_mobile_data_account_ScanNative_openWebsite(
    mut env: JNIEnv,
    _: JObject,
    owner: jlong,
) -> jstring {
    open_reply(&mut env, true, |_| run(flows::open_website(owner)))
}

call!(Java_dev_fishpi_mobile_data_account_ScanNative_createRequest, _e, owner, flow: long => {
    run(flows::website(owner, flow, WebsiteAction::Create))
});

call!(Java_dev_fishpi_mobile_data_account_ScanNative_websiteStatus, _e, owner, flow: long => {
    run(flows::website(owner, flow, WebsiteAction::Status))
});

call!(Java_dev_fishpi_mobile_data_account_ScanNative_websiteDecision, _e, owner, flow: long, approve: flag => {
    let action = if approve != 0 {
        WebsiteAction::Approve
    } else {
        WebsiteAction::Deny
    };
    run(flows::website(owner, flow, action))
});

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_fishpi_mobile_data_account_ScanNative_close(
    _: JNIEnv,
    _: JObject,
    flow: jlong,
    issuer: jboolean,
) {
    flows::close(flow, issuer != 0);
}
