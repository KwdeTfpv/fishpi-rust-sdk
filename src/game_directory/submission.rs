mod openid;

use super::{GameDirectoryActions, validate_text};
use crate::{Error, IdempotencyKey};
use reqwest::Method;
use serde::{Deserialize, Serialize};

#[derive(Clone, Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct GameProposal {
    pub name: String,
    pub description: String,
    pub url: String,
    pub icon_url: String,
    pub oauth_login_url: String,
}
impl GameProposal {
    pub fn validate(&self) -> Result<(), Error> {
        validate_text(
            &self.name,
            80,
            "expected a game name of 1–80 characters after cleaning",
        )?;
        validate_text(
            &self.description,
            1000,
            "expected a game description of 1–1000 characters after cleaning",
        )?;
        let game = openid::https(&self.url, 512)?;
        openid::https(&self.icon_url, 512)?;
        openid::validate(&self.oauth_login_url, &game)
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Deserialize)]
#[serde(try_from = "u8")]
pub enum ReviewStatus {
    Pending,
    Approved,
}
impl TryFrom<u8> for ReviewStatus {
    type Error = &'static str;
    fn try_from(wire: u8) -> Result<Self, Self::Error> {
        match wire {
            0 => Ok(Self::Pending),
            1 => Ok(Self::Approved),
            _ => Err("unknown game review status"),
        }
    }
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ProposalReceipt {
    pub id: String,
    #[serde(rename = "status")]
    pub status_at_submission: ReviewStatus,
    pub edit_pending: bool,
}
impl GameDirectoryActions<'_> {
    pub async fn submit_for_review(
        &self,
        proposal: &GameProposal,
        key: &IdempotencyKey,
    ) -> Result<ProposalReceipt, Error> {
        proposal.validate()?;
        self.0
            .api_write(Method::POST, &["fish-games"], key, proposal)
            .await
    }
    pub async fn propose_edit(
        &self,
        game_id: &str,
        proposal: &GameProposal,
        key: &IdempotencyKey,
    ) -> Result<ProposalReceipt, Error> {
        proposal.validate()?;
        self.0
            .api_write(Method::PUT, &["fish-games", game_id], key, proposal)
            .await
    }
}
