use super::AdminPage;
use crate::{Error, IdempotencyKey, Session, admin::Administration};
use crate::session::checked;
use reqwest::Method;
use serde::{Deserialize, Serialize};

pub struct Domains<'a>(&'a Session);

scoped!(Administration<'a>, Domains, domains, self.0);

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Domain {
    #[serde(rename = "oId")]
    pub id: String,
    pub domain_title: String,
    #[serde(rename = "domainURI")]
    pub domain_uri: String,
    pub domain_description: Option<String>,
    pub domain_icon_path: Option<String>,
    #[serde(rename = "domainCSS")]
    pub domain_css: Option<String>,
    pub domain_type: Option<String>,
    pub domain_sort: Option<i64>,
    pub domain_status: Option<i64>,
    pub domain_nav: Option<i64>,
    pub domain_tag_cnt: Option<u64>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct BoundTag {
    pub bind_id: String,
    pub tag_id: String,
    pub tag_title: String,
    #[serde(rename = "tagURI")]
    pub tag_uri: Option<String>,
}

#[derive(Debug, Clone, Deserialize)]
pub struct DomainWithTags {
    #[serde(flatten)]
    pub domain: Domain,
    pub tags: Vec<BoundTag>,
}

#[derive(Clone, Default, Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct DomainOptions<'a> {
    #[serde(skip_serializing_if = "Option::is_none")]
    pub domain_description: Option<&'a str>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub domain_icon_path: Option<&'a str>,
    #[serde(rename = "domainCSS", skip_serializing_if = "Option::is_none")]
    pub domain_css: Option<&'a str>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub domain_sort: Option<u32>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub domain_status: Option<u8>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub domain_nav: Option<u8>,
}

impl DomainOptions<'_> {
    fn validate(&self) -> Result<(), Error> {
        if self.domain_sort.is_some_and(|n| n > 100_000) {
            return Err(Error::InvalidInput("domainSort must be within 0..=100000"));
        }
        if self.domain_status.is_some_and(|n| n > 1) || self.domain_nav.is_some_and(|n| n > 1) {
            return Err(Error::InvalidInput(
                "domainStatus and domainNav must be 0 or 1",
            ));
        }
        Ok(())
    }
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct NewDomain<'a> {
    pub domain_title: &'a str,
    #[serde(rename = "domainURI")]
    pub domain_uri: &'a str,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub domain_type: Option<&'a str>,
    #[serde(flatten)]
    pub options: DomainOptions<'a>,
}

#[derive(Debug, Clone, Default, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct DomainUpdate<'a> {
    #[serde(skip_serializing_if = "Option::is_none")]
    pub domain_title: Option<&'a str>,
    #[serde(rename = "domainURI", skip_serializing_if = "Option::is_none")]
    pub domain_uri: Option<&'a str>,
    #[serde(flatten)]
    pub options: DomainOptions<'a>,
}

#[derive(Debug, Clone, Deserialize)]
pub struct CreatedDomain {
    #[serde(rename = "oId")]
    pub id: String,
}

#[derive(Debug, Clone, Deserialize)]
pub struct RemovedDomain {
    #[serde(rename = "oId")]
    pub id: String,
    pub removed: bool,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TagBinding {
    pub domain_id: String,
    pub tag_id: String,
    pub tag_title: String,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct UnboundTag {
    pub domain_id: String,
    pub tag_id: String,
    pub unbound: bool,
}

impl Domains<'_> {
    pub async fn list(&self) -> Result<AdminPage<DomainWithTags>, Error> {
        self.0.api_get(&["admin", "domains"], &[]).await
    }

    pub async fn create(
        &self,
        new: &NewDomain<'_>,
        key: &IdempotencyKey,
    ) -> Result<CreatedDomain, Error> {
        new.options.validate()?;
        self.0
            .api_write(Method::POST, &["admin", "domains"], key, new)
            .await
    }

    pub async fn update(
        &self,
        id: &str,
        update: &DomainUpdate<'_>,
        key: &IdempotencyKey,
    ) -> Result<Domain, Error> {
        update.options.validate()?;
        let domain: Domain = self
            .0
            .api_write(Method::PUT, &["admin", "domains", id], key, update)
            .await?;
        checked(domain, |d| d.id == id, "unexpected domain in update receipt")
    }

    pub async fn remove(&self, id: &str, key: &IdempotencyKey) -> Result<RemovedDomain, Error> {
        let receipt: RemovedDomain = self
            .0
            .api_write_bodyless(Method::DELETE, &["admin", "domains", id], key)
            .await?;
        checked(
            receipt,
            |r| r.removed && r.id == id,
            "unexpected domain removal receipt",
        )
    }

    pub async fn bind_tag(
        &self,
        domain_id: &str,
        title: &str,
        key: &IdempotencyKey,
    ) -> Result<TagBinding, Error> {
        let body = super::tags::TagTitle::new(title)?;
        let receipt: TagBinding = self
            .0
            .api_write(Method::POST, &["admin", "domains", domain_id, "tags"], key, &body)
            .await?;
        checked(
            receipt,
            |r| r.domain_id == domain_id,
            "unexpected domain in tag binding receipt",
        )
    }

    pub async fn unbind_tag(
        &self,
        domain_id: &str,
        tag_id: &str,
        key: &IdempotencyKey,
    ) -> Result<UnboundTag, Error> {
        let receipt: UnboundTag = self
            .0
            .api_write_bodyless(
                Method::DELETE,
                &["admin", "domains", domain_id, "tags", tag_id],
                key,
            )
            .await?;
        if !receipt.unbound || receipt.domain_id != domain_id || receipt.tag_id != tag_id {
            return Err(Error::Protocol("unexpected tag unbinding receipt"));
        }
        Ok(receipt)
    }
}
