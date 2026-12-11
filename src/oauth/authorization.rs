use super::protocol;
use crate::{DelegatedSessionStore, Error, FishPi, Session, proof, transport::Transport};
use reqwest::Url;
use std::{net::IpAddr, sync::Arc};
use crate::validation::has_control_or_whitespace;

pub enum AuthorizationOutcome {
    Authenticated(Session),
    Denied,
}

#[must_use]
pub struct PendingAuthorization {
    http: Transport,
    client_id: String,
    redirect_uri: String,
    scope: String,
    state: String,
    verifier: String,
    browser_url: Url,
}

impl FishPi {
    pub fn begin_oauth(
        &self,
        client_id: &str,
        redirect_uri: &str,
        scope: &str,
    ) -> Result<PendingAuthorization, Error> {
        if client_id.is_empty()
            || has_control_or_whitespace(client_id)
            || matches!(client_id, "website_v3" | "fishpi_app_v3")
        {
            return Err(Error::InvalidInput(
                "expected a registered third-party client ID",
            ));
        }
        validate_redirect(redirect_uri)?;
        if !scope.split(' ').all(|s| {
            !s.is_empty()
                && s.bytes()
                    .all(|b| matches!(b, b'!' | b'#'..=b'[' | b']'..=b'~'))
        }) {
            return Err(Error::InvalidInput("expected space-separated OAuth scopes"));
        }
        let state = proof::random_url_token()?;
        let verifier = proof::random_url_token()?;
        let mut browser_url = self.http.url("/api/v3/oauth/authorize");
        browser_url.query_pairs_mut().extend_pairs([
            ("response_type", "code"),
            ("client_id", client_id),
            ("redirect_uri", redirect_uri),
            ("scope", scope),
            ("state", &state),
            ("code_challenge", &proof::challenge(&verifier)),
            ("code_challenge_method", "S256"),
        ]);
        Ok(PendingAuthorization {
            http: self.http.clone(),
            client_id: client_id.into(),
            redirect_uri: redirect_uri.into(),
            scope: scope.into(),
            state,
            verifier,
            browser_url,
        })
    }
}

impl PendingAuthorization {
    pub fn browser_url(&self) -> &str {
        self.browser_url.as_str()
    }

    pub async fn complete(self, callback: &str) -> Result<AuthorizationOutcome, Error> {
        self.finish(callback, None).await
    }

    pub async fn complete_with_store(
        self,
        callback: &str,
        store: Arc<dyn DelegatedSessionStore>,
    ) -> Result<AuthorizationOutcome, Error> {
        self.finish(callback, Some(store)).await
    }

    async fn finish(
        self,
        callback: &str,
        store: Option<Arc<dyn DelegatedSessionStore>>,
    ) -> Result<AuthorizationOutcome, Error> {
        let Some(code) = authorization_code(&self.redirect_uri, &self.state, callback)? else {
            return Ok(AuthorizationOutcome::Denied);
        };
        if let Some(store) = &store
            && store.load()?.is_some()
        {
            return Err(Error::CredentialStore("delegated session slot is occupied"));
        }
        let grant = protocol::exchange(
            &self.http,
            &self.client_id,
            &self.redirect_uri,
            &code,
            &self.verifier,
        )
        .await?;
        if !grant
            .scope
            .split_ascii_whitespace()
            .all(|s| self.scope.split(' ').any(|allowed| s == allowed))
        {
            return Err(Error::Protocol("unexpected delegated scope"));
        }
        Session::from_delegated(self.http, self.client_id, grant, store)
            .map(AuthorizationOutcome::Authenticated)
    }
}

pub(crate) fn validate_redirect(raw: &str) -> Result<(), Error> {
    let invalid = || Error::InvalidInput("invalid registered OAuth redirect URI");
    if !valid_uri_text(raw) {
        return Err(invalid());
    }
    let url = Url::parse(raw).map_err(|_| invalid())?;
    let (_, rest) = raw.split_once(':').ok_or_else(invalid)?;
    if let Some(after_slashes) = rest.strip_prefix("//")
        && after_slashes
            .split(['/', '?'])
            .next()
            .is_none_or(|s| s.is_empty() || s.contains('@'))
    {
        return Err(invalid());
    }
    match url.scheme() {
        "https" | "http" => {
            let host = url.host_str().ok_or_else(invalid)?;
            if !rest.starts_with("//")
                || (url.scheme() == "http"
                    && host != "localhost"
                    && !host
                        .trim_matches(['[', ']'])
                        .parse::<IpAddr>()
                        .is_ok_and(|ip| ip.is_loopback()))
            {
                return Err(invalid());
            }
        }
        scheme if reverse_domain_scheme(scheme) && rest.starts_with('/') => (),
        _ => return Err(invalid()),
    }
    if url.query_pairs().any(|(key, _)| {
        matches!(
            key.as_ref(),
            "code"
                | "state"
                | "error"
                | "error_description"
                | "error_uri"
                | "iss"
                | "access_token"
                | "token_type"
                | "expires_in"
                | "scope"
                | "id_token"
                | "refresh_token"
        )
    }) {
        return Err(invalid());
    }
    Ok(())
}

fn reverse_domain_scheme(s: &str) -> bool {
    s.contains('.')
        && s.split('.').all(|part| {
            !part.is_empty()
                && !part.starts_with('-')
                && !part.ends_with('-')
                && part.bytes().all(|b| b.is_ascii_alphanumeric() || b == b'-')
        })
}

fn valid_uri_text(raw: &str) -> bool {
    raw.bytes()
        .all(|b| b.is_ascii_graphic() && !matches!(b, b'#' | b'\\'))
        && raw.as_bytes().iter().enumerate().all(|(i, b)| {
            *b != b'%'
                || raw
                    .as_bytes()
                    .get(i + 1..i + 3)
                    .is_some_and(|t| t.iter().all(u8::is_ascii_hexdigit))
        })
}

fn authorization_code(
    registered: &str,
    expected_state: &str,
    callback: &str,
) -> Result<Option<String>, Error> {
    let invalid = || Error::InvalidInput("invalid OAuth callback");
    if !valid_uri_text(callback) {
        return Err(invalid());
    }
    let suffix = callback.strip_prefix(registered).ok_or_else(invalid)?;
    let params = match registered.split_once('?') {
        None => suffix.strip_prefix('?').ok_or_else(invalid)?,
        Some((_, query)) if query.is_empty() || query.ends_with('&') => suffix,
        Some(_) => suffix.strip_prefix('&').ok_or_else(invalid)?,
    };
    let mut code = None;
    let mut denied = false;
    let mut state_matches = false;
    let mut query = Url::parse(callback).map_err(|_| invalid())?;
    query.set_query(Some(params));
    for (name, value) in query.query_pairs() {
        match name.as_ref() {
            "state" if !state_matches && value == expected_state => state_matches = true,
            "code"
                if code.is_none()
                    && !denied
                    && !value.is_empty()
                    && value.bytes().all(|b| b.is_ascii_graphic()) =>
            {
                code = Some(value.into_owned())
            }
            "error" if !denied && code.is_none() && value == "access_denied" => denied = true,
            _ => return Err(invalid()),
        }
    }
    if !state_matches || (code.is_none() && !denied) {
        return Err(invalid());
    }
    Ok(code)
}
