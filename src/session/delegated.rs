use super::{Access, Credentials, DelegatedSessionStore, Login, Session, persistence::Slot};
use crate::{
    Error, FishPi,
    auth::Grant,
    oauth::protocol::{self, TokenGrant},
    transport::Transport,
};
use serde::{Deserialize, Serialize};
use std::{sync::Arc, time::SystemTime};

#[derive(Serialize, Deserialize)]
pub(super) struct DelegatedLogin {
    origin: String,
    pub(super) client_id: String,
    refresh_token: String,
    pub(super) scope: String,
    refresh_until: SystemTime,
}

fn valid_token(token: &str) -> bool {
    !token.is_empty() && token.bytes().all(|b| b.is_ascii_graphic())
}

pub(super) fn scope_subset(subset: &str, granted: &str) -> bool {
    subset.split(' ').all(|s| {
        !s.is_empty()
            && s.bytes()
                .all(|b| b == 0x21 || (0x23..=0x5b).contains(&b) || (0x5d..=0x7e).contains(&b))
            && granted.split_ascii_whitespace().any(|g| g == s)
    })
}

impl DelegatedLogin {
    fn issue(
        http: &Transport,
        client_id: String,
        grant: TokenGrant,
    ) -> Result<(Self, Arc<Access>), Error> {
        if !grant.token_type.eq_ignore_ascii_case("Bearer")
            || !valid_token(&grant.refresh_token)
            || grant.refresh_token == grant.access_token
            || client_id.is_empty()
            || client_id == "website_v3"
            || !scope_subset(&grant.scope, &grant.scope)
        {
            return Err(Error::Protocol("invalid delegated grant"));
        }
        let (access, refresh_until) = Access::issue(Grant {
            access_token: grant.access_token,
            expires_in: grant.expires_in,
            refresh_expires_in: grant.refresh_expires_in,
        })?;
        Ok((
            Self {
                origin: http.url("/").to_string(),
                client_id,
                refresh_token: grant.refresh_token,
                scope: grant.scope,
                refresh_until,
            },
            access,
        ))
    }
    pub(super) fn encode(&self) -> Result<Vec<u8>, Error> {
        serde_json::to_vec(self)
            .map_err(|_| Error::CredentialStore("cannot encode delegated session"))
    }
    fn decode(bytes: &[u8], http: &Transport, client_id: &str) -> Result<Self, Error> {
        let login: Self = serde_json::from_slice(bytes)
            .map_err(|_| Error::CredentialStore("invalid delegated session record"))?;
        if login.origin != http.url("/").as_str()
            || login.client_id != client_id
            || client_id == "website_v3"
            || client_id.is_empty()
            || !valid_token(&login.refresh_token)
            || !scope_subset(&login.scope, &login.scope)
        {
            return Err(Error::CredentialStore("invalid delegated session binding"));
        }
        Ok(login)
    }
    pub(super) async fn rotate(
        &mut self,
        http: &Transport,
        scope: Option<&str>,
    ) -> Result<Arc<Access>, Error> {
        if self.refresh_until <= SystemTime::now() {
            return Err(Error::SessionExpired);
        }
        let grant = protocol::refresh(http, &self.client_id, &self.refresh_token, scope).await?;
        if grant.refresh_token == self.refresh_token
            || !scope_subset(&grant.scope, scope.unwrap_or(&self.scope))
        {
            return Err(Error::Protocol("invalid rotated delegated grant"));
        }
        let (next, access) = Self::issue(http, self.client_id.clone(), grant)?;
        *self = next;
        Ok(access)
    }
    pub(super) async fn logout(&self, http: &Transport) -> Result<(), Error> {
        protocol::revoke(http, &self.client_id, &self.refresh_token).await
    }
}

impl FishPi {
    pub async fn restore_delegated_session(
        &self,
        client_id: &str,
        store: Arc<dyn DelegatedSessionStore>,
    ) -> Result<Session, Error> {
        let bytes = store.load()?.ok_or(Error::SessionExpired)?;
        let login = DelegatedLogin::decode(&bytes, &self.http, client_id)?;
        let session = Session::new(
            self.http.clone(),
            Credentials {
                access: None,
                login: Login::Delegated(login),
                record: Some(bytes),
            },
            Some(Slot::Delegated(store)),
        );
        session.access(None).await?;
        Ok(session)
    }
}

impl Session {
    pub(crate) fn from_delegated(
        http: Transport,
        client_id: String,
        grant: TokenGrant,
        store: Option<Arc<dyn DelegatedSessionStore>>,
    ) -> Result<Self, Error> {
        let (login, access) = DelegatedLogin::issue(&http, client_id, grant)?;
        Self::install(
            http,
            Login::Delegated(login),
            access,
            store.map(Slot::Delegated),
        )
    }
    pub async fn restrict_scopes(&self, scope: &str) -> Result<(), Error> {
        let slot = self.state.clone().lock_owned().await;
        match &slot.as_ref().ok_or(Error::SessionExpired)?.login {
            Login::Delegated(login) if scope_subset(scope, &login.scope) => (),
            Login::Delegated(_) => {
                return Err(Error::InvalidInput(
                    "requested scope is not a nonempty subset of this grant",
                ));
            }
            Login::Website(_) => {
                return Err(Error::InvalidInput(
                    "scope restriction requires a delegated session",
                ));
            }
        }
        self.finish_rotation(slot, Some(scope.to_owned()))
            .await
            .map(|_| ())
    }
}
