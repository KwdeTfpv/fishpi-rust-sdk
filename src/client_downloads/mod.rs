mod manage;

use crate::{Error, FishPi, Session, resource::Reader};
use serde::{Deserialize, Serialize};

pub use manage::{
    CatalogEditor, CatalogPage, ClientConfig, ManagedClient, PublicationStatus, SaveClient,
    SavedRevision,
};

#[derive(Clone, Copy, Debug, Deserialize, Serialize, PartialEq, Eq)]
#[serde(rename_all = "lowercase")]
pub enum Group {
    Desktop,
    Mobile,
    Tools,
    Terminal,
    More,
}

#[derive(Clone, Debug, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Author {
    pub name: String,
    pub user_name: String,
}

#[derive(Clone, Debug, Deserialize, Serialize)]
pub struct DownloadLink {
    pub label: String,
    pub href: String,
}

#[derive(Clone, Debug, Deserialize, Serialize)]
#[serde(tag = "status", rename_all = "camelCase")]
pub enum Availability {
    Active { links: Vec<DownloadLink> },
    Retired,
    ComingSoon,
}

#[derive(Clone, Debug, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct DownloadClient {
    pub id: String,
    pub name: String,
    pub icon: String,
    pub group: Group,
    pub authors: Vec<Author>,
    pub recommended: bool,
    pub sort_order: i64,
    #[serde(flatten)]
    pub availability: Availability,
}

pub struct ClientDownloads<'a>(Reader<'a>);

scoped!(FishPi, ClientDownloads, client_downloads, guest);

scoped!(Session, CatalogEditor, manage_client_downloads, self);
impl Session {
    pub fn client_downloads(&self) -> ClientDownloads<'_> {
        ClientDownloads(Reader::Account(self))
    }

}

impl ClientDownloads<'_> {
    pub async fn list(&self) -> Result<Vec<DownloadClient>, Error> {
        #[derive(Deserialize)]
        struct Listing {
            list: Vec<DownloadClient>,
        }
        let listing: Listing = self.0.get(&["client-downloads"], &[]).await?;
        Ok(listing.list)
    }
}
