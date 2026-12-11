use super::{MedalId, MyMedals};
use crate::{Error, IdempotencyKey, Session};
use crate::session::checked;
use reqwest::Method;
use serde::{Deserialize, Serialize};

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum Direction {
    Up,
    Down,
}
struct Target {
    session: Session,
    id: MedalId,
    key: IdempotencyKey,
}
#[derive(Serialize)]
struct Step {
    direction: Direction,
}
#[derive(Serialize)]
struct Display {
    displayed: bool,
}
pub struct MedalMove {
    target: Target,
    step: Step,
}
pub struct MedalVisibility {
    target: Target,
    setting: Display,
}
#[derive(Debug, Deserialize)]
pub struct MoveReceipt {
    pub id: MedalId,
    pub direction: Direction,
    pub order: u64,
}
#[derive(Debug, Deserialize)]
pub struct DisplayReceipt {
    pub id: MedalId,
    pub displayed: bool,
}
impl MyMedals<'_> {
    fn target(&self, id: MedalId, key: IdempotencyKey) -> Target {
        Target {
            session: self.0.clone(),
            id,
            key,
        }
    }
    pub fn prepare_move(
        &self,
        id: MedalId,
        key: IdempotencyKey,
        direction: Direction,
    ) -> MedalMove {
        MedalMove {
            target: self.target(id, key),
            step: Step { direction },
        }
    }
    pub fn prepare_display(
        &self,
        id: MedalId,
        key: IdempotencyKey,
        displayed: bool,
    ) -> MedalVisibility {
        MedalVisibility {
            target: self.target(id, key),
            setting: Display { displayed },
        }
    }
}
impl MedalMove {
    pub async fn submit(&self) -> Result<MoveReceipt, Error> {
        let t = &self.target;
        let receipt: MoveReceipt = t
            .session
            .api_write(
                Method::POST,
                &["me", "medals", t.id.as_str(), "move"],
                &t.key,
                &self.step,
            )
            .await?;
        checked(
            receipt,
            |r| r.id == t.id && r.direction == self.step.direction,
            "unexpected medal move receipt",
        )
    }
}
impl MedalVisibility {
    pub async fn submit(&self) -> Result<DisplayReceipt, Error> {
        let t = &self.target;
        let receipt: DisplayReceipt = t
            .session
            .api_write(
                Method::PUT,
                &["me", "medals", t.id.as_str(), "display"],
                &t.key,
                &self.setting,
            )
            .await?;
        checked(
            receipt,
            |r| r.id == t.id && r.displayed == self.setting.displayed,
            "unexpected medal visibility receipt",
        )
    }
}
