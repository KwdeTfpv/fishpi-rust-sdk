use crate::accounts::{NativeError, NativeResult, run, with_session};
use fishpi_sdk::Session;
use jni::{JNIEnv, objects::JObject, sys::jlong};
use std::{
    collections::HashMap,
    future::Future,
    sync::{
        LazyLock, Mutex,
        atomic::{AtomicI64, Ordering},
    },
};
use tokio::sync::watch;

static NEXT: AtomicI64 = AtomicI64::new(1);
static REQUESTS: LazyLock<Mutex<HashMap<i64, watch::Sender<bool>>>> =
    LazyLock::new(Default::default);

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_fishpi_mobile_data_DirectMessagesNative_reserve(
    _: JNIEnv,
    _: JObject,
) -> jlong {
    let Ok(mut requests) = REQUESTS.lock() else {
        return 0;
    };
    let Ok(id) = NEXT.fetch_update(Ordering::Relaxed, Ordering::Relaxed, |n| n.checked_add(1))
    else {
        return 0;
    };
    requests.insert(id, watch::channel(false).0);
    id
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_fishpi_mobile_data_DirectMessagesNative_finish(
    _: JNIEnv,
    _: JObject,
    id: jlong,
) {
    if let Ok(mut requests) = REQUESTS.lock() {
        if let Some(cancel) = requests.remove(&id) {
            cancel.send_replace(true);
        }
    }
}

pub(super) fn perform<T, F, Fut>(handle: i64, id: i64, action: F) -> NativeResult<T>
where
    F: FnOnce(Session) -> Fut,
    Fut: Future<Output = NativeResult<T>>,
{
    let mut cancel = REQUESTS
        .lock()
        .map_err(|_| NativeError::internal())?
        .get(&id)
        .ok_or_else(|| NativeError::invalid("请求已取消"))?
        .subscribe();
    run(async move {
        tokio::select! {
            biased;
            _ = cancel.wait_for(|done| *done) => Err(NativeError::invalid("请求已取消")),
            result = with_session(handle, action) => result,
        }
    })
}
