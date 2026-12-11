use crate::accounts::{
    NativeError, NativeResult, NativeStore, adopt_exchanged, api, ensure_active, with_session,
};
use fishpi_sdk::app_login::{AppLoginScan, LoginState, LoginStatus, WebsiteLoginRequest};
use serde_json::{Value, json};
use std::{
    collections::HashMap,
    sync::{Arc, LazyLock, Mutex},
    time::{SystemTime, UNIX_EPOCH},
};
use tokio::sync::{Mutex as AsyncMutex, OwnedMutexGuard};

struct App {
    scan: AppLoginScan,
    reviewed: Option<String>,
    attempted_exchange: bool,
}

struct Website {
    request: Option<WebsiteLoginRequest>,
    attempted_create: bool,
}

struct Record<T> {
    owner: Option<i64>,
    value: Arc<AsyncMutex<T>>,
}

struct Registry<T> {
    sequence: i64,
    active: HashMap<i64, Record<T>>,
}

impl<T> Registry<T> {
    fn new() -> Self {
        Self {
            sequence: 0,
            active: HashMap::new(),
        }
    }
    fn insert(&mut self, owner: Option<i64>, value: T) -> NativeResult<i64> {
        if let Some(owner) = owner {
            ensure_active(owner)?;
        }
        self.sequence = self
            .sequence
            .checked_add(1)
            .ok_or_else(NativeError::internal)?;
        self.active.insert(
            self.sequence,
            Record {
                owner,
                value: Arc::new(AsyncMutex::new(value)),
            },
        );
        Ok(self.sequence)
    }
}

type Entries<T> = LazyLock<Mutex<Registry<T>>>;
static APPS: Entries<App> = LazyLock::new(|| Mutex::new(Registry::new()));
static WEBSITES: Entries<Website> = LazyLock::new(|| Mutex::new(Registry::new()));

async fn entry<T>(
    registry: &'static Entries<T>,
    id: i64,
    owner: Option<i64>,
) -> NativeResult<OwnedMutexGuard<T>> {
    let missing = || NativeError::invalid("扫码流程已结束或账号不符");
    let value = registry
        .lock()
        .map_err(|_| NativeError::internal())?
        .active
        .get(&id)
        .filter(|r| r.owner == owner)
        .map(|r| r.value.clone())
        .ok_or_else(missing)?;
    let value = value.lock_owned().await;
    if !registry
        .lock()
        .map_err(|_| NativeError::internal())?
        .active
        .contains_key(&id)
    {
        return Err(missing());
    }
    Ok(value)
}

pub(crate) fn release_owner(owner: i64) {
    WEBSITES
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .active
        .retain(|_, value| value.owner != Some(owner));
}

pub(super) fn close(id: i64, issuer: bool) {
    if issuer {
        WEBSITES
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .active
            .remove(&id);
    } else {
        APPS.lock()
            .unwrap_or_else(|e| e.into_inner())
            .active
            .remove(&id);
    }
}

fn status(s: LoginStatus) -> Value {
    let state = match s.state {
        LoginState::Waiting => "waiting",
        LoginState::Claimed => "claimed",
        LoginState::AppConfirmed => "app_confirmed",
        LoginState::WebApproved => "web_approved",
        LoginState::Consumed => "consumed",
        LoginState::Denied => "denied",
    };
    json!({"state":state, "expiresAt": s.expires_at})
}

fn active(s: LoginStatus) -> NativeResult<()> {
    let now = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map_err(|_| NativeError::internal())?
        .as_millis();
    if now >= u128::from(s.expires_at) {
        return Err(NativeError::invalid("二维码已过期"));
    }
    if matches!(s.state, LoginState::Consumed | LoginState::Denied) {
        return Err(NativeError::invalid("扫码请求已结束"));
    }
    Ok(())
}

impl App {
    fn status(&self) -> NativeResult<LoginStatus> {
        self.scan
            .last_status()
            .ok_or_else(|| NativeError::invalid("请先绑定扫码请求"))
    }
    fn snapshot(&self) -> NativeResult<Value> {
        let mut result = status(self.status()?);
        let account = self
            .scan
            .account()
            .ok_or_else(|| NativeError::protocol("缺少目标账号"))?;
        result["account"] =
            json!({"id":account.id,"name":account.user_name,"nickname":account.user_nickname});
        Ok(result)
    }
}

