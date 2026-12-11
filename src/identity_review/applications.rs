use super::{IdentityApplications, IdentityReview, require_read};
use crate::{
    Error,
    community::{Listing, page_param, size_param},
};
use serde::Deserialize;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum ApplicationType {
    Enterprise,
}
#[derive(Debug, Clone, Copy, PartialEq, Eq, Default, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum ApplicationStatus {
    #[default]
    Pending,
    Approved,
    Rejected,
}
impl ApplicationStatus {
    fn wire(self) -> &'static str {
        match self {
            Self::Pending => "pending",
            Self::Approved => "approved",
            Self::Rejected => "rejected",
        }
    }
}
#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Application {
    pub id: String,
    #[serde(rename = "type")]
    pub application_type: ApplicationType,
    pub status: ApplicationStatus,
    pub created_at: u64,
    pub material_read_at: u64,
    pub reviewed_at: u64,
    pub note: String,
}
#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ReviewApplication {
    pub applicant_id: String,
    #[serde(flatten)]
    pub application: Application,
}
pub type ApplicationPage<T> = Listing<T>;
#[derive(Debug, Clone, Copy)]
pub struct ApplicationQuery {
    p: u64,
    size: u8,
}
impl Default for ApplicationQuery {
    fn default() -> Self {
        Self { p: 1, size: 20 }
    }
}
impl ApplicationQuery {
    pub fn new(p: u64, size: u8) -> Result<Self, Error> {
        if p == 0 || !(1..=50).contains(&size) {
            return Err(Error::InvalidInput(
                "application page must be positive and size must be 1..=50",
            ));
        }
        Ok(Self { p, size })
    }
    fn params(self) -> [(&'static str, String); 2] {
        [page_param(self.p), size_param(self.size)]
    }
}
impl IdentityApplications<'_> {
    pub async fn list(
        &self,
        query: ApplicationQuery,
    ) -> Result<ApplicationPage<Application>, Error> {
        require_read(self.0)?;
        self.0
            .api_get(&["me", "identity-applications"], &query.params())
            .await
    }
    pub async fn detail(&self, id: &str) -> Result<Application, Error> {
        require_read(self.0)?;
        let item: Application = self
            .0
            .api_get(&["me", "identity-applications", id], &[])
            .await?;
        if item.id != id {
            return Err(Error::Protocol("identity application detail ID mismatch"));
        }
        Ok(item)
    }
}
impl IdentityReview<'_> {
    pub async fn list(
        &self,
        status: ApplicationStatus,
        query: ApplicationQuery,
    ) -> Result<ApplicationPage<ReviewApplication>, Error> {
        require_read(self.0)?;
        let [p, size] = query.params();
        self.0
            .api_get(
                &["review", "identity-applications"],
                &[p, size, ("status", status.wire().into())],
            )
            .await
    }
}
