use super::{ClaimResult, Gesture, PointLossConsent, RedPackets};
use crate::{Error, IdempotencyKey, Session, chatroom::MessageId};
use reqwest::Method;
use serde::{Deserialize, Serialize};

#[derive(Clone, Copy, Debug)]
pub enum ClaimChoice {
    Ordinary,
    Heartbeat(PointLossConsent),
    RockPaperScissors {
        gesture: Gesture,
        consent: PointLossConsent,
    },
}
#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct Body {
    #[serde(skip_serializing_if = "Option::is_none")]
    risk_accepted: Option<bool>,
    #[serde(skip_serializing_if = "Option::is_none")]
    gesture: Option<Gesture>,
}
#[derive(Clone, Debug, Deserialize)]
pub struct PacketClaimed {
    pub id: MessageId,
    #[serde(flatten)]
    pub result: ClaimResult,
}
pub struct PacketClaim {
    session: Session,
    id: MessageId,
    body: Body,
    key: IdempotencyKey,
}
impl RedPackets<'_> {
    pub fn prepare_claim(
        &self,
        key: IdempotencyKey,
        id: MessageId,
        choice: ClaimChoice,
    ) -> PacketClaim {
        let (risk_accepted, gesture) = match choice {
            ClaimChoice::Ordinary => (None, None),
            ClaimChoice::Heartbeat(PointLossConsent::IAcceptPossiblePointLoss) => {
                (Some(true), None)
            }
            ClaimChoice::RockPaperScissors {
                gesture,
                consent: PointLossConsent::IAcceptPossiblePointLoss,
            } => (Some(true), Some(gesture)),
        };
        PacketClaim {
            session: self.0.clone(),
            id,
            body: Body {
                risk_accepted,
                gesture,
            },
            key,
        }
    }
}
impl PacketClaim {
    pub async fn submit(&self) -> Result<PacketClaimed, Error> {
        self.session
            .api_write(
                Method::POST,
                &["chat", "red-packets", self.id.as_str(), "claims"],
                &self.key,
                &self.body,
            )
            .await
    }
}
