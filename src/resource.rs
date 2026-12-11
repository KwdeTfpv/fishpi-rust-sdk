use crate::{Error, FishPi, Session};
use reqwest::Method;
use serde::{Deserialize, de::DeserializeOwned};

#[derive(Clone, Copy)]
pub(crate) enum Reader<'a> {
    Guest(&'a FishPi),
    Account(&'a Session),
}

impl Reader<'_> {
    pub(crate) async fn get<T: DeserializeOwned>(
        &self,
        path: &[&str],
        query: &[(&str, String)],
    ) -> Result<T, Error> {
        match self {
            Self::Guest(fishpi) => {
                let request = fishpi.http.resource(Method::GET, path, query)?;
                fishpi.http.send(request).await.map(|(data, _)| data)
            }
            Self::Account(session) => session.api_get(path, query).await,
        }
    }
}

#[derive(Debug, Clone, Copy, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Pagination {
    #[serde(alias = "page")]
    pub p: u64,
    pub size: u64,
    pub total: u64,
    pub page_count: u64,
}
