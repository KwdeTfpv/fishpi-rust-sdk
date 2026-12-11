use crate::{Error, Pagination, Session, community::PageRequest};
use serde::Deserialize;
use std::num::NonZeroU64;

pub struct RevisionHistory<'a>(&'a Session);
scoped!(Session, RevisionHistory, revision_history, self);

#[derive(Debug, Clone, Deserialize)]
pub struct Revision<T> {
    pub id: String,
    pub time: T,
    pub index: NonZeroU64,
    pub current: bool,
}
#[derive(Debug, Clone, Deserialize)]
pub struct HistoryPage<T> {
    pub items: Vec<Revision<T>>,
    pub pagination: Pagination,
}
#[derive(Clone, Deserialize)]
pub struct ArticleRevision {
    #[serde(flatten)]
    pub version: Revision<i64>,
    #[serde(rename = "title")]
    pub encoded_title: String,
    #[serde(rename = "content")]
    pub sanitized_content: String,
}
#[derive(Clone, Deserialize)]
pub struct CommentRevision {
    #[serde(flatten)]
    pub version: Revision<Option<i64>>,
    #[serde(rename = "content")]
    pub sanitized_content: String,
}
impl<T> Revision<T> {
    fn check(&self, id: Option<&str>) -> Result<(), Error> {
        if self.id.is_empty()
            || self.current != (self.id == "current")
            || id.is_some_and(|s| s != self.id)
        {
            return Err(Error::Protocol("invalid revision identity"));
        }
        Ok(())
    }
}
impl Revision<Option<i64>> {
    fn check_comment(&self, id: Option<&str>) -> Result<(), Error> {
        self.check(id)?;
        if self.current != self.time.is_none() {
            return Err(Error::Protocol("invalid comment revision timestamp"));
        }
        Ok(())
    }
}
impl RevisionHistory<'_> {
    pub async fn article_versions(
        &self,
        id: &str,
        page: PageRequest,
    ) -> Result<HistoryPage<i64>, Error> {
        let history: HistoryPage<i64> = self
            .0
            .api_get(&["articles", id, "revisions"], &page.query())
            .await?;
        for r in &history.items {
            r.check(None)?;
        }
        Ok(history)
    }
    pub async fn article_version(
        &self,
        article: &str,
        revision: &str,
    ) -> Result<ArticleRevision, Error> {
        let data: ArticleRevision = self
            .0
            .api_get(&["articles", article, "revisions", revision], &[])
            .await?;
        data.version.check(Some(revision))?;
        Ok(data)
    }
    pub async fn comment_versions(
        &self,
        id: &str,
        page: PageRequest,
    ) -> Result<HistoryPage<Option<i64>>, Error> {
        let history: HistoryPage<Option<i64>> = self
            .0
            .api_get(&["comments", id, "revisions"], &page.query())
            .await?;
        for r in &history.items {
            r.check_comment(None)?;
        }
        Ok(history)
    }
    pub async fn comment_version(
        &self,
        comment: &str,
        revision: &str,
    ) -> Result<CommentRevision, Error> {
        let data: CommentRevision = self
            .0
            .api_get(&["comments", comment, "revisions", revision], &[])
            .await?;
        data.version.check_comment(Some(revision))?;
        Ok(data)
    }
}
