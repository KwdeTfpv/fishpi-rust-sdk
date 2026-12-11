use super::{Breezemoon, MyBreezemoons};
use crate::{Error, IdempotencyKey, Session};
use reqwest::Method;
use serde::Serialize;
use crate::validation::chars_within;

#[derive(Serialize)]
struct Body {
    content: String,
}

impl Body {
    fn new(content: &str) -> Result<Self, Error> {
        let content = content.trim();
        if !chars_within(content, 1..=512) {
            return Err(Error::InvalidInput(
                "expected 1..=512 characters in breezemoon content",
            ));
        }
        Ok(Self {
            content: content.to_owned(),
        })
    }
}

enum Target {
    Create,
    Edit(String),
}

pub struct PreparedBreezemoon {
    session: Session,
    key: IdempotencyKey,
    target: Target,
    body: Body,
}

impl MyBreezemoons<'_> {
    pub fn prepare_publish(
        &self,
        key: IdempotencyKey,
        content: &str,
    ) -> Result<PreparedBreezemoon, Error> {
        Ok(PreparedBreezemoon {
            session: self.0.clone(),
            key,
            target: Target::Create,
            body: Body::new(content)?,
        })
    }

    pub fn prepare_edit(
        &self,
        id: &str,
        key: IdempotencyKey,
        content: &str,
    ) -> Result<PreparedBreezemoon, Error> {
        Ok(PreparedBreezemoon {
            session: self.0.clone(),
            key,
            target: Target::Edit(id.to_owned()),
            body: Body::new(content)?,
        })
    }

    pub async fn delete(&self, id: &str, key: &IdempotencyKey) -> Result<(), Error> {
        let data: serde_json::Map<String, serde_json::Value> = self
            .0
            .api_write_bodyless(Method::DELETE, &["breezemoons", id], key)
            .await?;
        if !data.is_empty() {
            return Err(Error::Protocol(
                "expected empty breezemoon deletion receipt",
            ));
        }
        Ok(())
    }
}

impl PreparedBreezemoon {
    pub async fn submit(&self) -> Result<Breezemoon, Error> {
        let edit_path;
        let (method, path): (_, &[&str]) = match &self.target {
            Target::Create => (Method::POST, &["breezemoons"]),
            Target::Edit(id) => {
                edit_path = ["breezemoons", id.as_str()];
                (Method::PUT, &edit_path)
            }
        };
        self.session
            .api_write(method, path, &self.key, &self.body)
            .await
    }
}
