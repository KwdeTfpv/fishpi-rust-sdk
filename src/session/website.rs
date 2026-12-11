use super::{Access, Credentials, LOGOUT, Login, REFRESH, Session, persistence::Slot};
use crate::{Error, transport::Transport};
use crate::{
    FishPi,
    auth::{Grant, LOGIN},
};
use cookie_store::CookieStore;
use reqwest::header::{HeaderMap, HeaderValue, ORIGIN, SET_COOKIE};
use reqwest::{Method, header::COOKIE};
use serde::{Deserialize, Serialize};
use std::sync::Arc;
use std::time::SystemTime;

impl FishPi {
    pub async fn restore_website_session(
        &self,
        store: Arc<dyn WebsiteSessionStore>,
    ) -> Result<Session, Error> {
        let bytes = store.load()?.ok_or(Error::SessionExpired)?;
        let login = WebsiteLogin::decode(&bytes, &self.http)?;
        let session = Session::new(
            self.http.clone(),
            Credentials {
                access: None,
                login: Login::Website(login),
                record: Some(bytes),
            },
            Some(Slot::Website(store)),
        );
        session.access(None).await?;
        Ok(session)
    }
}

impl Session {
    pub async fn website_cookies(&self) -> Result<Vec<WebsiteCookie>, Error> {
        let slot = self.state.lock().await;
        let Login::Website(login) = &slot.as_ref().ok_or(Error::SessionExpired)?.login else {
            return Err(Error::InvalidInput(
                "website cookies require a website session",
            ));
        };
        Ok(login
            .cookies
            .iter_any()
            .map(|cookie| WebsiteCookie {
                name: cookie.name().to_owned(),
                value: cookie.value().to_owned(),
                domain: cookie.domain().unwrap_or_default().to_owned(),
                path: cookie.path().unwrap_or("/").to_owned(),
                secure: cookie.secure().unwrap_or(true),
            })
            .collect())
    }
}

#[derive(Clone, Debug, Serialize)]
pub struct WebsiteCookie {
    pub name: String,
    pub value: String,
    pub domain: String,
    pub path: String,
    pub secure: bool,
}

impl Session {
    pub(crate) fn from_login(
        http: Transport,
        grant: Grant,
        scope: String,
        headers: HeaderMap,
        store: Option<Arc<dyn WebsiteSessionStore>>,
    ) -> Result<Self, Error> {
        let (access, refresh_until) = Access::issue(grant)?;
        let mut login = WebsiteLogin::new(&http, scope, refresh_until);
        login.accept(&http, LOGIN, &headers);
        for path in [REFRESH, LOGOUT] {
            login
                .header(&http, path)
                .map_err(|_| Error::Protocol("missing website login cookies"))?;
        }
        Self::install(
            http,
            Login::Website(login),
            access,
            store.map(Slot::Website),
        )
    }

    pub async fn website_binding(&self) -> Result<WebsiteBinding, Error> {
        const PATH: &str = "/api/v3/auth/session";
        let slot = self.state.lock().await;
        let Login::Website(login) = &slot.as_ref().ok_or(Error::SessionExpired)?.login else {
            return Err(Error::InvalidInput(
                "website binding requires a website session",
            ));
        };
        let mut req = self.http.request(Method::POST, PATH);
        req = req.header(ORIGIN, self.http.origin_header()?);
        if !login.pairs(&self.http, PATH).is_empty() {
            req = req.header(COOKIE, login.header(&self.http, PATH)?);
        }
        let (data, _) = self
            .http
            .send::<serde_json::Map<String, serde_json::Value>>(req)
            .await?;
        match (data.get("linked"), data.get("userId"), data.get("revision")) {
            (Some(serde_json::Value::Bool(false)), None, None) => Ok(WebsiteBinding::Unlinked),
            (None, Some(serde_json::Value::Null), Some(serde_json::Value::Null)) => {
                Ok(WebsiteBinding::Unconfirmed)
            }
            (None, Some(serde_json::Value::String(id)), Some(serde_json::Value::String(rev))) => {
                Ok(WebsiteBinding::Bound {
                    user_id: id.clone(),
                    revision: rev.clone(),
                })
            }
            _ => Err(Error::Protocol("invalid website binding result")),
        }
    }
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub enum WebsiteBinding {
    Unlinked,
    Unconfirmed,
    Bound { user_id: String, revision: String },
}

pub trait WebsiteSessionStore: Send + Sync {
    fn load(&self) -> Result<Option<Vec<u8>>, Error>;
    fn compare_exchange(
        &self,
        expected: Option<&[u8]>,
        replacement: Option<&[u8]>,
    ) -> Result<bool, Error>;
}

#[derive(Serialize, Deserialize)]
pub(super) struct WebsiteLogin {
    origin: String,
    pub scope: String,
    pub refresh_until: SystemTime,
    pub cookies: CookieStore,
}

impl WebsiteLogin {
    pub(super) async fn rotate(&mut self, http: &Transport) -> Result<Arc<Access>, Error> {
        if self.refresh_until <= SystemTime::now() {
            return Err(Error::SessionExpired);
        }
        let req = http
            .request(Method::POST, REFRESH)
            .header(ORIGIN, http.origin_header()?)
            .header(COOKIE, self.header(http, REFRESH)?);
        let (grant, headers) = http.send::<Grant>(req).await.map_err(|e| {
            if e.status() == Some(401) {
                Error::SessionExpired
            } else {
                e
            }
        })?;
        let previous = self.cookies.clone();
        self.accept(http, REFRESH, &headers);
        if !self.rotated_from(&previous, http) {
            return Err(Error::Protocol(
                "refresh did not rotate website login cookies",
            ));
        }
        self.header(http, LOGOUT)?;
        let (access, refresh_until) = Access::issue(grant)?;
        self.refresh_until = refresh_until;
        Ok(access)
    }

