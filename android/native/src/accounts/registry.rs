use super::{NativeError, NativeResult, NativeStore};
use fishpi_sdk::{Error, Session};
use std::{
    collections::HashMap,
    future::Future,
    sync::{Arc, LazyLock, Mutex, MutexGuard},
};
use tokio::sync::watch;

#[derive(Copy, Clone, PartialEq)]
enum Phase {
    Active,
    LoggingOut,
    Released,
}

struct Entry {
    user_id: Arc<str>,
    session: Session,
    phase: watch::Sender<Phase>,
    lifetime: watch::Receiver<()>,
}

struct Registry {
    last: i64,
    entries: HashMap<i64, Arc<Entry>>,
    observers: HashMap<i64, tokio::task::JoinHandle<()>>,
    draining: HashMap<Arc<str>, Vec<watch::Receiver<()>>>,
    restoring: HashMap<Arc<str>, watch::Sender<()>>,
}

static REGISTRY: LazyLock<Mutex<Registry>> = LazyLock::new(|| {
    Mutex::new(Registry {
        last: 0,
        entries: HashMap::new(),
        observers: HashMap::new(),
        draining: HashMap::new(),
        restoring: HashMap::new(),
    })
});

fn state() -> MutexGuard<'static, Registry> {
    REGISTRY.lock().unwrap_or_else(|poison| poison.into_inner())
}

impl Registry {
    fn prune(&mut self) {
        self.draining.retain(|_, callbacks| {
            callbacks.retain(|receiver| receiver.has_changed().is_ok());
            !callbacks.is_empty()
        });
    }
}

pub(super) struct RestorePermit(Arc<str>);

impl Drop for RestorePermit {
    fn drop(&mut self) {
        state().restoring.remove(&self.0);
    }
}

pub(super) async fn ready_to_restore(user_id: &str) -> NativeResult<RestorePermit> {
    let deadline = tokio::time::Instant::now() + std::time::Duration::from_secs(35);
    loop {
        let mut pending = {
            let mut registry = state();
            registry.prune();
            if registry
                .entries
                .values()
                .any(|entry| entry.user_id.as_ref() == user_id)
            {
                return Err(NativeError::invalid("此账号已有活动会话").with_code("session_active"));
            }
            if let Some(previous) = registry.restoring.get(user_id) {
                previous.subscribe()
            } else if let Some(drain) = registry.draining.get(user_id).and_then(|list| list.first())
            {
                drain.clone()
            } else {
                let id: Arc<str> = Arc::from(user_id);
                registry.restoring.insert(id.clone(), watch::channel(()).0);
                return Ok(RestorePermit(id));
            }
        };
        if tokio::time::timeout_at(deadline, pending.changed())
            .await
            .is_err()
        {
            return Err(NativeError::invalid("此账号上一操作尚未结束，请稍后重试")
                .with_code("session_busy"));
        }
    }
}

pub(super) fn register(session: Session, user_id: &str, store: &NativeStore) -> NativeResult<i64> {
    let mut registry = state();
    registry.prune();
    let handle = registry
        .last
        .checked_add(1)
        .ok_or_else(NativeError::internal)?;
    registry.last = handle;
    registry.entries.insert(
        handle,
        Arc::new(Entry {
            user_id: Arc::from(user_id),
            session,
            phase: watch::channel(Phase::Active).0,
            lifetime: store.lifetime(),
        }),
    );
    Ok(handle)
}

pub(super) fn release(handle: i64) {
    let (removed, observer) = {
        let mut registry = state();
        registry.prune();
        let observer = registry.observers.remove(&handle);
        let entry = registry.entries.remove(&handle).inspect(|entry| {
            entry.phase.send_replace(Phase::Released);
            registry
                .draining
                .entry(entry.user_id.clone())
                .or_default()
                .push(entry.lifetime.clone());
        });
        (entry, observer)
    };
    if let Some(observer) = observer {
        observer.abort();
    }
    if removed.is_some() {
        crate::security::release_owner(handle);
        crate::mobile_scan::release_owner(handle);
        crate::room_messages::release_owner(handle);
        crate::streams::release_owner(handle);
    }
    drop(removed);
}

