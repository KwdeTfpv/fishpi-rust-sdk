use super::{Administration, audit::page_query as page50};
use crate::{Error, IdempotencyKey, Session, community::Listing, oauth::validate_redirect};
use crate::session::checked;
use reqwest::Method;
use serde::{Deserialize, Serialize};
use std::{collections::HashSet, num::NonZeroU32};
use crate::validation::{chars_within, utf16_within};

pub struct ClientRegistry<'a>(&'a Session);
scoped!(Administration<'a>, ClientRegistry, oauth_clients, self.0);

#[derive(Clone, Copy, Debug, Deserialize, PartialEq, Eq)]
#[serde(try_from = "u8")]
pub enum Status {
    Enabled,
    Disabled,
}
impl TryFrom<u8> for Status {
    type Error = &'static str;
    fn try_from(value: u8) -> Result<Self, Self::Error> {
        match value {
            0 => Ok(Self::Enabled),
            1 => Ok(Self::Disabled),
            _ => Err("invalid registry status"),
        }
    }
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ClientInfo {
    pub client_id: String,
    pub name: String,
    pub scope: String,
    pub status: Status,
}
pub type RegistryPage = Listing<ClientInfo>;
#[derive(Clone, Debug, Deserialize)]
pub struct RegisteredRedirect {
    pub uri: String,
    pub status: Status,
}
pub type RedirectPage = Listing<RegisteredRedirect>;
#[derive(Clone, Debug, Deserialize)]
pub struct ClientDetail {
    #[serde(flatten)]
    pub client: ClientInfo,
    pub redirects: RedirectPage,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RegistrationReceipt {
    #[serde(flatten)]
    pub client: ClientInfo,
    pub redirect_uris: Vec<String>,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DisabledClient {
    pub client_id: String,
    pub status: Status,
}

#[derive(Clone, Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Registration {
    name: String,
    scope: String,
    redirect_uris: Vec<String>,
}
impl Registration {
    pub fn new(name: &str, scope: &str, redirect_uris: Vec<String>) -> Result<Self, Error> {
        let name = name.trim();
        if !utf16_within(name, 1..=128) {
            return Err(Error::InvalidInput(
                "client name must contain 1 to 128 UTF-16 units",
            ));
        }
        if scope.len() > 255
            || !scope.split(' ').all(|s| {
                !s.is_empty()
                    && s.bytes()
                        .all(|b| matches!(b, b'!' | b'#'..=b'[' | b']'..=b'~'))
            })
        {
            return Err(Error::InvalidInput("invalid registered OAuth scope list"));
        }
        if !(1..=20).contains(&redirect_uris.len()) {
            return Err(Error::InvalidInput("expected 1 to 20 redirect URIs"));
        }
        let mut seen = HashSet::new();
        for uri in &redirect_uris {
            if !chars_within(uri, 0..=2048) || !seen.insert(uri.as_str()) {
                return Err(Error::InvalidInput("oversized or duplicate redirect URI"));
            }
            validate_redirect(uri)?;
        }
        Ok(Self {
            name: name.into(),
            scope: scope.into(),
            redirect_uris,
        })
    }
}

pub struct RegistryChange<'a> {
    registry: &'a Session,
    client_id: Option<String>,
    registration: Registration,
    key: IdempotencyKey,
}
impl RegistryChange<'_> {
    pub async fn submit(&self) -> Result<RegistrationReceipt, Error> {
        let mut path = vec!["admin", "oauth", "clients"];
        let method = match self.client_id.as_deref() {
            None => Method::POST,
            Some(id) => {
                path.push(id);
                Method::PUT
            }
        };
        let result: RegistrationReceipt = self
            .registry
            .api_write(method, &path, &self.key, &self.registration)
            .await?;
        if self
            .client_id
            .as_ref()
            .is_some_and(|id| id != &result.client.client_id)
            || (self.client_id.is_none() && result.client.status != Status::Enabled)
        {
            return Err(Error::Protocol("unexpected OAuth registration receipt"));
        }
        Ok(result)
    }
}

impl<'a> ClientRegistry<'a> {
    pub async fn list(&self, page: NonZeroU32, size: u8) -> Result<RegistryPage, Error> {
        self.0
            .api_get(&["admin", "oauth", "clients"], &page50(page, size)?)
            .await
    }
    pub async fn detail(
        &self,
        id: &str,
        redirect_page: NonZeroU32,
        size: u8,
    ) -> Result<ClientDetail, Error> {
        let data: ClientDetail = self
            .0
            .api_get(
                &["admin", "oauth", "clients", id],
                &page50(redirect_page, size)?,
            )
            .await?;
        checked(
            data,
            |d| d.client.client_id == id,
            "unexpected OAuth client in detail",
        )
    }
    pub fn register(&self, registration: Registration, key: IdempotencyKey) -> RegistryChange<'a> {
        RegistryChange {
            registry: self.0,
            client_id: None,
            registration,
            key,
        }
    }
    pub fn replace(
        &self,
        id: &str,
        registration: Registration,
        key: IdempotencyKey,
    ) -> RegistryChange<'a> {
        RegistryChange {
            registry: self.0,
            client_id: Some(id.to_owned()),
            registration,
            key,
        }
    }
    pub async fn disable_and_revoke(
        &self,
        id: &str,
        key: &IdempotencyKey,
    ) -> Result<DisabledClient, Error> {
        let result: DisabledClient = self
            .0
            .api_write_bodyless(Method::DELETE, &["admin", "oauth", "clients", id], key)
            .await?;
        checked(
            result,
            |r| r.client_id == id && r.status == Status::Disabled,
            "unexpected OAuth disable receipt",
        )
    }
}
