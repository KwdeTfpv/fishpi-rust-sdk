use super::{Administration, audit::page_query_nonzero};
use crate::{Error, IdempotencyKey, Session, chatroom::BubbleStyle, community::Listing};
use crate::session::checked;
use reqwest::{Method, Url};
use serde::{Deserialize, Serialize};
use std::num::NonZeroU32;
use crate::validation::utf16_within;

pub struct BubbleCatalog<'a>(&'a Session);
scoped!(Administration<'a>, BubbleCatalog, bubbles, self.0);
#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum Access {
    Free,
    Vip,
    Points,
}
#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct Draft {
    pub name: String,
    pub access: Access,
    pub price7: u32,
    pub price30: u32,
    pub style: BubbleStyle,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Bubble {
    pub id: String,
    pub revision: u32,
    pub published_revision: u32,
    pub active: bool,
    pub has_draft_changes: bool,
    pub draft: Draft,
}
pub type BubblePage = Listing<Bubble>;
impl Draft {
    fn validate(&self) -> Result<(), Error> {
        if !utf16_within(&self.name, 1..=48) || self.name.trim().is_empty() {
            return Err(Error::InvalidInput(
                "bubble name must be 1 to 48 characters",
            ));
        }
        if self.price7 > 100000000
            || self.price30 > 100000000
            || match self.access {
                Access::Free | Access::Vip => self.price7 != 0 || self.price30 != 0,
                Access::Points => self.price7 == 0,
            }
        {
            return Err(Error::InvalidInput(
                "invalid bubble rental prices for access type",
            ));
        }
        if self
            .style
            .shape
            .as_deref()
            .is_some_and(|s| !matches!(s, "memo-v1" | "lotus-v1" | "cat-v1" | "fish-v1"))
        {
            return Err(Error::InvalidInput("unsupported bubble shape"));
        }
        if let Some(image) = &self.style.image
            && !Url::parse(image).is_ok_and(|u| {
                u.scheme() == "https"
                    && u.has_host()
                    && u.username().is_empty()
                    && u.password().is_none()
            })
        {
            return Err(Error::InvalidInput(
                "bubble image requires a secure RhyPic URL",
            ));
        }
        Ok(())
    }
}
#[derive(Serialize)]
#[serde(tag = "action", rename_all = "lowercase")]
enum Change<'a> {
    Save { revision: u32, draft: &'a Draft },
    Publish { revision: u32 },
    Unpublish { revision: u32 },
}
impl BubbleCatalog<'_> {
    pub async fn list(&self, page: NonZeroU32, size: NonZeroU32) -> Result<BubblePage, Error> {
        let query = page_query_nonzero(page, size)?;
        self.0
            .api_get(&["admin", "appearance", "bubbles"], &query)
            .await
    }
    async fn change(
        &self,
        id: &str,
        change: Change<'_>,
        key: &IdempotencyKey,
    ) -> Result<Bubble, Error> {
        let revision = match &change {
            Change::Save { revision, .. }
            | Change::Publish { revision }
            | Change::Unpublish { revision } => *revision,
        };
        if revision > 2147483646 {
            return Err(Error::InvalidInput("invalid bubble revision"));
        }
        let result: Bubble = self
            .0
            .api_write(
                Method::PUT,
                &["admin", "appearance", "bubbles", id],
                key,
                &change,
            )
            .await?;
        checked(result, |r| r.id == id, "unexpected bubble in update receipt")
    }
    pub async fn create_draft(
        &self,
        id: &str,
        draft: &Draft,
        key: &IdempotencyKey,
    ) -> Result<Bubble, Error> {
        draft.validate()?;
        self.change(id, Change::Save { revision: 0, draft }, key)
            .await
    }
    pub async fn save(
        &self,
        current: &Bubble,
        draft: &Draft,
        key: &IdempotencyKey,
    ) -> Result<Bubble, Error> {
        draft.validate()?;
        if current.published_revision > 0 && current.draft.access != draft.access {
            return Err(Error::InvalidInput("published bubble access is immutable"));
        }
        self.change(
            &current.id,
            Change::Save {
                revision: current.revision,
                draft,
            },
            key,
        )
        .await
    }
    pub async fn publish(&self, current: &Bubble, key: &IdempotencyKey) -> Result<Bubble, Error> {
        self.change(
            &current.id,
            Change::Publish {
                revision: current.revision,
            },
            key,
        )
        .await
    }
    pub async fn unpublish(&self, current: &Bubble, key: &IdempotencyKey) -> Result<Bubble, Error> {
        self.change(
            &current.id,
            Change::Unpublish {
                revision: current.revision,
            },
            key,
        )
        .await
    }
}
