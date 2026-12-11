use super::{RuntimeSwitches, SiteSecurity};
use crate::Error;
use serde::Deserialize;
use std::collections::BTreeMap;

#[derive(Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Event {
    pub timestamp: u64,
    pub time: String,
    pub ip: String,
    pub user_status: Option<String>,
    pub method: String,
    pub uri: String,
    pub handler: Option<String>,
    pub flow: String,
    #[serde(rename = "type")]
    pub kind: String,
    pub result: String,
    pub reason: Option<String>,
}
#[derive(Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CrawlerGroup {
    pub key: String,
    pub name: String,
    pub verified: bool,
    pub last_seen: Option<String>,
    pub count: u64,
    pub omitted: u64,
    pub path_count: u64,
    pub source_omitted: u64,
    pub source_count: u64,
}
#[derive(Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CrawlerPath {
    pub path: String,
    pub count: u64,
    pub last_seen: Option<String>,
}
#[derive(Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CrawlerSource {
    pub count: u64,
    pub cached: bool,
    pub ip: String,
    pub last_seen: Option<String>,
    pub reason: Option<String>,
    pub ptr: Option<String>,
    pub forward: Option<String>,
    pub checked_at: Option<String>,
    pub subsequent_status: Option<String>,
    pub recovered_at: Option<String>,
}
#[derive(Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Crawlers {
    pub selected_group: Option<String>,
    pub source_omitted: u64,
    pub groups: Vec<CrawlerGroup>,
    pub paths: Vec<CrawlerPath>,
    pub sources: Vec<CrawlerSource>,
}
#[derive(Clone, Deserialize)]
pub struct Observation {
    pub time: String,
    pub ip: String,
    pub kind: String,
    pub state: String,
    pub detail: Option<String>,
    pub failure: Option<String>,
}
#[derive(Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Monitor {
    pub total: u64,
    pub counts: BTreeMap<String, u64>,
    pub events: Vec<Event>,
    pub crawlers: Crawlers,
    pub switches: RuntimeSwitches,
    pub last10_minutes: u64,
    pub retention: String,
    pub observation_discarded: u64,
    pub observations: Vec<Observation>,
}
#[derive(Clone, Copy, Debug, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "UPPERCASE")]
pub enum Assessment {
    Pass,
    Review,
}
#[derive(Clone, Debug, Deserialize)]
pub struct Check {
    pub name: String,
    pub passed: bool,
    pub detail: String,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SelfCheck {
    pub checked_at: String,
    pub runtime_mode: String,
    pub status: Assessment,
    pub checks: Vec<Check>,
    pub note: String,
}
impl SiteSecurity<'_> {
    pub async fn monitor(&self) -> Result<Monitor, Error> {
        self.0.api_get(&["admin", "security", "monitor"], &[]).await
    }
    pub async fn self_check(&self) -> Result<SelfCheck, Error> {
        self.0
            .api_get(&["admin", "security", "self-check"], &[])
            .await
    }
}
