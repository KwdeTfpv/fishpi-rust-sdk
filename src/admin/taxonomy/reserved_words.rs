use crate::{Error, IdempotencyKey, Session, admin::Administration};
use crate::session::checked;
use reqwest::Method;
use serde::{Deserialize, Serialize};

pub struct ReservedWords<'a>(&'a Session);
scoped!(Administration<'a>, ReservedWords, reserved_words, self.0);

#[derive(Debug, Clone, Deserialize)]
pub struct ReservedWord {
    #[serde(rename = "oId")]
    pub id: String,
    pub word: String,
}

#[derive(Serialize)]
struct Word<'a> {
    word: &'a str,
}
impl<'a> Word<'a> {
    fn new(word: &'a str) -> Result<Self, Error> {
        if word.is_empty() {
            return Err(Error::InvalidInput("reserved word cannot be empty"));
        }
        Ok(Self { word })
    }
}

#[derive(Debug, Clone, Deserialize)]
pub struct AddedWord {
    pub word: String,
    pub added: bool,
}

#[derive(Debug, Clone, Deserialize)]
pub struct RemovedWord {
    pub word: String,
    pub removed: bool,
}

impl ReservedWords<'_> {
    pub async fn list(&self) -> Result<Vec<ReservedWord>, Error> {
        #[derive(Deserialize)]
        struct Words {
            items: Vec<ReservedWord>,
        }
        let data: Words = self.0.api_get(&["admin", "reserved-words"], &[]).await?;
        Ok(data.items)
    }

    pub async fn add(&self, word: &str, key: &IdempotencyKey) -> Result<AddedWord, Error> {
        let body = Word::new(word)?;
        let receipt: AddedWord = self
            .0
            .api_write(Method::POST, &["admin", "reserved-words"], key, &body)
            .await?;
        checked(receipt, |r| r.added, "reserved word addition not acknowledged")
    }

    pub async fn remove(&self, word: &str, key: &IdempotencyKey) -> Result<RemovedWord, Error> {
        let body = Word::new(word)?;
        let receipt: RemovedWord = self
            .0
            .api_write(Method::POST, &["admin", "reserved-words", "remove"], key, &body)
            .await?;
        checked(receipt, |r| r.removed, "reserved word removal not acknowledged")
    }
}