    pub(super) async fn logout(&self, http: &Transport) -> Result<(), Error> {
        let req = http
            .request(Method::POST, LOGOUT)
            .header(ORIGIN, http.origin_header()?)
            .header(COOKIE, self.header(http, LOGOUT)?);
        match http
            .send::<serde_json::Map<String, serde_json::Value>>(req)
            .await
        {
            Ok((data, _)) if data.is_empty() => Ok(()),
            Ok(_) => Err(Error::Protocol("expected empty logout object")),
            Err(e) if e.status() == Some(401) => Ok(()),
            Err(e) => Err(e),
        }
    }

    pub fn new(http: &Transport, scope: String, refresh_until: SystemTime) -> Self {
        Self {
            origin: http.url("/").to_string(),
            scope,
            refresh_until,
            cookies: CookieStore::default(),
        }
    }

    pub fn accept(&mut self, http: &Transport, path: &'static str, headers: &HeaderMap) {
        let url = http.url(path);
        for header in headers.get_all(SET_COOKIE) {
            if let Ok(cookie) = header.to_str() {
                let _ = self.cookies.parse(cookie, &url);
            }
        }
    }

    fn pairs<'a>(&'a self, http: &Transport, path: &'static str) -> Vec<(&'a str, &'a str)> {
        let mut pairs: Vec<_> = self.cookies.get_request_values(&http.url(path)).collect();
        pairs.sort_unstable();
        pairs
    }

    pub fn header(&self, http: &Transport, path: &'static str) -> Result<HeaderValue, Error> {
        let values: Vec<_> = self
            .cookies
            .get_request_values(&http.url(path))
            .map(|(name, value)| format!("{name}={value}"))
            .collect();
        if values.is_empty() {
            return Err(Error::SessionExpired);
        }
        let mut header = HeaderValue::from_str(&values.join("; "))
            .map_err(|_| Error::Protocol("invalid website cookie"))?;
        header.set_sensitive(true);
        Ok(header)
    }

    pub fn rotated_from(&self, previous: &CookieStore, http: &Transport) -> bool {
        let next = self.pairs(http, REFRESH);
        previous
            .get_request_values(&http.url(REFRESH))
            .any(|(name, value)| {
                next.iter().any(|(n, _)| *n == name) && !next.contains(&(name, value))
            })
    }

    pub fn decode(bytes: &[u8], http: &Transport) -> Result<Self, Error> {
        let login: Self = serde_json::from_slice(bytes)
            .map_err(|_| Error::CredentialStore("invalid website session record"))?;
        if login.origin != http.url("/").as_str() {
            return Err(Error::CredentialStore(
                "website session belongs to another origin",
            ));
        }
        Ok(login)
    }

    pub fn encode(&self, http: &Transport) -> Result<Vec<u8>, Error> {
        let bytes = serde_json::to_vec(self)
            .map_err(|_| Error::CredentialStore("cannot encode website session"))?;
        let saved = Self::decode(&bytes, http)?;
        for path in [REFRESH, LOGOUT] {
            let live = self.pairs(http, path);
            let kept = saved.pairs(http, path);
            if kept.is_empty() || !kept.iter().all(|pair| live.contains(pair)) {
                return Err(Error::CredentialStore(
                    "website session cannot be persisted",
                ));
            }
        }
        Ok(bytes)
    }
}
