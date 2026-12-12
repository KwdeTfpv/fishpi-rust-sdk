use crate::captcha::CaptchaHandler;
use crate::error::Error;
use reqwest::{
    Client, Method, RequestBuilder, Url,
    header::{HeaderMap, HeaderValue, RETRY_AFTER},
};
use serde::de::DeserializeOwned;
use serde_json::Value;
use std::sync::{Arc, OnceLock};
use std::{net::IpAddr, time::Duration};
use crate::validation::{has_control, has_control_or_whitespace};

#[derive(Clone)]
pub(crate) struct Transport {
    client: Client,
    origin: Url,
    captcha: Arc<OnceLock<Arc<dyn CaptchaHandler>>>,
}

impl Transport {
    pub(crate) fn new(origin: &str) -> Result<Self, Error> {
        let invalid = || Error::InvalidInput("expected an HTTPS origin (HTTP allowed on loopback)");
        let (_, authority) = origin.split_once("://").ok_or_else(invalid)?;
        let authority = authority.strip_suffix('/').unwrap_or(authority);
        if authority.is_empty()
            || authority.contains(['/', '\\', '@', '?', '#'])
            || has_control_or_whitespace(origin)
        {
            return Err(invalid());
        }
        let origin = Url::parse(origin).map_err(|_| invalid())?;
        let host = origin.host_str().ok_or_else(invalid)?;
        let loopback = host == "localhost"
            || host
                .trim_matches(['[', ']'])
                .parse::<IpAddr>()
                .is_ok_and(|ip| ip.is_loopback());
        if origin.scheme() != "https" && !(origin.scheme() == "http" && loopback) {
            return Err(invalid());
        }
        let client = Client::builder()
            .user_agent(concat!(
                env!("CARGO_PKG_NAME"),
                "/",
                env!("CARGO_PKG_VERSION")
            ))
            .redirect(reqwest::redirect::Policy::none())
            .retry(reqwest::retry::never())
            .connect_timeout(Duration::from_secs(10))
            .timeout(Duration::from_secs(30))
            .build()
            .map_err(network)?;
        Ok(Self {
            client,
            origin,
            captcha: Arc::new(OnceLock::new()),
        })
    }

    pub(crate) fn url(&self, path: &'static str) -> Url {
        assert!(
            path.starts_with('/') && !path.starts_with("//") && !path.contains(['\\', '?', '#'])
        );
        let mut url = self.origin.clone();
        url.set_path(path);
        url
    }

    pub(crate) fn origin_header(&self) -> Result<HeaderValue, Error> {
        HeaderValue::from_str(&self.origin.origin().ascii_serialization())
            .map_err(|_| Error::InvalidInput("invalid origin"))
    }

    pub(crate) fn realtime_url(&self, path: &str) -> Result<Url, Error> {
        if !path.starts_with('/')
            || path.starts_with("//")
            || path.contains(['?', '#', '\\'])
            || has_control_or_whitespace(path)
        {
            return Err(Error::Protocol("invalid realtime ticket path"));
        }
        let mut url = self.origin.clone();
        url.set_path(path);
        if url.path() != path {
            return Err(Error::Protocol("noncanonical realtime ticket path"));
        }
        let scheme = if url.scheme() == "https" { "wss" } else { "ws" };
        url.set_scheme(scheme)
            .map_err(|_| Error::Protocol("invalid socket origin"))?;
        Ok(url)
    }

    pub(crate) fn request(&self, method: Method, path: &'static str) -> RequestBuilder {
        self.client.request(method, self.url(path))
    }

    pub(crate) fn upload(&self, destination: Url) -> RequestBuilder {
        self.client.post(destination)
    }

    pub(crate) fn resource(
        &self,
        method: Method,
        parts: &[&str],
        query: &[(&str, String)],
    ) -> Result<RequestBuilder, Error> {
        let mut url = self.origin.clone();
        {
            let mut path = url
                .path_segments_mut()
                .map_err(|_| Error::Protocol("invalid API origin"))?;
            path.clear().push("api").push("v3");
            for &part in parts {
                if part.is_empty()
                    || matches!(part, "." | "..")
                    || has_control(part)
                {
                    return Err(Error::InvalidInput("invalid resource path segment"));
                }
                path.push(part);
            }
        }
        if !query.is_empty() {
            url.query_pairs_mut()
                .extend_pairs(query.iter().map(|(name, value)| (*name, value.as_str())));
        }
        Ok(self.client.request(method, url))
    }

    pub(crate) fn install_captcha(&self, handler: Arc<dyn CaptchaHandler>) -> Result<(), Error> {
        match self.captcha.set(handler) {
            Ok(()) => Ok(()),
            Err(_) if self.captcha.get().is_some() => Ok(()),
            Err(_) => Err(Error::InvalidInput("captcha handler already installed")),
        }
    }

