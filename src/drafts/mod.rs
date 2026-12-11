mod form;
use crate::{
    Error, IdempotencyKey, Session,
    community::{Listing, PageRequest},
};
pub use form::*;
use reqwest::Method;
use serde::Deserialize;

pub struct Drafts<'a>(&'a Session);
scoped!(Session, Drafts, drafts, self);

pub struct DraftSave<'a> {
    owner: &'a Session,
    target: Option<String>,
    form: DraftForm,
    key: IdempotencyKey,
}
pub struct DraftDeletion<'a> {
    owner: &'a Session,
    id: String,
    key: IdempotencyKey,
}
impl<'a> Drafts<'a> {
    pub async fn list(&self, page: PageRequest) -> Result<Listing<DraftSummary>, Error> {
        self.0.api_get(&["me", "drafts"], &page.query()).await
    }
    pub async fn detail(&self, id: &str) -> Result<DraftDetail, Error> {
        let data: DraftDetail = self.0.api_get(&["me", "drafts", id], &[]).await?;
        if data.id != id {
            return Err(Error::Protocol("unexpected draft ID"));
        }
        Ok(data)
    }
    pub fn prepare_create(
        &self,
        key: IdempotencyKey,
        form: DraftForm,
    ) -> Result<DraftSave<'a>, Error> {
        self.save(None, key, form)
    }
    pub fn prepare_full_replacement(
        &self,
        id: &str,
        key: IdempotencyKey,
        form: DraftForm,
    ) -> Result<DraftSave<'a>, Error> {
        self.save(Some(id.into()), key, form)
    }
    fn save(
        &self,
        target: Option<String>,
        key: IdempotencyKey,
        form: DraftForm,
    ) -> Result<DraftSave<'a>, Error> {
        form.validate()?;
        Ok(DraftSave {
            owner: self.0,
            target,
            key,
            form,
        })
    }
    pub fn prepare_deletion(&self, id: &str, key: IdempotencyKey) -> DraftDeletion<'a> {
        DraftDeletion {
            owner: self.0,
            id: id.into(),
            key,
        }
    }
}
impl DraftSave<'_> {
    pub async fn save(&self) -> Result<DraftSummary, Error> {
        let mut path = vec!["me", "drafts"];
        let method = if let Some(id) = &self.target {
            path.push(id);
            Method::PUT
        } else {
            Method::POST
        };
        let data: DraftSummary = self
            .owner
            .api_write(method, &path, &self.key, &self.form)
            .await?;
        if data.id.is_empty() || self.target.as_ref().is_some_and(|id| *id != data.id) {
            return Err(Error::Protocol("unexpected saved draft ID"));
        }
        Ok(data)
    }
}
impl DraftDeletion<'_> {
    pub async fn confirm(&self) -> Result<(), Error> {
        #[derive(Deserialize)]
        struct Removed {}
        let _: Removed = self
            .owner
            .api_write_bodyless(Method::DELETE, &["me", "drafts", &self.id], &self.key)
            .await?;
        Ok(())
    }
}
