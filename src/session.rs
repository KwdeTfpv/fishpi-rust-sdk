mod binary;
mod delegated;
mod persistence;
mod request;
mod website;

use crate::{Error, auth::Grant, transport::Transport};
use delegated::DelegatedLogin;
pub use persistence::DelegatedSessionStore;
use persistence::Slot;
pub(crate) use request::checked;
use reqwest::header::HeaderValue;
use std::{
    sync::Arc,
    time::{Duration, Instant, SystemTime},
};
use tokio::sync::{Mutex, OwnedMutexGuard, watch};
use website::WebsiteLogin;
pub use website::{WebsiteBinding, WebsiteCookie, WebsiteSessionStore};

const REFRESH: &str = "/api/v3/auth/refresh";
const LOGOUT: &str = "/api/v3/auth/logout";

#[derive(Clone)]
pub struct Session {
    http: Transport,
    website: bool,
    first_party: bool,
    scope: watch::Sender<Arc<str>>,
    state: Arc<Mutex<Option<Credentials>>>,
    ended: watch::Sender<bool>,
    store: Option<Slot>,
}
struct Access {
    authorization: HeaderValue,
    expires_at: Instant,
}
enum Login {
    Website(WebsiteLogin),
    Delegated(DelegatedLogin),
}
struct Credentials {
    access: Option<Arc<Access>>,
    login: Login,
    record: Option<Vec<u8>>,
}

impl Login {
    fn scope(&self) -> &str {
        match self {
            Self::Website(s) => &s.scope,
            Self::Delegated(s) => &s.scope,
        }
    }
    fn encode(&self, http: &Transport) -> Result<Vec<u8>, Error> {
        match self {
            Self::Website(s) => s.encode(http),
            Self::Delegated(s) => s.encode(),
        }
    }
    fn can_retain(&self, error: &Error) -> bool {
        match self {
            Self::Website(_) => matches!(error.status(), Some(403 | 429 | 503)),
            Self::Delegated(_) => {
                error.code() != Some("invalid_grant")
                    && (error.code() == Some("invalid_scope")
                        || (error.code().is_some()
                            && matches!(error.status(), Some(403 | 429 | 503))))
            }
        }
    }
}

impl Access {
    fn issue(grant: Grant) -> Result<(Arc<Self>, SystemTime), Error> {
        if grant.access_token.is_empty()
            || !grant.access_token.bytes().all(|b| b.is_ascii_graphic())
        {
            return Err(Error::Protocol("invalid access token"));
        }
        let mut authorization = HeaderValue::from_str(&format!("Bearer {}", grant.access_token))
            .map_err(|_| Error::Protocol("invalid access token"))?;
        authorization.set_sensitive(true);
        if grant.expires_in == 0 || grant.refresh_expires_in == 0 {
            return Err(Error::Protocol("invalid token lifetime"));
        }
        let expires_at = Instant::now()
            .checked_add(Duration::from_secs(grant.expires_in))
            .ok_or(Error::Protocol("invalid token lifetime"))?;
        let refresh_until = SystemTime::now()
            .checked_add(Duration::from_secs(grant.refresh_expires_in))
            .ok_or(Error::Protocol("invalid refresh lifetime"))?;
        Ok((
            Arc::new(Self {
                authorization,
                expires_at,
            }),
            refresh_until,
        ))
    }
}

