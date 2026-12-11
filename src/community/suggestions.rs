use super::PublicAuthor;
use crate::{Error, Session};
use serde::Deserialize;
use crate::validation::utf16_within;

pub struct Suggestions<'a>(pub(super) &'a Session);

#[derive(Deserialize)]
struct Matches<T> {
    list: Vec<T>,
}

impl Suggestions<'_> {
    pub async fn users(&self, prefix: &str) -> Result<Vec<PublicAuthor>, Error> {
        if prefix.len() > 64
            || !prefix
                .bytes()
                .all(|c| c.is_ascii_alphanumeric() || matches!(c, b'_' | b'-'))
        {
            return Err(Error::InvalidInput("invalid username prefix"));
        }
        let reply: Matches<PublicAuthor> = self
            .0
            .api_get(&["suggestions", "users"], &[("prefix", prefix.to_owned())])
            .await?;
        Ok(reply.list)
    }

    pub async fn tags(&self, prefix: &str) -> Result<Vec<String>, Error> {
        let prefix = prefix.trim();
        if !utf16_within(prefix, 0..=64) {
            return Err(Error::InvalidInput("tag prefix exceeds 64 UTF-16 units"));
        }
        let reply: Matches<String> = self
            .0
            .api_get(&["suggestions", "tags"], &[("prefix", prefix.to_owned())])
            .await?;
        Ok(reply.list)
    }
}
