use crate::{Error, FishPi, Session, session::WebsiteSessionStore};
use reqwest::{
    Method,
    header::{CONTENT_TYPE, ORIGIN},
};
use serde::{Deserialize, Serialize};
use std::sync::Arc;

pub enum LoginOutcome {
    Authenticated(Session),
    MfaRequired,
}

pub struct PasswordLogin<'a> {
    pub name_or_email: &'a str,
    pub password: &'a str,
    pub mfa_code: Option<&'a str>,
    pub device_id: Option<&'a str>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct PasswordBody<'a> {
    name_or_email: &'a str,
    user_password: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    mfa_code: Option<&'a str>,
    #[serde(skip_serializing_if = "Option::is_none")]
    device_id: Option<&'a str>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub(crate) struct Grant {
    pub access_token: String,
    pub expires_in: u64,
    pub refresh_expires_in: u64,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct LoginGrant {
    #[serde(flatten)]
    grant: Grant,
    token_type: String,
    scope: String,
}

pub(crate) const LOGIN: &str = "/api/v3/auth/login";

fn uuid_v4(id: &str) -> bool {
    let bytes = id.as_bytes();
    bytes.len() == 36
        && bytes[14] == b'4'
        && matches!(bytes[19], b'8' | b'9' | b'a' | b'A' | b'b' | b'B')
        && bytes.iter().enumerate().all(|(i, b)| match i {
            8 | 13 | 18 | 23 => *b == b'-',
            _ => b.is_ascii_hexdigit(),
        })
}

impl FishPi {
    pub async fn login(&self, login: PasswordLogin<'_>) -> Result<LoginOutcome, Error> {
        self.password_grant(login, None).await
    }

    pub async fn login_with_store(
        &self,
        login: PasswordLogin<'_>,
        store: Arc<dyn WebsiteSessionStore>,
    ) -> Result<LoginOutcome, Error> {
        self.password_grant(login, Some(store)).await
    }

    async fn password_grant(
        &self,
        login: PasswordLogin<'_>,
        store: Option<Arc<dyn WebsiteSessionStore>>,
    ) -> Result<LoginOutcome, Error> {
        let name_or_email = login.name_or_email.trim();
        if name_or_email.is_empty() || login.password.is_empty() {
            return Err(Error::InvalidInput("account and password are required"));
        }
        if login.device_id.is_some_and(|id| !uuid_v4(id)) {
            return Err(Error::InvalidInput("deviceId must be a UUID v4"));
        }
        let body = PasswordBody {
            name_or_email,
            user_password: format!("{:x}", md5::compute(login.password.as_bytes())),
            mfa_code: login
                .mfa_code
                .map(str::trim)
                .filter(|code| !code.is_empty()),
            device_id: login.device_id,
        };
        let body = serde_json::to_vec(&body).map_err(|_| Error::InvalidInput("invalid login"))?;
        if body.len() > 4096 {
            return Err(Error::InvalidInput("login body exceeds 4096 bytes"));
        }
        if let Some(store) = &store
            && store.load()?.is_some()
        {
            return Err(Error::CredentialStore("website session slot is occupied"));
        }
        let req = self
            .http
            .request(Method::POST, LOGIN)
            .header(ORIGIN, self.http.origin_header()?)
            .header(CONTENT_TYPE, "application/json")
            .body(body);
        match self.http.send::<LoginGrant>(req).await {
            Ok((login, headers)) => {
                if !login.token_type.eq_ignore_ascii_case("Bearer") {
                    return Err(Error::Protocol("unexpected token type"));
                }
                let session = Session::from_login(
                    self.http.clone(),
                    login.grant,
                    login.scope,
                    headers,
                    store,
                )?;
                Ok(LoginOutcome::Authenticated(session))
            }
            Err(error) if error.code() == Some("mfa_required") => Ok(LoginOutcome::MfaRequired),
            Err(error) => Err(error),
        }
    }
}
