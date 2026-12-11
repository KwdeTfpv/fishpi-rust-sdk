use crate::{Error, IdempotencyKey, Session};
use crate::session::checked;
use reqwest::Method;
use serde::{Deserialize, Serialize};
use crate::validation::utf16_within;

pub struct Reporting<'a>(&'a Session);
scoped!(Session, Reporting, reporting, self);
#[derive(Clone, Copy, Debug, PartialEq, Eq, Deserialize, Serialize)]
#[serde(try_from = "u8", into = "u8")]
#[repr(u8)]
pub enum ReportTarget {
    Article,
    Comment,
    Member,
    ChatMessage,
    RepeaterItem,
}
impl TryFrom<u8> for ReportTarget {
    type Error = &'static str;
    fn try_from(v: u8) -> Result<Self, Self::Error> {
        match v {
            0 => Ok(Self::Article),
            1 => Ok(Self::Comment),
            2 => Ok(Self::Member),
            3 => Ok(Self::ChatMessage),
            4 => Ok(Self::RepeaterItem),
            _ => Err("unknown report target"),
        }
    }
}
impl From<ReportTarget> for u8 {
    fn from(v: ReportTarget) -> Self {
        v as u8
    }
}
#[derive(Debug, Clone, Deserialize)]
pub struct Reason {
    pub reason: u32,
    pub label: String,
}
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TargetOptions {
    pub target_type: ReportTarget,
    pub label: String,
    pub reasons: Vec<Reason>,
}
pub struct ReportOptions {
    session: Session,
    targets: Vec<TargetOptions>,
}
#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct Complaint {
    target_type: ReportTarget,
    target_id: String,
    reason: u32,
    #[serde(skip_serializing_if = "Option::is_none")]
    memo: Option<String>,
}
pub struct PreparedReport {
    session: Session,
    key: IdempotencyKey,
    complaint: Complaint,
}
#[derive(Clone, Debug, Deserialize)]
pub struct ReportReceipt {
    pub id: String,
}
impl Reporting<'_> {
    pub async fn options(&self) -> Result<ReportOptions, Error> {
        #[derive(Deserialize)]
        struct Data {
            targets: Vec<TargetOptions>,
        }
        let data: Data = self.0.api_get(&["report", "options"], &[]).await?;
        Ok(ReportOptions {
            session: self.0.clone(),
            targets: data.targets,
        })
    }
}
impl ReportOptions {
    pub fn targets(&self) -> &[TargetOptions] {
        &self.targets
    }
    pub fn prepare(
        &self,
        key: IdempotencyKey,
        target_type: ReportTarget,
        target_id: &str,
        reason: u32,
        memo: Option<&str>,
    ) -> Result<PreparedReport, Error> {
        if target_id.trim().is_empty() {
            return Err(Error::InvalidInput("missing report target ID"));
        }
        if !self
            .targets
            .iter()
            .any(|t| t.target_type == target_type && t.reasons.iter().any(|r| r.reason == reason))
        {
            return Err(Error::InvalidInput(
                "reason is not offered for this report target",
            ));
        }
        self.session
            .reporting()
            .prepare(key, target_type, target_id, reason, memo)
    }
}
impl Reporting<'_> {
    pub fn prepare(
        &self,
        key: IdempotencyKey,
        target_type: ReportTarget,
        target_id: &str,
        reason: u32,
        memo: Option<&str>,
    ) -> Result<PreparedReport, Error> {
        if target_id.trim().is_empty() {
            return Err(Error::InvalidInput("missing report target ID"));
        }
        let memo = memo.map(str::trim).filter(|m| !m.is_empty());
        if memo.is_some_and(|m| !utf16_within(m, 0..=10240)) {
            return Err(Error::InvalidInput("report memo exceeds 10240 characters"));
        }
        Ok(PreparedReport {
            session: self.0.clone(),
            key,
            complaint: Complaint {
                target_type,
                target_id: target_id.into(),
                reason,
                memo: memo.map(str::to_owned),
            },
        })
    }
}
impl PreparedReport {
    pub async fn submit(&self) -> Result<ReportReceipt, Error> {
        let receipt: ReportReceipt = self
            .session
            .api_write(Method::POST, &["reports"], &self.key, &self.complaint)
            .await?;
        checked(receipt, |r| !r.id.is_empty(), "missing report receipt ID")
    }
}
