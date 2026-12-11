use super::{NativeError, NativeResult, registry};
use fishpi_sdk::FishPi;
use jni::{JNIEnv, objects::JString, sys::jstring};
use serde_json::{Value, json};
use std::{
    future::Future,
    panic::{AssertUnwindSafe, catch_unwind},
    sync::OnceLock,
};

pub(crate) fn api() -> NativeResult<&'static FishPi> {
    static API: OnceLock<FishPi> = OnceLock::new();
    if let Some(api) = API.get() {
        return Ok(api);
    }
    let _ = API.set(FishPi::new()?);
    API.get().ok_or_else(NativeError::internal)
}

pub(crate) fn run<T>(future: impl Future<Output = NativeResult<T>>) -> NativeResult<T> {
    let runtime = crate::runtime::shared_runtime().map_err(|_| NativeError::internal())?;
    runtime.block_on(future)
}

pub(crate) fn text(env: &mut JNIEnv, value: &JString) -> NativeResult<String> {
    if value.is_null() {
        return Err(NativeError::invalid("缺少必要参数"));
    }
    let input = env
        .get_string(value)
        .map_err(|_| NativeError::invalid("无法读取字符串参数"))?;
    cesu8::from_java_cesu8(input.to_bytes())
        .map(|text| text.into_owned())
        .map_err(|_| NativeError::invalid("字符串包含无效字符"))
}

fn deliver(
    env: &mut JNIEnv,
    account: bool,
    action: impl FnOnce(&mut JNIEnv) -> NativeResult<Value>,
) -> jstring {
    let result = catch_unwind(AssertUnwindSafe(|| action(env)))
        .unwrap_or_else(|_| Err(NativeError::internal()));
    if env.exception_check().unwrap_or(true) {
        let _ = env.exception_clear();
    }
    let (envelope, new_handle) = match result {
        Ok(data) => {
            let handle = if account {
                data.get("handle").and_then(Value::as_i64)
            } else {
                None
            };
            (json!({"ok":true,"data":data}), handle)
        }
        Err(error) => (json!({"ok":false,"error":error.json()}), None),
    };
    match env.new_string(envelope.to_string()) {
        Ok(value) => value.into_raw(),
        Err(_) => {
            if let Some(handle) = new_handle {
                registry::release(handle);
            }
            if env.exception_check().unwrap_or(true) {
                let _ = env.exception_clear();
            }
            let _ = env.throw_new("java/lang/IllegalStateException", "无法传回本地结果");
            std::ptr::null_mut()
        }
    }
}

pub(crate) fn reply(
    env: &mut JNIEnv,
    action: impl FnOnce(&mut JNIEnv) -> NativeResult<Value>,
) -> jstring {
    deliver(env, false, action)
}

pub(crate) fn account_reply(
    env: &mut JNIEnv,
    action: impl FnOnce(&mut JNIEnv) -> NativeResult<Value>,
) -> jstring {
    deliver(env, true, action)
}
