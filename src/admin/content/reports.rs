use super::{Content, Empty};
use crate::{Error, IdempotencyKey, Session, admin::audit::page_query, community::Listing};
use crate::session::checked;
use reqwest::Method;
use serde::Deserialize;
use std::num::NonZeroU32;

pub struct Reports<'a>(&'a Session);
scoped!(Content<'a>, Reports, reports, self.0);
#[derive(Clone, Copy, Debug, PartialEq, Eq, Default)]
pub enum ReportStatus {
    All,
    #[default]
    Pending,
    Handled,
    Ignored,
}
impl ReportStatus {
    fn query(self) -> &'static str {
        match self {
            Self::All => "all",
            Self::Pending => "pending",
            Self::Handled => "handled",
            Self::Ignored => "ignored",
        }
    }
}
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
#[repr(u8)]
pub enum ReportDataType {
    Article = 0,
    Comment = 1,
    User = 2,
    ChatMessage = 3,
    Repeater = 4,
}
#[derive(Clone, Copy, Debug, Default)]
pub struct ReportFilter {
    pub status: ReportStatus,
    pub data_type: Option<ReportDataType>,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ReportTarget {
    pub id: String,
    pub data_type: i32,
    pub exists: bool,
    pub title: Option<String>,
    pub snippet: Option<String>,
    pub url: Option<String>,
    pub status: Option<i32>,
    pub status_label: Option<String>,
    pub removable: Option<bool>,
    pub revoked: Option<bool>,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Report {
    pub o_id: String,
    pub report_user_id: String,
    pub reporter_name: String,
    pub reporter_nickname: Option<String>,
    pub report_data_id: String,
    pub report_data_type_label: String,
    pub report_type_label: String,
    pub report_memo: String,
    pub created_at: i64,
    pub report_data_type: i32,
    pub report_type: i32,
    pub report_handled: i32,
    pub is_own_report: bool,
    pub target: ReportTarget,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ReportResolution {
    pub report_id: String,
    pub report_handled: u8,
    pub updated_at: i64,
}
impl Reports<'_> {
    pub async fn search(
        &self,
        page: NonZeroU32,
        size: u8,
        filter: ReportFilter,
    ) -> Result<Listing<Report>, Error> {
        let mut q = page_query(page, size)?;
        q.push(("status", filter.status.query().into()));
        q.push((
            "dataType",
            filter
                .data_type
                .map(|v| (v as u8).to_string())
                .unwrap_or_else(|| "all".into()),
        ));
        self.0.api_get(&["admin", "reports"], &q).await
    }
    pub async fn mark_handled(
        &self,
        id: &str,
        key: &IdempotencyKey,
    ) -> Result<ReportResolution, Error> {
        let v: ReportResolution = self
            .0
            .api_write(Method::POST, &["admin", "reports", id, "handle"], key, &Empty {})
            .await?;
        checked(
            v,
            |v| v.report_id == id && v.report_handled == 1,
            "unexpected report handling receipt",
        )
    }
    pub async fn ignore(&self, id: &str, key: &IdempotencyKey) -> Result<ReportResolution, Error> {
        let v: ReportResolution = self
            .0
            .api_write(Method::POST, &["admin", "reports", id, "ignore"], key, &Empty {})
            .await?;
        checked(
            v,
            |v| v.report_id == id && v.report_handled == 2,
            "unexpected report ignore receipt",
        )
    }
}
