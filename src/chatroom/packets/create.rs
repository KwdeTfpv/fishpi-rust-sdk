use super::{Gesture, PointLossConsent, RedPackets};
use crate::{Error, IdempotencyKey, Session, chatroom::MessageId};
use reqwest::Method;
use serde::{Deserialize, Serialize};
use std::collections::HashSet;
use crate::validation::{has_control, is_ascii_digits};

#[derive(Debug, Clone)]
pub enum Distribution {
    Random {
        count: u8,
    },
    Average {
        count: u8,
    },
    Specify {
        recipient_ids: Vec<String>,
    },
    Heartbeat {
        count: u8,
        consent: PointLossConsent,
    },
    RockPaperScissors {
        gesture: Gesture,
        consent: PointLossConsent,
    },
}
#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct Body {
    #[serde(rename = "type")]
    kind: &'static str,
    money: u32,
    #[serde(skip_serializing_if = "Option::is_none")]
    count: Option<u8>,
    #[serde(skip_serializing_if = "Option::is_none")]
    recipient_ids: Option<Vec<String>>,
    #[serde(skip_serializing_if = "Option::is_none")]
    message: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    risk_accepted: Option<bool>,
    #[serde(skip_serializing_if = "Option::is_none")]
    gesture: Option<Gesture>,
}
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PacketCreated {
    pub id: MessageId,
    pub created_at: i64,
    pub principal_points: u64,
    pub pool_points: u64,
    pub tax_points: u64,
}
pub struct PacketCreation {
    session: Session,
    key: IdempotencyKey,
    body: Body,
}
impl RedPackets<'_> {
    pub fn prepare_creation(
        &self,
        key: IdempotencyKey,
        distribution: Distribution,
        money: u32,
        message: Option<&str>,
    ) -> Result<PacketCreation, Error> {
        let minimum = if matches!(distribution, Distribution::RockPaperScissors { .. }) {
            256
        } else {
            32
        };
        if !(minimum..=10240).contains(&money) {
            return Err(Error::InvalidInput("packet money outside allowed range"));
        }
        let message = message
            .map(|m| {
                if has_control(m) {
                    return Err(Error::InvalidInput(
                        "packet message contains control characters",
                    ));
                }
                let kept: usize = m
                    .chars()
                    .filter(|c| {
                        c.is_ascii_alphanumeric()
                            || ('\u{4e00}'..='\u{9fff}').contains(c)
                            || c.is_whitespace()
                            || ",，.。！!?？《》".contains(*c)
                    })
                    .map(char::len_utf16)
                    .sum();
                if kept > 20 {
                    return Err(Error::InvalidInput(
                        "filtered packet message exceeds 20 UTF-16 units",
                    ));
                }
                Ok(m.to_owned())
            })
            .transpose()?;
        let mut body = Body {
            kind: "",
            money,
            count: None,
            recipient_ids: None,
            message,
            risk_accepted: None,
            gesture: None,
        };
        body.kind = match distribution {
            Distribution::Random { count } if (1..=100).contains(&count) => {
                body.count = Some(count);
                "random"
            }
            Distribution::Average { count } if (1..=100).contains(&count) => {
                body.count = Some(count);
                "average"
            }
            Distribution::Specify { recipient_ids } => {
                let mut unique = HashSet::new();
                if !(1..=100).contains(&recipient_ids.len())
                    || recipient_ids.iter().any(|id| {
                        id.is_empty()
                            || !is_ascii_digits(id)
                            || !unique.insert(id)
                    })
                {
                    return Err(Error::InvalidInput(
                        "packet needs 1 to 100 distinct recipient IDs",
                    ));
                }
                body.recipient_ids = Some(recipient_ids);
                "specify"
            }
            Distribution::Heartbeat {
                count,
                consent: PointLossConsent::IAcceptPossiblePointLoss,
            } if (5..=100).contains(&count) => {
                body.count = Some(count);
                body.risk_accepted = Some(true);
                "heartbeat"
            }
            Distribution::RockPaperScissors {
                gesture,
                consent: PointLossConsent::IAcceptPossiblePointLoss,
            } => {
                body.gesture = Some(gesture);
                body.risk_accepted = Some(true);
                "rockPaperScissors"
            }
            _ => return Err(Error::InvalidInput("invalid packet share count")),
        };
        Ok(PacketCreation {
            session: self.0.clone(),
            key,
            body,
        })
    }
}
impl PacketCreation {
    pub async fn submit(&self) -> Result<PacketCreated, Error> {
        self.session
            .api_write(Method::POST, &["chat", "red-packets"], &self.key, &self.body)
            .await
    }
}
