mod automation;
mod catalog;
mod definition;
mod exchange;
mod json;
mod scheme;
mod snapshot;

pub use automation::*;
pub use catalog::*;
pub use definition::*;
pub use exchange::*;
pub use json::JsonText;
pub use scheme::*;
pub use snapshot::*;

use crate::{Error, Session};
use reqwest::Method;
use serde::{Deserialize, Serialize, de::DeserializeOwned};
use crate::validation::is_ascii_digits;

#[derive(Clone, Copy)]
pub struct ProfessionManagement<'a>(&'a Session);

impl<'a> super::Administration<'a> {
    pub fn profession_management(&self) -> ProfessionManagement<'a> {
        ProfessionManagement(self.0)
    }
}

impl ProfessionManagement<'_> {
    async fn read<T: DeserializeOwned>(&self, path: &[&str]) -> Result<T, Error> {
        self.0.api_get(path, &[]).await
    }

    async fn post<T: DeserializeOwned>(
        &self,
        path: &[&str],
        body: &impl Serialize,
    ) -> Result<T, Error> {
        json::check_body_size(body)?;
        self.0
            .api_command(Method::POST, path, &[], None, Some(body))
            .await
    }
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct RevisionTarget<'a> {
    revision_id: &'a str,
}
#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct ProfessionTarget<'a> {
    profession_id: &'a str,
}

#[derive(Clone, Debug, Deserialize)]
pub struct RevisionReceipt {
    pub id: String,
}

#[derive(Deserialize)]
struct Published {
    published: bool,
}
impl Published {
    fn confirm(self) -> Result<(), Error> {
        self.published.then_some(()).ok_or(Error::Protocol(
            "profession publication was not acknowledged",
        ))
    }
}

#[derive(Deserialize)]
struct Retired {
    retired: bool,
}
impl Retired {
    fn confirm(self) -> Result<(), Error> {
        self.retired.then_some(()).ok_or(Error::Protocol(
            "profession retirement was not acknowledged",
        ))
    }
}

fn path_profession_id(id: &str) -> Result<&str, Error> {
    if !(1..=19).contains(&id.len()) || !is_ascii_digits(id) {
        return Err(Error::InvalidInput(
            "profession ID must be 1 to 19 decimal digits",
        ));
    }
    Ok(id)
}
