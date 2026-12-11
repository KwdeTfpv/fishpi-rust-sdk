use super::{Administration, audit::Operation};
use crate::Error;
use serde::Deserialize;
use std::collections::BTreeMap;

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Capabilities {
    pub user_id: String,
    pub user_name: String,
    pub user_nickname: String,
    pub avatar_url: String,
    pub role_id: String,
    pub role_name: String,
    pub can_access_admin: bool,
    pub can_enter_console: bool,
    pub is_admin: bool,
    pub is_security_operator: bool,
    pub is_identity_reviewer: bool,
    pub rhypic_enabled: bool,
    pub permissions: BTreeMap<String, bool>,
    pub menus: BTreeMap<String, bool>,
    pub actions: BTreeMap<String, bool>,
    pub fetched_at: u64,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Workload {
    pub pending_reports: Option<u64>,
    pub pending_identity_applications: Option<u64>,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CommunityStats {
    pub member_count: Option<u64>,
    pub article_count: Option<u64>,
    pub comment_count: Option<u64>,
    pub domain_count: Option<u64>,
    pub tag_count: Option<u64>,
    pub link_count: Option<u64>,
    pub max_online_visitor_count: Option<u64>,
}

#[derive(Clone, Debug, Deserialize)]
pub struct DailyUsage {
    pub date: String,
    pub modern: u64,
    pub classic: u64,
    pub both: u64,
    pub total: u64,
}

#[derive(Clone, Debug, Deserialize)]
pub struct FrontendUsage {
    pub timezone: String,
    pub since: String,
    pub days: Vec<DailyUsage>,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Sampling {
    pub fetched_at: u64,
    pub source: String,
    pub stats_note: String,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Dashboard {
    pub capabilities: Capabilities,
    pub todos: Option<Workload>,
    pub community_stats: Option<CommunityStats>,
    pub frontend_usage: Option<FrontendUsage>,
    pub recent_operations: Vec<Operation>,
    pub meta: Sampling,
}

impl Administration<'_> {
    pub async fn capabilities(&self) -> Result<Capabilities, Error> {
        self.0.api_get(&["admin", "capabilities"], &[]).await
    }

    pub async fn dashboard(&self) -> Result<Dashboard, Error> {
        self.0.api_get(&["admin", "dashboard"], &[]).await
    }
}
