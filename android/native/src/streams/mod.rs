pub(crate) mod chat;
mod snapshot;
mod worker;

use crate::accounts::{NativeError, NativeResult, reply, run, with_session};
use fishpi_sdk::realtime::Channel;
use jni::{
    JNIEnv,
    objects::{JObject, JString},
    sys::{jboolean, jint, jlong, jstring},
};
use serde_json::{Value, json};
use std::{
    collections::HashMap,
    sync::{
        Arc, Mutex, OnceLock,
        atomic::{AtomicI64, Ordering},
    },
};
use tokio::{
    sync::{mpsc, watch},
    task::AbortHandle,
};

struct Stream {
    owner: i64,
    frames: tokio::sync::Mutex<mpsc::Receiver<NativeResult<Value>>>,
    refresh: mpsc::Sender<()>,
    presence: Option<watch::Sender<Option<bool>>>,
    worker: AbortHandle,
}

type Registry = Mutex<HashMap<i64, Arc<Stream>>>;
fn registry() -> &'static Registry {
    static REGISTRY: OnceLock<Registry> = OnceLock::new();
    REGISTRY.get_or_init(Mutex::default)
}
fn lookup(handle: i64) -> NativeResult<Arc<Stream>> {
    registry()
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .get(&handle)
        .cloned()
        .ok_or_else(|| NativeError::invalid("订阅已关闭"))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_fishpi_mobile_data_StreamNative_open(
    mut env: JNIEnv,
    _: JObject,
    owner: jlong,
    kind: jint,
    article: JString,
) -> jstring {
    let mut allocated = None;
    let response = reply(&mut env, |env| {
        let channel = match (kind, article.is_null()) {
            (1, true) => Channel::Chat,
            (2, true) => Channel::Messages,
            (3, true) => Channel::Notifications,
            (4, true) => Channel::Breezemoons,
            (5, false) => {
                let id = crate::accounts::text(env, &article)?;
                if id.is_empty() || !id.bytes().all(|c| c.is_ascii_digit()) {
                    return Err(NativeError::invalid("文章编号无效"));
                }
                Channel::Article(id)
            }
            _ => return Err(NativeError::invalid("订阅频道与参数不匹配")),
        };
        static NEXT: AtomicI64 = AtomicI64::new(1);
        let id = NEXT
            .fetch_update(Ordering::Relaxed, Ordering::Relaxed, |n| n.checked_add(1))
            .map_err(|_| NativeError::internal())?;
        let (out, frames) = mpsc::channel(4);
        let (refresh, requests) = mpsc::channel(1);
        let (presence, desired) = watch::channel(None);
        let presence = (channel == Channel::Chat).then_some(presence);
        let runtime = crate::runtime::shared_runtime().map_err(|_| NativeError::internal())?;
        let mut registry = registry().lock().unwrap_or_else(|e| e.into_inner());
        crate::accounts::ensure_active(owner)?;
        let worker = runtime
            .spawn(async move {
                let result = with_session(owner, |session| {
                    worker::serve(session, channel, &out, requests, desired)
                })
                .await;
                if let Err(error) = result {
                    let _ = out.send(Err(error)).await;
                }
            })
            .abort_handle();
        let stream = Stream {
            owner,
            frames: frames.into(),
            refresh,
            presence,
            worker,
        };
        registry.insert(id, Arc::new(stream));
        allocated = Some(id);
        Ok(json!({"handle":id}))
    });
    if response.is_null()
        && let Some(id) = allocated
    {
        close(id);
    }
    response
}

call!(Java_dev_fishpi_mobile_data_StreamNative_next, _e, id => {
    let stream = lookup(id)?;
    run(with_session(stream.owner, |_| async {
        stream
            .frames
            .lock()
            .await
            .recv()
            .await
            .ok_or_else(|| NativeError::invalid("实时订阅已结束"))?
    }))
});

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_fishpi_mobile_data_StreamNative_refresh(
    _: JNIEnv,
    _: JObject,
    id: jlong,
) -> jboolean {
    lookup(id).is_ok_and(|s| {
        !matches!(
            s.refresh.try_send(()),
            Err(mpsc::error::TrySendError::Closed(()))
        )
    }) as jboolean
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_fishpi_mobile_data_StreamNative_presence(
    _: JNIEnv,
    _: JObject,
    id: jlong,
    active: jboolean,
) -> jboolean {
    lookup(id).is_ok_and(|s| {
        s.presence
            .as_ref()
            .is_some_and(|tx| tx.send(Some(active != 0)).is_ok())
    }) as jboolean
}

pub(crate) fn release_owner(owner: i64) {
    registry()
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .retain(|_, stream| {
            if stream.owner != owner {
                return true;
            }
            stream.worker.abort();
            false
        });
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_fishpi_mobile_data_StreamNative_close(
    _: JNIEnv,
    _: JObject,
    id: jlong,
) {
    close(id);
}

fn close(id: i64) {
    if let Some(stream) = registry()
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .remove(&id)
    {
        stream.worker.abort();
    }
}
