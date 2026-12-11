use super::{BenefitsDocument, Created, Plans, Removed};
use crate::{Error, IdempotencyKey};
use crate::session::checked;
use reqwest::Method;
use serde::{Deserialize, Serialize};

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Plan {
    pub o_id: String,
    pub lv_code: String,
    pub lv_name: String,
    pub price: i64,
    pub duration_type: String,
    pub duration_value: i64,
    pub benefits: BenefitsDocument,
    pub created_at: u64,
    pub updated_at: u64,
}
#[derive(Serialize, Default, Clone, Debug)]
#[serde(rename_all = "camelCase")]
pub struct PlanDetails<'a> {
    #[serde(skip_serializing_if = "Option::is_none")]
    pub lv_name: Option<&'a str>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub price: Option<i64>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub duration_value: Option<i64>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub benefits: Option<&'a BenefitsDocument>,
}
#[derive(Serialize, Clone, Debug)]
#[serde(rename_all = "camelCase")]
pub struct NewPlan<'a> {
    pub lv_code: &'a str,
    pub duration_type: &'a str,
    #[serde(flatten)]
    pub details: PlanDetails<'a>,
}
#[derive(Serialize, Default, Clone, Debug)]
#[serde(rename_all = "camelCase")]
pub struct PlanChange<'a> {
    #[serde(skip_serializing_if = "Option::is_none")]
    pub lv_code: Option<&'a str>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub duration_type: Option<&'a str>,
    #[serde(flatten)]
    pub details: PlanDetails<'a>,
}
impl Plans<'_> {
    pub async fn list(&self) -> Result<Vec<Plan>, Error> {
        #[derive(Deserialize)]
        struct List {
            items: Vec<Plan>,
        }
        Ok(self
            .0
            .api_get::<List>(&["admin", "vip", "levels"], &[])
            .await?
            .items)
    }
    pub async fn create(&self, plan: &NewPlan<'_>, key: &IdempotencyKey) -> Result<Created, Error> {
        self.0
            .api_write(Method::POST, &["admin", "vip", "levels"], key, plan)
            .await
    }
    pub async fn update(
        &self,
        id: &str,
        change: &PlanChange<'_>,
        key: &IdempotencyKey,
    ) -> Result<(), Error> {
        #[derive(Deserialize)]
        #[serde(rename_all = "camelCase")]
        struct Receipt {
            o_id: String,
            updated: bool,
        }
        let result: Receipt = self
            .0
            .api_write(Method::PUT, &["admin", "vip", "levels", id], key, change)
            .await?;
        checked(result, |r| r.updated && r.o_id == id, "unexpected plan update receipt")?;
        Ok(())
    }
    pub async fn remove(&self, id: &str, key: &IdempotencyKey) -> Result<(), Error> {
        self.0
            .api_write_bodyless::<Removed>(Method::DELETE, &["admin", "vip", "levels", id], key)
            .await?
            .confirm(id)
    }
}
