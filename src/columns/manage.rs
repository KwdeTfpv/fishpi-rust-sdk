use crate::{
    Error, IdempotencyKey, Session,
    community::{Listing, PageRequest},
};
use crate::session::checked;
use crate::validation::{has_control_or_whitespace, is_ascii_digits, is_http_url, utf16_within};
use reqwest::Method;
use serde::{Deserialize, Serialize};
use std::collections::HashSet;

pub struct MyColumns<'a>(&'a Session);
scoped!(Session, MyColumns, my_columns, self);
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct OwnedColumn {
    pub id: String,
    pub title: String,
    #[serde(rename = "coverURL")]
    pub cover_url: String,
    pub order: i64,
    pub article_count: u64,
    pub created_at: i64,
    pub updated_at: i64,
}
struct Target<'a> {
    session: &'a Session,
    id: String,
    key: IdempotencyKey,
}
#[derive(Serialize)]
#[serde(untagged)]
enum Update {
    Title {
        title: String,
    },
    Cover {
        #[serde(rename = "coverURL")]
        cover: String,
    },
}
pub struct ColumnEdit<'a> {
    target: Target<'a>,
    change: Update,
}
pub struct EmptyColumnRemoval<'a>(Target<'a>);
#[derive(Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
struct Order {
    column_ids: Vec<String>,
}
pub struct ColumnOrder<'a> {
    owner: &'a Session,
    key: IdempotencyKey,
    order: Order,
}
impl<'a> MyColumns<'a> {
    pub async fn list(&self, page: PageRequest) -> Result<Listing<OwnedColumn>, Error> {
        self.0.api_get(&["me", "columns"], &page.query()).await
    }
    fn target(&self, id: &str, key: IdempotencyKey) -> Target<'a> {
        Target {
            session: self.0,
            id: id.into(),
            key,
        }
    }
    pub fn prepare_rename(
        &self,
        id: &str,
        key: IdempotencyKey,
        title: &str,
    ) -> Result<ColumnEdit<'a>, Error> {
        let title = title.trim();
        if title.is_empty() || !utf16_within(title, 0..=64) {
            return Err(Error::InvalidInput(
                "expected column title of 1 to 64 characters",
            ));
        }
        Ok(ColumnEdit {
            target: self.target(id, key),
            change: Update::Title {
                title: title.into(),
            },
        })
    }
    pub fn prepare_cover(
        &self,
        id: &str,
        key: IdempotencyKey,
        cover: &str,
    ) -> Result<ColumnEdit<'a>, Error> {
        if !utf16_within(cover, 0..=1024)
            || has_control_or_whitespace(cover)
            || cover.contains('\\')
            || !(cover.is_empty()
                || cover.starts_with('/') && !cover.starts_with("//")
                || is_http_url(cover))
        {
            return Err(Error::InvalidInput(
                "expected empty, local or HTTP(S) column cover",
            ));
        }
        Ok(ColumnEdit {
            target: self.target(id, key),
            change: Update::Cover {
                cover: cover.into(),
            },
        })
    }
    pub fn prepare_remove_empty(&self, id: &str, key: IdempotencyKey) -> EmptyColumnRemoval<'a> {
        EmptyColumnRemoval(self.target(id, key))
    }
    pub fn prepare_order(
        &self,
        ids: Vec<String>,
        key: IdempotencyKey,
    ) -> Result<ColumnOrder<'a>, Error> {
        let mut seen = HashSet::new();
        if !(1..=200).contains(&ids.len())
            || ids.iter().any(|id| {
                !(1..=19).contains(&id.len())
                    || !is_ascii_digits(id)
                    || !seen.insert(id.as_str())
            })
        {
            return Err(Error::InvalidInput(
                "expected 1 to 200 distinct numeric column IDs",
            ));
        }
        Ok(ColumnOrder {
            owner: self.0,
            key,
            order: Order { column_ids: ids },
        })
    }
}
impl ColumnEdit<'_> {
    pub async fn save(&self) -> Result<OwnedColumn, Error> {
        let t = &self.target;
        let field = match self.change {
            Update::Title { .. } => "title",
            Update::Cover { .. } => "cover",
        };
        let receipt: OwnedColumn = t
            .session
            .api_write(Method::PUT, &["columns", &t.id, field], &t.key, &self.change)
            .await?;
        checked(receipt, |r| r.id == t.id, "unexpected edited column")
    }
}
impl EmptyColumnRemoval<'_> {
    pub async fn confirm(&self) -> Result<(), Error> {
        #[derive(Deserialize)]
        struct Removed {
            id: String,
            deleted: bool,
        }
        let t = &self.0;
        let r: Removed = t
            .session
            .api_write_bodyless(Method::DELETE, &["columns", &t.id], &t.key)
            .await?;
        checked(r, |r| r.deleted && r.id == t.id, "unexpected column deletion result")?;
        Ok(())
    }
}
impl ColumnOrder<'_> {
    pub async fn save(&self) -> Result<Vec<String>, Error> {
        let r: Order = self
            .owner
            .api_write(Method::PUT, &["me", "columns", "order"], &self.key, &self.order)
            .await?;
        let r = checked(
            r,
            |r| r.column_ids == self.order.column_ids,
            "unexpected column order receipt",
        )?;
        Ok(r.column_ids)
    }
}
