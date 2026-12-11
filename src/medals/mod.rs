mod arrangement;
use crate::{
    Error, Session,
    community::{Listing, PageRequest},
    resource::Reader,
    transport::{binary_response, limited_body},
};
pub use arrangement::*;
use reqwest::Method;
use serde::Deserialize;
use crate::validation::utf16_within;

#[derive(Clone, Debug, PartialEq, Eq, Deserialize)]
#[serde(try_from = "String")]
pub struct MedalId(String);
impl TryFrom<String> for MedalId {
    type Error = &'static str;
    fn try_from(id: String) -> Result<Self, Self::Error> {
        if !utf16_within(&id, 1..=128) {
            return Err("expected a medal ID of 1 to 128 UTF-16 units");
        }
        Ok(Self(id))
    }
}
impl MedalId {
    pub fn new(id: impl Into<String>) -> Result<Self, Error> {
        Self::try_from(id.into()).map_err(Error::InvalidInput)
    }
    pub fn as_str(&self) -> &str {
        &self.0
    }
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Medal {
    pub id: MedalId,
    pub name: String,
    #[serde(rename = "type")]
    pub kind: String,
    pub description: String,
    pub order: i64,
    pub expires_at: i64,
}
#[derive(Clone, Debug, Deserialize)]
pub struct OwnedMedal {
    #[serde(flatten)]
    pub medal: Medal,
    pub displayed: bool,
}
#[derive(Clone, Copy, Debug, Default)]
pub enum MedalSize {
    #[default]
    Full,
    Mini,
}
pub struct MedalImage(reqwest::Response);
impl MedalImage {
    pub async fn into_bytes(self, max_bytes: usize) -> Result<Vec<u8>, Error> {
        limited_body(self.0, max_bytes).await
    }
}
pub(crate) async fn image(
    reader: Reader<'_>,
    path: &[&str],
    id: &MedalId,
    size: MedalSize,
) -> Result<MedalImage, Error> {
    let query = [
        ("medalId", id.as_str().to_owned()),
        (
            "size",
            match size {
                MedalSize::Mini => "mini",
                MedalSize::Full => "full",
            }
            .into(),
        ),
    ];
    let mime = "image/svg+xml";
    let response = match reader {
        Reader::Guest(site) => {
            binary_response(site.http.resource(Method::GET, path, &query)?, &[mime])
                .await?
                .1
        }
        Reader::Account(session) => session.binary_read(path, &query, mime).await?,
    };
    Ok(MedalImage(response))
}
pub struct MyMedals<'a>(&'a Session);
scoped!(Session, MyMedals, medals, self);
impl MyMedals<'_> {
    pub async fn list(&self, page: PageRequest) -> Result<Listing<OwnedMedal>, Error> {
        self.0.api_get(&["me", "medals"], &page.query()).await
    }
    pub async fn image(&self, id: &MedalId, size: MedalSize) -> Result<MedalImage, Error> {
        image(
            Reader::Account(self.0),
            &["me", "medals", "image"],
            id,
            size,
        )
        .await
    }
}
