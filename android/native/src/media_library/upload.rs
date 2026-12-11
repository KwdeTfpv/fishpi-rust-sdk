use crate::accounts::{NativeError, NativeResult, ensure_active};
use fishpi_sdk::uploads::UploadFile;
use futures_util::stream;
use jni::{
    JNIEnv, JavaVM,
    objects::{GlobalRef, JByteArray, JObject, JValue},
    sys::{jint, jlong},
};
use reqwest::{Body, Url};
use serde_json::json;
use std::{
    collections::HashMap,
    io,
    sync::{
        Arc, LazyLock, Mutex,
        atomic::{AtomicI32, Ordering},
    },
};
use tokio::sync::watch;

const LIMIT: u64 = 20 * 1024 * 1024;
struct Transfer {
    phase: AtomicI32,
    stop: watch::Sender<bool>,
}
type Transfers = HashMap<(i64, i64), Arc<Transfer>>;
static TRANSFERS: LazyLock<Mutex<Transfers>> = LazyLock::new(Mutex::default);

call!(Java_dev_fishpi_mobile_data_MediaLibraryNative_openUpload, _e, handle, id: long => {
    ensure_active(handle)?;
    let mut entries = TRANSFERS.lock().map_err(|_| NativeError::internal())?;
    let slot = entries.entry((handle, id));
    if let std::collections::hash_map::Entry::Vacant(slot) = slot {
        slot.insert(Arc::new(Transfer {
            phase: AtomicI32::new(-2),
            stop: watch::channel(false).0,
        }));
        Ok(json!({}))
    } else {
        Err(NativeError::invalid("重复的上传任务"))
    }
});

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_fishpi_mobile_data_MediaLibraryNative_closeUpload(
    _: JNIEnv,
    _: JObject,
    handle: jlong,
    id: jlong,
) {
    if let Ok(mut entries) = TRANSFERS.lock() {
        if let Some(task) = entries.remove(&(handle, id)) {
            task.stop.send_replace(true);
        }
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_fishpi_mobile_data_MediaLibraryNative_uploadProgress(
    _: JNIEnv,
    _: JObject,
    handle: jlong,
    id: jlong,
) -> jint {
    TRANSFERS
        .lock()
        .ok()
        .and_then(|s| {
            s.get(&(handle, id))
                .map(|t| t.phase.load(Ordering::Acquire))
        })
        .unwrap_or(-3)
}

call_session!(Java_dev_fishpi_mobile_data_MediaLibraryNative_upload, env, handle, session, id: long, input: obj, len: long, name: str, mime: str => {
    let task = TRANSFERS
        .lock()
        .map_err(|_| NativeError::internal())?
        .get(&(handle, id))
        .cloned()
        .ok_or_else(NativeError::expired)?;
    if task
        .phase
        .compare_exchange(-2, -1, Ordering::AcqRel, Ordering::Acquire)
        .is_err()
        || input.is_null()
        || len <= 0
        || len as u64 > LIMIT
    {
        return Err(NativeError::invalid("上传任务状态无效"));
    }
    let input = env
        .new_global_ref(input)
        .map_err(|_| NativeError::internal())?;
    let vm = env.get_java_vm().map_err(|_| NativeError::internal())?;
    let len = len as u64;
    let mut stop = task.stop.subscribe();
    tokio::select! { biased;
        _ = stop.wait_for(|v| *v) => Err(NativeError::invalid("上传已取消")),
        result = async {
            let ticket = session.upload_ticket().await?;
            let body = body(vm, input, len, task.clone());
            let part = UploadFile::stream(&name, &mime, body, Some(len))?;
            if std::time::Instant::now() >= ticket.expires_at() {
                return Err(NativeError::invalid("上传票据已过期，请重新申请"));
            }
            task.phase.store(0, Ordering::Release);
            let mut receipt = ticket.upload(vec![part]).await?;
            if receipt.failed.iter().any(|s| s == &name) { return Ok(json!({"rejected":true})); }
            let raw = receipt.uploaded.remove(&name).ok_or_else(|| NativeError::protocol("未收到文件地址"))?;
            Ok(json!({"url":image_url(&raw)?}))
        } => result,
    }
});

fn body(vm: JavaVM, input: GlobalRef, len: u64, task: Arc<Transfer>) -> Body {
    Body::wrap_stream(stream::try_unfold(
        (vm, input, 0u64),
        move |(vm, input, count)| {
            let task = task.clone();
            async move {
                if count == len {
                    return Ok::<_, io::Error>(None);
                }
                let size = (len - count).min(64 * 1024) as i32;
                let (vm, input, buf) = tokio::task::spawn_blocking(move || {
                    let bytes = {
                        let mut env = vm
                            .attach_current_thread()
                            .map_err(|_| io::Error::other("attachment unavailable"))?;
                        let read = env.with_local_frame(4, |env| -> jni::errors::Result<Vec<u8>> {
                            let buffer: JByteArray = env.new_byte_array(size)?;
                            let n = env
                                .call_method(
                                    input.as_obj(),
                                    "read",
                                    "([B)I",
                                    &[JValue::Object(buffer.as_ref())],
                                )?
                                .i()?;
                            if !(1..=size).contains(&n) {
                                return Ok(Vec::new());
                            }
                            let mut bytes = env.convert_byte_array(buffer)?;
                            bytes.truncate(n as usize);
                            Ok(bytes)
                        });
                        if read.is_err() {
                            let _ = env.exception_clear();
                        }
                        read.map_err(|_| io::Error::other("attachment unavailable"))?
                    };
                    Ok::<_, io::Error>((vm, input, bytes))
                })
                .await
                .map_err(|_| io::Error::other("attachment reader stopped"))??;
                if buf.is_empty() {
                    return Err(io::ErrorKind::UnexpectedEof.into());
                }
                let next = count + buf.len() as u64;
                task.phase
                    .store((next * 100 / len) as i32, Ordering::Release);
                Ok(Some((buf, (vm, input, next))))
            }
        },
    ))
}

fn image_url(raw: &str) -> NativeResult<String> {
    let invalid = || NativeError::protocol("上传返回了无效地址");
    if raw
        .chars()
        .any(|c| c.is_control() || c.is_whitespace() || c == '\\')
    {
        return Err(invalid());
    }
    let url = Url::parse(raw).map_err(|_| invalid())?;
    if url.scheme() != "https"
        || !url.has_host()
        || !url.username().is_empty()
        || url.password().is_some()
        || url.fragment().is_some()
    {
        return Err(invalid());
    }
    Ok(url
        .as_str()
        .replace('(', "%28")
        .replace(')', "%29")
        .replace('<', "%3C")
        .replace('>', "%3E"))
}
