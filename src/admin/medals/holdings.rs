use super::{MedalDefinition, MedalId, MedalManagement, Targets};
use crate::Error;
use reqwest::Method;
use serde::Deserialize;

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MedalOwner {
    pub o_id: String,
    pub user_id: String,
    pub user_name: String,
    pub data: Option<String>,
    pub expire_time: i64,
    pub permanent: bool,
}

#[derive(Clone, Debug, Deserialize)]
pub struct HeldMedal {
    #[serde(flatten)]
    pub definition: MedalDefinition,
    #[serde(rename = "user_medal_oId")]
    pub user_medal_o_id: String,
    pub user_id: String,
    pub expire_time: i64,
    pub display: bool,
    pub display_order: i64,
    pub data: Option<String>,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct UserMedals {
    pub user_id: String,
    pub user_name: String,
    pub items: Vec<HeldMedal>,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct HoldCheck {
    pub target: String,
    pub found: bool,
    pub user_id: Option<String>,
    pub user_name: Option<String>,
    pub holds: Option<bool>,
}

#[derive(Deserialize)]
struct Items<T> {
    items: Vec<T>,
}

impl MedalManagement<'_> {
    pub async fn owners(&self, id: &MedalId) -> Result<Vec<MedalOwner>, Error> {
        let list: Items<MedalOwner> = self
            .0
            .api_get(&["admin", "medals", id.as_str(), "owners"], &[])
            .await?;
        Ok(list.items)
    }

    pub async fn user_medals(&self, target: &str) -> Result<UserMedals, Error> {
        self.0
            .api_get(&["admin", "medals", "users", target], &[])
            .await
    }

    pub async fn check_holds(
        &self,
        medal_id: &str,
        targets: &[&str],
    ) -> Result<Vec<HoldCheck>, Error> {
        let request = Targets::new(medal_id, targets)?;
        let list: Items<HoldCheck> = self
            .0
            .api_command(
                Method::POST,
                &["admin", "medals", "hold-check"],
                &[],
                None,
                Some(&request),
            )
            .await?;
        Ok(list.items)
    }
}
