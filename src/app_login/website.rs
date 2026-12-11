use super::{LoginState, LoginStatus, parse_payload};
use crate::{Error, Session};
use reqwest::Method;
use serde::Deserialize;
use serde_json::json;

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct Created {
    request: String,
    qr_payload: String,
    #[serde(flatten)]
    status: LoginStatus,
}

pub struct WebsiteLoginRequest {
    owner: Session,
    created: Created,
}

fn require(session: &Session, scopes: &[&str]) -> Result<(), Error> {
    if !session.is_website() {
        return Err(Error::InvalidInput(
            "app login requires the issuing website session",
        ));
    }
    let granted = session.scopes();
    if scopes.iter().any(|required| {
        !granted
            .split_ascii_whitespace()
            .any(|scope| scope == *required)
    }) {
        return Err(Error::InvalidInput(
            "missing required website app login scope",
        ));
    }
    Ok(())
}

impl Session {
    pub async fn create_app_login_request(&self) -> Result<WebsiteLoginRequest, Error> {
        require(self, &["settings.write", "profile.read"])?;
        let created: Created = self
            .api_command(
                Method::POST,
                &["auth", "app-login", "requests"],
                &[],
                None,
                Some(&json!({})),
            )
            .await?;
        if parse_payload(&created.qr_payload) != Some(created.request.as_str())
            || created.status.state != LoginState::Waiting
            || created.status.expires_at == 0
        {
            return Err(Error::Protocol("invalid website app login request"));
        }
        Ok(WebsiteLoginRequest {
            owner: self.clone(),
            created,
        })
    }
}

impl WebsiteLoginRequest {
    pub fn qr_payload(&self) -> &str {
        &self.created.qr_payload
    }
    pub fn request_id(&self) -> &str {
        &self.created.request
    }
    pub fn last_status(&self) -> LoginStatus {
        self.created.status
    }

    pub async fn status(&mut self) -> Result<LoginStatus, Error> {
        require(&self.owner, &["profile.read"])?;
        let next = self
            .owner
            .api_command(
                Method::POST,
                &["auth", "app-login", "status"],
                &[],
                None,
                Some(&json!({"request": self.created.request})),
            )
            .await?;
        self.record(next)
    }
    fn record(&mut self, next: LoginStatus) -> Result<LoginStatus, Error> {
        self.created.status.check_next(next)?;
        self.created.status = next;
        Ok(next)
    }
    pub async fn approve(&mut self) -> Result<LoginStatus, Error> {
        if self.last_status().state != LoginState::AppConfirmed {
            return Err(Error::InvalidInput(
                "read APP confirmation before website approval",
            ));
        }
        self.decide("approve", LoginState::WebApproved).await
    }
    pub async fn deny(&mut self) -> Result<LoginStatus, Error> {
        self.decide("deny", LoginState::Denied).await
    }
    async fn decide(&mut self, decision: &str, expected: LoginState) -> Result<LoginStatus, Error> {
        require(&self.owner, &["settings.write"])?;
        let next: LoginStatus = self
            .owner
            .api_command(
                Method::POST,
                &["auth", "app-login", "decision"],
                &[],
                None,
                Some(&json!({"request": self.created.request, "decision": decision})),
            )
            .await?;
        if next.state != expected {
            return Err(Error::Protocol("unexpected website app login decision"));
        }
        self.record(next)
    }
}
