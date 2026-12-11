use super::{
    AccountProfessions, ProfessionDefinition, ProfessionList, ProfessionPage, profession_id,
};
use crate::{Error, FishPi, Session, resource::Reader};
use serde::Deserialize;

pub struct ProfessionCatalog<'a>(Reader<'a>);

scoped!(FishPi, ProfessionCatalog, profession_catalog, guest);
impl Session {
    pub fn profession_catalog(&self) -> ProfessionCatalog<'_> {
        ProfessionCatalog(Reader::Account(self))
    }
}
impl ProfessionCatalog<'_> {
    pub async fn list(
        &self,
        page: ProfessionPage,
    ) -> Result<ProfessionList<ProfessionDefinition>, Error> {
        self.0.get(&["professions"], &page.query()).await
    }
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct GrowthGuide {
    pub profession_id: String,
    pub triggers: Vec<GrowthTrigger>,
    pub rewards: Vec<LevelReward>,
}
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct GrowthTrigger {
    pub trigger_type: String,
}
#[derive(Debug, Clone, Deserialize)]
#[serde(tag = "rewardType", rename_all = "SCREAMING_SNAKE_CASE")]
pub enum LevelReward {
    Point { amount: i64 },
    Medal,
}
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RankingEntry {
    pub rank: u64,
    pub user_name: String,
    pub user_nickname: String,
    #[serde(rename = "userAvatarURL")]
    pub user_avatar_url: String,
    pub profession_id: String,
    pub profession_code: String,
    pub profession_name: String,
    pub level_code: String,
    pub level_name: String,
    pub total_experience: Option<i64>,
}
impl AccountProfessions<'_> {
    pub async fn growth_guide(&self, id: &str) -> Result<GrowthGuide, Error> {
        self.0
            .api_get(&["professions", profession_id(id)?, "guides"], &[])
            .await
    }
    pub async fn ranking(
        &self,
        id: &str,
        page: ProfessionPage,
    ) -> Result<ProfessionList<RankingEntry>, Error> {
        self.0
            .api_get(
                &["professions", profession_id(id)?, "ranking"],
                &page.query(),
            )
            .await
    }
}