pub(super) fn open_app(payload: &str) -> NativeResult<i64> {
    let scan = api()?.scan_app_login(payload)?;
    APPS.lock().map_err(|_| NativeError::internal())?.insert(
        None,
        App {
            scan,
            reviewed: None,
            attempted_exchange: false,
        },
    )
}

pub(super) async fn claim(id: i64) -> NativeResult<Value> {
    let mut app = entry(&APPS, id, None).await?;
    if app.scan.last_status().is_none() {
        app.scan.claim().await?;
    }
    app.snapshot()
}

pub(super) async fn app_status(id: i64) -> NativeResult<Value> {
    let mut app = entry(&APPS, id, None).await?;
    app.scan.status().await?;
    app.snapshot()
}

pub(super) async fn app_decide(id: i64, reviewed: Option<String>) -> NativeResult<Value> {
    let mut app = entry(&APPS, id, None).await?;
    let s = app.status()?;
    active(s)?;
    if app.attempted_exchange {
        return Err(NativeError::invalid("已经尝试过换码，请重新发码"));
    }
    if let Some(account_id) = reviewed {
        if app.scan.account().is_none_or(|a| a.id != account_id) || s.state != LoginState::Claimed {
            return Err(NativeError::invalid("请先核对当前绑定的账号"));
        }
        app.reviewed = Some(account_id.clone());
        app.scan.confirm_account(&account_id).await?;
    } else {
        app.scan.deny().await?;
    }
    app.snapshot()
}

pub(super) async fn exchange(id: i64, store: Arc<NativeStore>) -> NativeResult<Value> {
    let mut app = entry(&APPS, id, None).await?;
    let s = app.status()?;
    active(s)?;
    let user = app
        .reviewed
        .clone()
        .ok_or_else(|| NativeError::invalid("请先核对账号"))?;
    if s.state != LoginState::WebApproved || app.attempted_exchange {
        return Err(NativeError::invalid("换码需要双端确认且只能提交一次"));
    }
    app.attempted_exchange = true;
    let session = app.scan.exchange_with_store(store.clone()).await?;
    drop(app);
    adopt_exchanged(session, &user, store).await
}

pub(super) async fn open_website(owner: i64) -> NativeResult<i64> {
    with_session(owner, |session| async move {
        if !session.is_website() {
            return Err(NativeError::invalid("只有密码登录的网站会话可以发码"));
        }
        let scopes = session.scopes();
        if !["profile.read", "settings.write"]
            .iter()
            .all(|p| scopes.split_ascii_whitespace().any(|s| s == *p))
        {
            return Err(NativeError::invalid(
                "发码需要 profile.read 和 settings.write 权限",
            ));
        }
        WEBSITES
            .lock()
            .map_err(|_| NativeError::internal())?
            .insert(
                Some(owner),
                Website {
                    request: None,
                    attempted_create: false,
                },
            )
    })
    .await
}

pub(super) enum WebsiteAction {
    Create,
    Status,
    Approve,
    Deny,
}

pub(super) async fn website(owner: i64, id: i64, action: WebsiteAction) -> NativeResult<Value> {
    with_session(owner, |session| async move {
        let mut web = entry(&WEBSITES, id, Some(owner)).await?;
        match action {
            WebsiteAction::Create => {
                if web.attempted_create {
                    return Err(NativeError::invalid("请重新创建扫码请求"));
                }
                web.attempted_create = true;
                web.request = Some(session.create_app_login_request().await?);
            }
            action => {
                let request = web
                    .request
                    .as_mut()
                    .ok_or_else(|| NativeError::invalid("请先创建扫码请求"))?;
                match action {
                    WebsiteAction::Status => {
                        request.status().await?;
                    }
                    WebsiteAction::Approve => {
                        active(request.last_status())?;
                        request.approve().await?;
                    }
                    WebsiteAction::Deny => {
                        active(request.last_status())?;
                        request.deny().await?;
                    }
                    WebsiteAction::Create => unreachable!(),
                }
            }
        }
        let request = web.request.as_ref().ok_or_else(NativeError::internal)?;
        let mut result = status(request.last_status());
        if request.last_status().state == LoginState::Waiting {
            result["qr"] = json!(request.qr_payload());
        }
        Ok(result)
    })
    .await
}
