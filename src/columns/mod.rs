mod manage;
use crate::{
    Error, FishPi, Session,
    community::{Listing, PageRequest},
    resource::Reader,
};
pub use manage::*;
use serde::Deserialize;

pub struct Columns<'a>(Reader<'a>);
scoped!(FishPi, Columns, columns, guest);
impl Session {
    pub fn columns(&self) -> Columns<'_> {
        Columns(Reader::Account(self))
    }
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ColumnSummary {
    pub id: String,
    pub title: String,
    #[serde(rename = "coverURL")]
    pub cover_url: String,
    pub article_count: u64,
    pub updated_at: i64,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Chapter {
    pub id: String,
    pub title: String,
    pub chapter_no: u64,
    pub permalink: String,
    pub created_at: i64,
    pub preview: Option<String>,
}
#[derive(Clone, Debug, Deserialize)]
pub struct ColumnCard {
    #[serde(flatten)]
    pub summary: ColumnSummary,
    pub chapters: Vec<Chapter>,
}
#[derive(Clone, Debug, Deserialize)]
pub struct Directory {
    pub column: ColumnCard,
    pub chapters: Vec<Chapter>,
}
#[derive(Clone, Debug)]
pub struct ChapterNavigation {
    pub article_id: String,
    pub membership: Option<Membership>,
}
#[derive(Clone, Debug)]
pub struct Membership {
    pub column: ColumnSummary,
    pub chapter_no: u64,
    pub previous: Option<Chapter>,
    pub next: Option<Chapter>,
}
impl Columns<'_> {
    pub async fn latest(&self, page: Option<PageRequest>) -> Result<Listing<ColumnCard>, Error> {
        self.0
            .get(
                &["columns"],
                &page.map(PageRequest::query).unwrap_or_default(),
            )
            .await
    }
    pub async fn hot(&self, page: Option<PageRequest>) -> Result<Listing<ColumnCard>, Error> {
        self.0
            .get(
                &["columns", "hot"],
                &page.map(PageRequest::query).unwrap_or_default(),
            )
            .await
    }
    pub async fn directory(&self, id: &str) -> Result<Directory, Error> {
        self.0.get(&["columns", id], &[]).await
    }
    pub async fn chapters(&self, id: &str, page: PageRequest) -> Result<Listing<Chapter>, Error> {
        self.0
            .get(&["columns", id, "articles"], &page.query())
            .await
    }
    pub async fn navigation(&self, article: &str) -> Result<ChapterNavigation, Error> {
        #[derive(Deserialize)]
        #[serde(rename_all = "camelCase")]
        struct Row {
            article_id: String,
            column: Option<ColumnSummary>,
            chapter_no: Option<u64>,
            previous: Option<Chapter>,
            next: Option<Chapter>,
        }
        let r: Row = self.0.get(&["articles", article, "column"], &[]).await?;
        if r.article_id != article {
            return Err(Error::Protocol("unexpected article in chapter navigation"));
        }
        let membership = match (r.column, r.chapter_no) {
            (None, None) if r.previous.is_none() && r.next.is_none() => None,
            (Some(column), Some(chapter_no)) => Some(Membership {
                column,
                chapter_no,
                previous: r.previous,
                next: r.next,
            }),
            _ => return Err(Error::Protocol("inconsistent chapter navigation")),
        };
        Ok(ChapterNavigation {
            article_id: r.article_id,
            membership,
        })
    }
}