fn busy() -> NativeError {
    NativeError::invalid("退出操作正在进行").with_code("logout_in_progress")
}

fn active(handle: i64) -> NativeResult<(Arc<Entry>, watch::Receiver<Phase>)> {
    let registry = state();
    let entry = registry
        .entries
        .get(&handle)
        .ok_or_else(NativeError::expired)?;
    let receiver = entry.phase.subscribe();
    if *receiver.borrow() != Phase::Active {
        return Err(busy());
    }
    if entry.session.is_ended() {
        return Err(NativeError::expired());
    }
    Ok((entry.clone(), receiver))
}

pub(super) fn watch(
    handle: i64,
    observer: super::observer::Observer,
    runtime: &tokio::runtime::Runtime,
) -> bool {
    let previous = {
        let mut registry = state();
        let Some(entry) = registry.entries.get(&handle) else {
            return false;
        };
        let session = entry.session.clone();
        let task = runtime.spawn(async move {
            session.wait_ended().await;
            drop(session);
            observer.notify(handle);
        });
        registry.observers.insert(handle, task)
    };
    if let Some(previous) = previous {
        previous.abort();
    }
    true
}

pub(super) fn unwatch(handle: i64) {
    let task = state().observers.remove(&handle);
    if let Some(task) = task {
        task.abort();
    }
}

pub(super) fn is_ended(handle: i64) -> bool {
    state()
        .entries
        .get(&handle)
        .is_none_or(|entry| entry.session.is_ended())
}

pub(crate) fn ensure_active(handle: i64) -> NativeResult<()> {
    active(handle).map(|_| ())
}

async fn invoke<T, F, Fut>(handle: i64, action: F) -> NativeResult<T>
where
    F: FnOnce(Session, Arc<str>) -> Fut,
    Fut: Future<Output = NativeResult<T>>,
{
    let (entry, mut receiver) = active(handle)?;
    tokio::select! {
        biased;
        _ = receiver.changed() => Err(match *receiver.borrow() {
            Phase::Released => NativeError::expired(),
            _ => busy(),
        }),
        result = async { action(entry.session.clone(), entry.user_id.clone()).await } => result,
    }
}

pub(crate) async fn with_session<T, F, Fut>(handle: i64, action: F) -> NativeResult<T>
where
    F: FnOnce(Session) -> Fut,
    Fut: Future<Output = NativeResult<T>>,
{
    invoke(handle, |session, _| action(session)).await
}

pub(super) async fn current(handle: i64) -> NativeResult<serde_json::Value> {
    invoke(handle, |session, id| async move {
        let profile = super::identity::read(&session, Some(&id)).await?;
        Ok(super::identity::user(&profile))
    })
    .await
}

pub(super) async fn logout(handle: i64) -> NativeResult<()> {
    let entry = {
        let registry = state();
        let entry = registry
            .entries
            .get(&handle)
            .ok_or_else(|| NativeError::expired().logout_outcome(false, "本地会话已失效"))?;
        if *entry.phase.borrow() != Phase::Active {
            return Err(busy());
        }
        entry.phase.send_replace(Phase::LoggingOut);
        entry.clone()
    };
    match entry.session.logout().await {
        Ok(()) => {
            release(handle);
            Ok(())
        }
        Err(err) => {
            let retained = !entry.session.is_ended() && {
                let registry = state();
                let present = registry.entries.contains_key(&handle);
                if present {
                    entry.phase.send_replace(Phase::Active);
                }
                present
            };
            let message = if retained {
                "服务未接受退出请求，会话仍保留"
            } else {
                release(handle);
                match &err {
                    Error::CredentialStore(_) => "本地凭据状态需核对，未确认退出",
                    Error::SessionExpired => "本地会话已失效",
                    _ => "本地会话已释放，远端退出未确认",
                }
            };
            Err(NativeError::from(err).logout_outcome(retained, message))
        }
    }
}