    pub(crate) async fn send<T: DeserializeOwned>(
        &self,
        req: RequestBuilder,
    ) -> Result<(T, HeaderMap), Error> {
        let (value, headers) = self.send_value(req, true).await?;
        let data = value
            .get("data")
            .cloned()
            .ok_or(Error::Protocol("missing envelope data"))?;
        let data =
            serde_json::from_value(data).map_err(|_| Error::Protocol("invalid envelope data"))?;
        Ok((data, headers))
    }

    async fn send_value(
        &self,
        req: RequestBuilder,
        allow_captcha: bool,
    ) -> Result<(Value, HeaderMap), Error> {
        let retry = if allow_captcha { req.try_clone() } else { None };
        match self.execute(req).await {
            Err(error) if allow_captcha && is_captcha(&error) => {
                let Some(retry) = retry else {
                    return Err(error);
                };
                if !self.solve_captcha().await? {
                    return Err(error);
                }
                self.execute(retry).await
            }
            result => result,
        }
    }

    async fn execute(&self, req: RequestBuilder) -> Result<(Value, HeaderMap), Error> {
        let mut response = req.send().await.map_err(network)?;
        let status = response.status();
        let headers = std::mem::take(response.headers_mut());
        let body = response.bytes().await;
        let value: Option<Value> = match body {
            Ok(bytes) => serde_json::from_slice(&bytes).ok(),
            Err(error) if status.is_success() => return Err(network(error)),
            Err(_) => None,
        };
        let code = value.as_ref().and_then(|v| v.get("code"));
        let success = code.and_then(Value::as_i64) == Some(0);
        if !status.is_success() || !success {
            return Err(rejection(status, &headers, value.as_ref()));
        }
        let value = value.ok_or(Error::Protocol("missing envelope"))?;
        Ok((value, headers))
    }

    async fn solve_captcha(&self) -> Result<bool, Error> {
        let Some(handler) = self.captcha.get().cloned() else {
            return Ok(false);
        };
        let Some(proof) = handler.solve().await else {
            return Ok(false);
        };
        let request = self
            .client
            .post(self.url("/validateCaptcha"))
            .json(&serde_json::json!({ "captcha": proof.encode()? }));
        self.execute(request).await?;
        Ok(true)
    }
}

fn is_captcha(error: &Error) -> bool {
    matches!(error, Error::Api { status: 403, code: Some(code), .. } if code == "captcha_required")
}

fn rejection(status: reqwest::StatusCode, headers: &HeaderMap, value: Option<&Value>) -> Error {
    let code = match value.and_then(|v| v.get("code")) {
        Some(Value::String(code)) => Some(code.clone()),
        Some(Value::Number(code)) => Some(code.to_string()),
        _ if status.is_success() => return Error::Protocol("missing or invalid envelope code"),
        _ => None,
    };
    let retry_after = headers
        .get(RETRY_AFTER)
        .and_then(|h| h.to_str().ok()?.parse::<u64>().ok())
        .map(Duration::from_secs);
    Error::Api {
        status: status.as_u16(),
        code,
        message: value
            .and_then(|v| v.get("msg")?.as_str())
            .unwrap_or("request rejected")
            .into(),
        retry_after,
    }
}

pub(crate) async fn binary_response(
    req: RequestBuilder,
    media: &[&'static str],
) -> Result<(&'static str, reqwest::Response), Error> {
    let mut response = req.send().await.map_err(network)?;
    let status = response.status();
    if !status.is_success() {
        let headers = std::mem::take(response.headers_mut());
        let value = limited_body(response, 64 * 1024)
            .await
            .ok()
            .and_then(|b| serde_json::from_slice::<Value>(&b).ok());
        return Err(rejection(status, &headers, value.as_ref()));
    }
    let ty = response
        .headers()
        .get(reqwest::header::CONTENT_TYPE)
        .and_then(|v| v.to_str().ok()?.split(';').next())
        .unwrap_or("")
        .trim();
    let ty = media
        .iter()
        .copied()
        .find(|m| m.eq_ignore_ascii_case(ty))
        .ok_or(Error::Protocol("unexpected binary response media type"))?;
    if status != reqwest::StatusCode::OK {
        return Err(Error::Protocol("expected a complete binary response"));
    }
    Ok((ty, response))
}

pub(crate) async fn limited_body(
    mut response: reqwest::Response,
    max: usize,
) -> Result<Vec<u8>, Error> {
    if response.content_length().is_some_and(|n| n > max as u64) {
        return Err(Error::Protocol("response exceeds size limit"));
    }
    let mut bytes = Vec::new();
    while let Some(chunk) = response.chunk().await.map_err(network)? {
        if chunk.len() > max - bytes.len() {
            return Err(Error::Protocol("response exceeds size limit"));
        }
        bytes.extend_from_slice(&chunk);
    }
    Ok(bytes)
}

fn network(error: reqwest::Error) -> Error {
    Error::Transport(error.without_url())
}
