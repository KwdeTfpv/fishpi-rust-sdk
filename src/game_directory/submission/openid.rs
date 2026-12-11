use crate::Error;
use reqwest::Url;
use std::collections::BTreeMap;
use crate::validation::{chars_within, has_control_or_whitespace};

pub(super) fn https(raw: &str, max: usize) -> Result<Url, Error> {
    let invalid = || {
        Error::InvalidInput(
            "expected an absolute HTTPS URL without credentials or fragment and within its length limit",
        )
    };
    let (_, tail) = raw.split_once("://").ok_or_else(invalid)?;
    let authority = tail.split(['/', '?', '#']).next().ok_or_else(invalid)?;
    if !chars_within(raw, 0..=max)
        || raw.contains('\\')
        || has_control_or_whitespace(raw)
        || authority.is_empty()
        || authority.contains('@')
    {
        return Err(invalid());
    }
    let url = Url::parse(raw).map_err(|_| invalid())?;
    if url.scheme() != "https"
        || !url.has_host()
        || url.port_or_known_default() == Some(0)
        || url.fragment().is_some()
    {
        return Err(invalid());
    }
    Ok(url)
}

pub(super) fn validate(login: &str, game: &Url) -> Result<(), Error> {
    let login = https(login, 4096)?;
    if login.host_str() != Some("fishpi.cn")
        || login.port_or_known_default() != Some(443)
        || login.path() != "/openid/login"
    {
        return Err(Error::InvalidInput(
            "expected the FishPi OpenID login endpoint",
        ));
    }
    let mut fields = BTreeMap::new();
    for (name, value) in login.query_pairs() {
        if !matches!(
            name.as_ref(),
            "openid.ns"
                | "openid.mode"
                | "openid.identity"
                | "openid.claimed_id"
                | "openid.return_to"
                | "openid.realm"
                | "fishpi.scope"
        ) || fields
            .insert(name.into_owned(), value.into_owned())
            .is_some()
        {
            return Err(Error::InvalidInput("unknown or duplicate OpenID parameter"));
        }
    }
    let get = |name: &str| fields.get(name).map(String::as_str);
    let identifier = "http://specs.openid.net/auth/2.0/identifier_select";
    if get("openid.ns") != Some("http://specs.openid.net/auth/2.0")
        || get("openid.mode") != Some("checkid_setup")
        || get("openid.identity") != Some(identifier)
        || get("openid.claimed_id") != Some(identifier)
    {
        return Err(Error::InvalidInput("invalid OpenID request parameters"));
    }
    let callback = get("openid.return_to").ok_or(Error::InvalidInput("missing OpenID callback"))?;
    let realm = get("openid.realm").ok_or(Error::InvalidInput("missing OpenID realm"))?;
    let callback = https(callback, 2048)?;
    let realm = https(realm, 2048)?;
    if callback.origin() != game.origin()
        || realm.origin() != game.origin()
        || !callback.as_str().starts_with(realm.as_str())
    {
        return Err(Error::InvalidInput(
            "OpenID realm and callback must match the game origin and realm prefix",
        ));
    }
    if let Some(scopes) = get("fishpi.scope") {
        if scopes
            .split(|c: char| c == ',' || c.is_ascii_whitespace())
            .filter(|s| !s.is_empty())
            .any(|scope| {
                !matches!(
                    scope,
                    "profile.read"
                        | "profile.detail.read"
                        | "points.read"
                        | "articles.read"
                        | "membership.read"
                )
            })
        {
            return Err(Error::InvalidInput("unsupported OpenID scope"));
        }
    }
    Ok(())
}
