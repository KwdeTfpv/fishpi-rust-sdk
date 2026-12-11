use super::{Author, DownloadLink, Group};
use crate::{Error, IdempotencyKey, Session, admin::audit::page_query_nonzero, community::Listing};
use reqwest::{Method, Url};
use serde::{Deserialize, Serialize};
use std::num::NonZeroU32;
use crate::validation::has_control;

#[derive(Clone, Copy, Debug, Deserialize, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub enum PublicationStatus {
    Active,
    ComingSoon,
    Retired,
}

#[derive(Clone, Debug, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ClientConfig {
    pub name: String,
    pub icon: String,
    pub group: Group,
    pub status: PublicationStatus,
    pub authors: Vec<Author>,
    pub links: Vec<DownloadLink>,
    pub recommended: bool,
    pub sort_order: i64,
}

impl ClientConfig {
    fn validate(&self) -> Result<(), Error> {
        if self.authors.len() > 4 || self.links.len() > 5 {
            return Err(Error::InvalidInput(
                "at most four authors and five download links",
            ));
        }
        if self.status == PublicationStatus::Active && self.links.is_empty() {
            return Err(Error::InvalidInput(
                "an active client requires a download link",
            ));
        }
        if self.status != PublicationStatus::Active && self.recommended {
            return Err(Error::InvalidInput(
                "only active clients may be recommended",
            ));
        }
        for link in &self.links {
            let href = &link.href;
            if href.trim() != href || href.contains('\\') || has_control(href) {
                return Err(Error::InvalidInput("invalid download link"));
            }
            let article = href.strip_prefix("/article/").is_some_and(|id| {
                !id.is_empty() && id != "." && id != ".." && !id.contains(['/', '?', '#'])
            });
            let https = Url::parse(href).is_ok_and(|u| {
                u.scheme() == "https"
                    && u.has_host()
                    && u.username().is_empty()
                    && u.password().is_none()
            });
            if !article && !https {
                return Err(Error::InvalidInput(
                    "expected an HTTPS download or local article link",
                ));
            }
        }
        Ok(())
    }
}

#[derive(Clone, Debug, Deserialize)]
pub struct ManagedClient {
    pub id: String,
    pub revision: u64,
    #[serde(flatten)]
    pub client: ClientConfig,
}

pub type CatalogPage = Listing<ManagedClient>;

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SavedRevision {
    pub client_id: String,
    pub revision: u64,
}

#[derive(Serialize)]
struct Revision {
    revision: u64,
    client: ClientConfig,
}

pub struct CatalogEditor<'a>(pub(super) &'a Session);

impl CatalogEditor<'_> {
    pub async fn page(&self, page: NonZeroU32, size: NonZeroU32) -> Result<CatalogPage, Error> {
        let query = page_query_nonzero(page, size)?;
        self.0
            .api_get(&["admin", "client-downloads"], &query)
            .await
    }

    pub fn prepare_save(
        &self,
        id: &str,
        revision: u64,
        client: ClientConfig,
        key: IdempotencyKey,
    ) -> Result<SaveClient, Error> {
        client.validate()?;
        if id.is_empty() || matches!(id, "." | "..") || has_control(id) {
            return Err(Error::InvalidInput("invalid client identifier"));
        }
        Ok(SaveClient {
            session: self.0.clone(),
            id: id.to_owned(),
            key,
            body: Revision { revision, client },
        })
    }
}

pub struct SaveClient {
    session: Session,
    id: String,
    key: IdempotencyKey,
    body: Revision,
}

impl SaveClient {
    pub async fn submit(&self) -> Result<SavedRevision, Error> {
        self.session
            .api_write(
                Method::PUT,
                &["admin", "client-downloads", &self.id],
                &self.key,
                &self.body,
            )
            .await
    }
}
