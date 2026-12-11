use super::{LoginState, LoginStatus, parse_payload};
use crate::{
    DelegatedSessionStore, Error, FishPi, Session,
    oauth::protocol::TokenGrant,
    proof::{challenge, random_url_token},
    transport::Transport,
};
use reqwest::Method;
use serde::Deserialize;
use serde_json::json;
use std::sync::Arc;

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TargetAccount {
    pub id: String,
    pub user_name: String,
    pub user_nickname: Option<String>,
    #[serde(rename = "userAvatarURL")]
    pub user_avatar_url: Option<String>,
}

#[derive(Deserialize)]
struct Bound {
    #[serde(flatten)]
    status: LoginStatus,
    account: TargetAccount,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct AppGrant {
    access_token: String,
    refresh_token: String,
    token_type: String,
    expires_in: u64,
    refresh_expires_in: u64,
    scope: String,
    client_id: String,
}

pub struct AppLoginScan {
    http: Transport,
    request: String,
    verifier: String,
    bound: Option<Bound>,
    exchange_attempted: bool,
}

impl FishPi {
    pub fn scan_app_login(&self, qr_payload: &str) -> Result<AppLoginScan, Error> {
        let request =
            parse_payload(qr_payload).ok_or(Error::InvalidInput("invalid app login QR payload"))?;
        Ok(AppLoginScan {
            http: self.http.clone(),
            request: request.to_owned(),
            verifier: random_url_token()?,
            bound: None,
            exchange_attempted: false,
        })
    }
}

impl AppLoginScan {
    pub fn account(&self) -> Option<&TargetAccount> {
        self.bound.as_ref().map(|b| &b.account)
    }
    pub fn last_status(&self) -> Option<LoginStatus> {
        self.bound.as_ref().map(|b| b.status)
    }
    pub async fn claim(&mut self) -> Result<&TargetAccount, Error> {
        let body = json!({"request": self.request, "codeChallenge": challenge(&self.verifier)});
        let req = self
            .http
            .request(Method::POST, "/api/v3/auth/app-login/claim")
            .json(&body);
        let (bound, _) = self.http.send(req).await?;
        Ok(&self.record_bound(bound)?.account)
    }
    fn record_bound(&mut self, bound: Bound) -> Result<&Bound, Error> {
        if bound.status.state == LoginState::Waiting
            || bound.status.expires_at == 0
            || bound.account.id.trim().is_empty()
            || bound.account.user_name.trim().is_empty()
        {
            return Err(Error::Protocol("invalid claimed app login request"));
        }
        if let Some(previous) = &self.bound {
            previous.status.check_next(bound.status)?;
            if previous.account.id != bound.account.id {
                return Err(Error::Protocol("app login target account changed"));
            }
        }
        Ok(self.bound.insert(bound))
    }
    pub async fn status(&mut self) -> Result<LoginStatus, Error> {
        let req = self
            .http
            .request(Method::POST, "/api/v3/auth/app-login/app-status")
            .json(&json!({"request": self.request, "codeVerifier": self.verifier}));
        let (bound, _) = self.http.send(req).await?;
        Ok(self.record_bound(bound)?.status)
    }
    pub async fn confirm_account(
        &mut self,
        reviewed_account_id: &str,
    ) -> Result<LoginStatus, Error> {
        let bound = self
            .bound
            .as_ref()
            .ok_or(Error::InvalidInput("claim before confirming app login"))?;
        if bound.account.id != reviewed_account_id
            || !matches!(
                bound.status.state,
                LoginState::Claimed | LoginState::AppConfirmed
            )
        {
            return Err(Error::InvalidInput(
                "expected the reviewed account for an active app login claim",
            ));
        }
        self.decide(true).await
    }
    pub async fn deny(&mut self) -> Result<LoginStatus, Error> {
        self.decide(false).await
    }
    async fn decide(&mut self, confirm: bool) -> Result<LoginStatus, Error> {
        let bound = self
            .bound
            .as_mut()
            .ok_or(Error::InvalidInput("claim before deciding app login"))?;
        let decision = if confirm { "confirm" } else { "deny" };
        let req = self.http.request(Method::POST, "/api/v3/auth/app-login/app-decision").json(&json!({"request": self.request, "codeVerifier": self.verifier, "decision":decision}));
        let (next, _) = self.http.send::<LoginStatus>(req).await?;
        bound.status.check_next(next)?;
        if !(if confirm {
            matches!(
                next.state,
                LoginState::AppConfirmed | LoginState::WebApproved
            )
        } else {
            next.state == LoginState::Denied
        }) {
            return Err(Error::Protocol("unexpected app login decision"));
        }
        bound.status = next;
        Ok(next)
    }
    pub async fn exchange(&mut self) -> Result<Session, Error> {
        self.exchange_once(None).await
    }
    pub async fn exchange_with_store(
        &mut self,
        store: Arc<dyn DelegatedSessionStore>,
    ) -> Result<Session, Error> {
        self.exchange_once(Some(store)).await
    }
    async fn exchange_once(
        &mut self,
        store: Option<Arc<dyn DelegatedSessionStore>>,
    ) -> Result<Session, Error> {
        if self.exchange_attempted {
            return Err(Error::InvalidInput(
                "exchange already attempted; start a new app login",
            ));
        }
        let bound = self
            .bound
            .as_mut()
            .ok_or(Error::InvalidInput("claim before exchanging app login"))?;
        if bound.status.state != LoginState::WebApproved {
            return Err(Error::InvalidInput(
                "website approval required before exchanging app login",
            ));
        }
        if let Some(store) = &store
            && store.load()?.is_some()
        {
            return Err(Error::CredentialStore("delegated session slot is occupied"));
        }
        let req = self
            .http
            .request(Method::POST, "/api/v3/auth/app-login/exchange")
            .json(&json!({"request": self.request, "codeVerifier": self.verifier}));
        self.exchange_attempted = true;
        let (grant, _) = self.http.send::<AppGrant>(req).await?;
        bound.status.state = LoginState::Consumed;
        if grant.client_id != "fishpi_app_v3" {
            return Err(Error::Protocol("unexpected app login client"));
        }
        Session::from_delegated(
            self.http.clone(),
            grant.client_id,
            TokenGrant {
                access_token: grant.access_token,
                refresh_token: grant.refresh_token,
                token_type: grant.token_type,
                expires_in: grant.expires_in,
                refresh_expires_in: grant.refresh_expires_in,
                scope: grant.scope,
            },
            store,
        )
    }
}
