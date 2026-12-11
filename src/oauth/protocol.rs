use crate::{Error, transport::Transport};
use reqwest::{
    Method,
    header::{ACCEPT, CONTENT_TYPE, RETRY_AFTER},
};
use serde::{Deserialize, de::DeserializeOwned};
use std::time::Duration;

#[derive(Deserialize)]
pub(crate) struct TokenGrant {
    pub(crate) access_token: String,
    pub(crate) refresh_token: String,
    pub(crate) token_type: String,
    pub(crate) expires_in: u64,
    pub(crate) refresh_expires_in: u64,
    pub(crate) scope: String,
}

async fn submit<T: DeserializeOwned>(
    http: &Transport,
    path: &'static str,
    fields: &[(&str, &str)],
) -> Result<T, Error> {
    let response = http
        .request(Method::POST, path)
        .header(ACCEPT, "application/json")
        .form(fields)
        .send()
        .await
        .map_err(|e| Error::Transport(e.without_url()))?;
    let status = response.status();
    let json = response
        .headers()
        .get(CONTENT_TYPE)
        .and_then(|v| v.to_str().ok())
        .and_then(|s| s.split(';').next())
        .is_some_and(|s| s.trim().eq_ignore_ascii_case("application/json"));
    let retry_after = response
        .headers()
        .get(RETRY_AFTER)
        .and_then(|h| h.to_str().ok()?.parse::<u64>().ok())
        .map(Duration::from_secs);
    if !status.is_success() {
        #[derive(Deserialize)]
        struct Rejection {
            error: String,
        }
        let code = if json {
            response
                .json::<Rejection>()
                .await
                .ok()
                .map(|e| e.error)
                .filter(|s| s.len() <= 80 && s.bytes().all(|b| b.is_ascii_lowercase() || b == b'_'))
        } else {
            None
        };
        return Err(Error::Api {
            status: status.as_u16(),
            code,
            message: "OAuth request rejected".into(),
            retry_after,
        });
    }
    if status.as_u16() != 200 || !json {
        return Err(Error::Protocol(
            "unexpected OAuth response status or media type",
        ));
    }
    response
        .json()
        .await
        .map_err(|_| Error::Protocol("invalid OAuth response object"))
}

pub(crate) async fn exchange(
    http: &Transport,
    client_id: &str,
    redirect_uri: &str,
    code: &str,
    verifier: &str,
) -> Result<TokenGrant, Error> {
    submit(
        http,
        "/api/v3/oauth/token",
        &[
            ("grant_type", "authorization_code"),
            ("client_id", client_id),
            ("code", code),
            ("redirect_uri", redirect_uri),
            ("code_verifier", verifier),
        ],
    )
    .await
}

pub(crate) async fn refresh(
    http: &Transport,
    client_id: &str,
    token: &str,
    scope: Option<&str>,
) -> Result<TokenGrant, Error> {
    let mut fields = vec![
        ("grant_type", "refresh_token"),
        ("client_id", client_id),
        ("refresh_token", token),
    ];
    if let Some(scope) = scope {
        fields.push(("scope", scope));
    }
    submit(http, "/api/v3/oauth/token", &fields).await
}

pub(crate) async fn revoke(http: &Transport, client_id: &str, token: &str) -> Result<(), Error> {
    let body: serde_json::Map<String, serde_json::Value> = submit(
        http,
        "/api/v3/oauth/revoke",
        &[
            ("client_id", client_id),
            ("token", token),
            ("token_type_hint", "refresh_token"),
        ],
    )
    .await?;
    if !body.is_empty() {
        return Err(Error::Protocol("unexpected OAuth revocation object"));
    }
    Ok(())
}
