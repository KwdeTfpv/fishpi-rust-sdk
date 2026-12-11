use super::Administration;
use crate::{
    Error, Pagination, community::{page_param, size_param},
};
use serde::Deserialize;
use std::num::NonZeroU32;

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Operation {
    pub o_id: String,
    pub operation_user_id: String,
    pub operation_user_name: String,
    pub operation_user_nickname: String,
    pub operation_code: i32,
    pub operation_code_label: String,
    pub target_type: String,
    pub operation_data_id: String,
    pub operation_created: u64,
    #[serde(rename = "operationIP")]
    pub operation_ip: String,
    #[serde(rename = "operationUA")]
    pub operation_ua: String,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CodeOption {
    pub code: i32,
    pub label: String,
    pub target_type: String,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AuditPage {
    pub list: Vec<Operation>,
    pub pagination: Pagination,
    pub code_options: Vec<CodeOption>,
    pub audit_note: String,
}

#[derive(Default)]
pub struct AuditFilter<'a> {
    pub operator: Option<&'a str>,
    pub code: Option<u16>,
    pub data_id: Option<&'a str>,
}

pub(super) fn page_query(page: NonZeroU32, size: u8) -> Result<Vec<(&'static str, String)>, Error> {
    if !(1..=50).contains(&size) {
        return Err(Error::InvalidInput("page size must be between 1 and 50"));
    }
    Ok(vec![page_param(page.get()), size_param(size)])
}

pub(crate) fn page_query_nonzero(
    page: NonZeroU32,
    size: NonZeroU32,
) -> Result<Vec<(&'static str, String)>, Error> {
    let size = u8::try_from(size.get())
        .map_err(|_| Error::InvalidInput("page size must be between 1 and 50"))?;
    page_query(page, size)
}

impl Administration<'_> {
    pub async fn audit_log(
        &self,
        page: NonZeroU32,
        size: u8,
        filter: AuditFilter<'_>,
    ) -> Result<AuditPage, Error> {
        let mut query = page_query(page, size)?;
        if let Some(code) = filter.code {
            if code > 999 {
                return Err(Error::InvalidInput("audit code must be between 0 and 999"));
            }
            query.push(("code", code.to_string()));
        }
        if let Some(operator) = filter.operator {
            query.push(("operator", operator.to_owned()));
        }
        if let Some(id) = filter.data_id {
            query.push(("dataId", id.to_owned()));
        }
        self.0.api_get(&["admin", "audit-logs"], &query).await
    }
}
