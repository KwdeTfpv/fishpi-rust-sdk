use super::AdminPage;
use crate::{Error, IdempotencyKey, Session, admin::Administration};
use crate::session::checked;
use reqwest::Method;
use serde::{Deserialize, Serialize};

pub struct Tags<'a>(&'a Session);

scoped!(Administration<'a>, Tags, tags, self.0);

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Tag {
    #[serde(rename = "oId")]
    pub id: String,
    pub tag_title: String,
    #[serde(rename = "tagURI")]
    pub tag_uri: Option<String>,
    pub tag_icon_path: Option<String>,
    #[serde(rename = "tagCSS")]
    pub tag_css: Option<String>,
    pub tag_description: Option<String>,
    pub tag_reference_count: Option<u64>,
    pub tag_status: Option<i64>,
    pub tag_comment_count: Option<u64>,
    pub tag_follower_count: Option<u64>,
    pub tag_link_count: Option<u64>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub(super) struct TagTitle<'a> {
    tag_title: &'a str,
}

impl<'a> TagTitle<'a> {
    pub(super) fn new(tag_title: &'a str) -> Result<Self, Error> {
        if tag_title.is_empty() {
            return Err(Error::InvalidInput("tagTitle cannot be empty"));
        }
        Ok(Self { tag_title })
    }
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CreatedTag {
    #[serde(rename = "oId")]
    pub id: String,
    pub tag_title: String,
}

#[derive(Debug, Clone, Default, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct TagUpdate<'a> {
    #[serde(skip_serializing_if = "Option::is_none")]
    pub tag_title: Option<&'a str>,
    #[serde(rename = "tagURI", skip_serializing_if = "Option::is_none")]
    pub tag_uri: Option<&'a str>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub tag_description: Option<&'a str>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub tag_icon_path: Option<&'a str>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub tag_status: Option<u8>,
}

impl Tags<'_> {
    pub async fn list(&self) -> Result<AdminPage<Tag>, Error> {
        self.0.api_get(&["admin", "tags"], &[]).await
    }

    pub async fn create(&self, title: &str, key: &IdempotencyKey) -> Result<CreatedTag, Error> {
        let body = TagTitle::new(title)?;
        self.0
            .api_write(Method::POST, &["admin", "tags"], key, &body)
            .await
    }

    pub async fn update(
        &self,
        id: &str,
        update: &TagUpdate<'_>,
        key: &IdempotencyKey,
    ) -> Result<Tag, Error> {
        if update.tag_status.is_some_and(|n| n > 1) {
            return Err(Error::InvalidInput("tagStatus must be 0 or 1"));
        }
        let receipt: Tag = self
            .0
            .api_write(Method::PUT, &["admin", "tags", id], key, update)
            .await?;
        checked(receipt, |r| r.id == id, "unexpected tag in update receipt")
    }

    pub async fn remove_unused(&self, key: &IdempotencyKey) -> Result<(), Error> {
        #[derive(Deserialize)]
        struct Cleanup {
            cleaned: bool,
        }
        let receipt: Cleanup = self
            .0
            .api_write_bodyless(Method::POST, &["admin", "tags", "remove-unused"], key)
            .await?;
        checked(receipt, |r| r.cleaned, "unused tag cleanup not acknowledged")?;
        Ok(())
    }
}