impl Session {
    fn new(http: Transport, credentials: Credentials, store: Option<Slot>) -> Self {
        Self {
            first_party: match &credentials.login {
                Login::Website(_) => true,
                Login::Delegated(s) => s.client_id == "fishpi_app_v3",
            },
            website: matches!(&credentials.login, Login::Website(_)),
            scope: watch::channel(credentials.login.scope().into()).0,
            http,
            store,
            state: Arc::new(Mutex::new(Some(credentials))),
            ended: watch::channel(false).0,
        }
    }
    fn install(
        http: Transport,
        login: Login,
        access: Arc<Access>,
        store: Option<Slot>,
    ) -> Result<Self, Error> {
        let record = store.as_ref().map(|_| login.encode(&http)).transpose()?;
        Slot::exchange(store.as_ref(), None, record.as_deref())?;
        Ok(Self::new(
            http,
            Credentials {
                access: Some(access),
                login,
                record,
            },
            store,
        ))
    }
    pub(crate) fn transport(&self) -> &Transport {
        &self.http
    }
    pub fn scopes(&self) -> Arc<str> {
        self.scope.borrow().clone()
    }
    pub fn is_website(&self) -> bool {
        self.website
    }
    pub fn is_first_party(&self) -> bool {
        self.first_party
    }
    pub fn is_ended(&self) -> bool {
        *self.ended.borrow()
    }
    pub async fn wait_ended(&self) {
        let mut end = self.watch_end();
        let _ = end.wait_for(|ended| *ended).await;
    }
    pub(crate) fn watch_end(&self) -> watch::Receiver<bool> {
        self.ended.subscribe()
    }
    pub(crate) fn socket_url(&self, path: &str) -> Result<reqwest::Url, Error> {
        self.http.realtime_url(path)
    }
    pub async fn refresh(&self) -> Result<(), Error> {
        self.finish_rotation(self.state.clone().lock_owned().await, None)
            .await
            .map(|_| ())
    }
    pub async fn access_token(&self) -> Result<String, Error> {
        let access = self.access(None).await?;
        let value = access
            .authorization
            .to_str()
            .map_err(|_| Error::Protocol("invalid access token"))?;
        Ok(value.strip_prefix("Bearer ").unwrap_or(value).to_owned())
    }
    async fn finish_rotation(
        &self,
        mut slot: OwnedMutexGuard<Option<Credentials>>,
        scope: Option<String>,
    ) -> Result<Arc<Access>, Error> {
        let owner = self.clone();
        tokio::spawn(async move {
            let result = owner.rotate(&mut slot, scope.as_deref()).await;
            if slot.is_none() {
                owner.ended.send_replace(true);
            }
            result
        })
        .await
        .map_err(|_| Error::Protocol("session rotation interrupted"))?
    }
    async fn access(&self, rejected: Option<&Arc<Access>>) -> Result<Arc<Access>, Error> {
        let mut slot = self.state.clone().lock_owned().await;
        let current = slot.as_mut().ok_or(Error::SessionExpired)?;
        if let Some(access) = &current.access
            && access.expires_at > Instant::now()
            && !rejected.is_some_and(|old| Arc::ptr_eq(old, access))
        {
            return Ok(access.clone());
        }
        current.access = None;
        self.finish_rotation(slot, None).await
    }
    async fn mark_rejected(&self, access: &Arc<Access>) {
        if let Some(current) = self.state.lock().await.as_mut()
            && current
                .access
                .as_ref()
                .is_some_and(|a| Arc::ptr_eq(a, access))
        {
            current.access = None;
        }
    }
    fn withdraw(&self, slot: &mut Option<Credentials>) -> Result<Credentials, Error> {
        let current = slot.take().ok_or(Error::SessionExpired)?;
        Slot::exchange(self.store.as_ref(), current.record.as_deref(), None)?;
        Ok(current)
    }
    async fn rotate(
        &self,
        slot: &mut Option<Credentials>,
        scope: Option<&str>,
    ) -> Result<Arc<Access>, Error> {
        let mut current = self.withdraw(slot)?;
        let attempt = match &mut current.login {
            Login::Website(login) => login.rotate(&self.http).await,
            Login::Delegated(login) => login.rotate(&self.http, scope).await,
        };
        let access = match attempt {
            Ok(access) => access,
            Err(e) if current.login.can_retain(&e) => {
                Slot::exchange(self.store.as_ref(), None, current.record.as_deref())?;
                *slot = Some(current);
                return Err(e);
            }
            Err(e) => return Err(e),
        };
        current.access = Some(access.clone());
        current.record = self
            .store
            .as_ref()
            .map(|_| current.login.encode(&self.http))
            .transpose()?;
        Slot::exchange(self.store.as_ref(), None, current.record.as_deref())?;
        self.scope.send_replace(current.login.scope().into());
        *slot = Some(current);
        Ok(access)
    }
    pub async fn logout(&self) -> Result<(), Error> {
        let mut slot = self.state.clone().lock_owned().await;
        let owner = self.clone();
        tokio::spawn(async move {
            let result = owner.logout_locked(&mut slot).await;
            if slot.is_none() {
                owner.ended.send_replace(true);
            }
            result
        })
        .await
        .map_err(|_| Error::Protocol("session logout interrupted"))?
    }
    async fn logout_locked(&self, slot: &mut Option<Credentials>) -> Result<(), Error> {
        let current = self.withdraw(slot)?;
        let result = match &current.login {
            Login::Website(login) => login.logout(&self.http).await,
            Login::Delegated(login) => login.logout(&self.http).await,
        };
        if let Err(e) = &result
            && current.login.can_retain(e)
        {
            Slot::exchange(self.store.as_ref(), None, current.record.as_deref())?;
            *slot = Some(current);
        }
        result
    }
}
