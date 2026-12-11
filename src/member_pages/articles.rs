use super::MemberPages;
use crate::{
    Error,
    community::{ArticleSummary, Listing, PageRequest, TopicKind, TopicOrder},
    reading::{Comment, CommentKind},
};
use serde::Deserialize;

#[derive(Clone, Copy, Debug, Default)]
pub struct MemberArticleFilter {
    pub sort: TopicOrder,
    pub kind: Option<TopicKind>,
    pub page: PageRequest,
}
impl MemberArticleFilter {
    fn query(self) -> Vec<(&'static str, String)> {
        let mut params = self.page.query();
        params.push(("sort", self.sort.wire().into()));
        if let Some(kind) = self.kind {
            params.push(("type", kind.wire().into()));
        }
        params
    }
}

#[derive(Clone, Copy, Debug, Default)]
pub enum WatchingSource {
    #[default]
    All,
    Users,
    Tags,
}
impl WatchingSource {
    fn wire(self) -> &'static str {
        match self {
            Self::All => "all",
            Self::Users => "users",
            Self::Tags => "tags",
        }
    }
}
#[derive(Clone, Debug, Deserialize)]
pub struct MemberComment {
    #[serde(flatten)]
    pub comment: Comment,
    #[serde(rename = "type")]
    pub kind: CommentKind,
    pub article: ArticleSummary,
}

fn reject_linked_anonymous(page: &Listing<ArticleSummary>) -> Result<(), Error> {
    if page.list.iter().any(|article| article.anonymous) {
        return Err(Error::Protocol(
            "member feed links an anonymous article to its author",
        ));
    }
    Ok(())
}

impl MemberPages<'_> {
    pub async fn articles(
        &self,
        name: &str,
        filter: MemberArticleFilter,
    ) -> Result<Listing<ArticleSummary>, Error> {
        let page: Listing<ArticleSummary> = self
            .0
            .get(&["users", name, "articles"], &filter.query())
            .await?;
        reject_linked_anonymous(&page)?;
        Ok(page)
    }
    pub async fn saved_articles(
        &self,
        name: &str,
        filter: MemberArticleFilter,
    ) -> Result<Listing<ArticleSummary>, Error> {
        self.0
            .get(&["users", name, "following", "articles"], &filter.query())
            .await
    }
    pub async fn subscribed_articles(
        &self,
        name: &str,
        filter: MemberArticleFilter,
    ) -> Result<Listing<ArticleSummary>, Error> {
        self.0
            .get(&["users", name, "watching", "articles"], &filter.query())
            .await
    }
    pub async fn watching(
        &self,
        name: &str,
        source: WatchingSource,
        filter: MemberArticleFilter,
    ) -> Result<Listing<ArticleSummary>, Error> {
        let mut query = filter.query();
        query.push(("source", source.wire().into()));
        let page = self.0.get(&["users", name, "watching"], &query).await?;
        if matches!(source, WatchingSource::Users) {
            reject_linked_anonymous(&page)?;
        }
        Ok(page)
    }
    pub async fn comments(
        &self,
        name: &str,
        page: PageRequest,
    ) -> Result<Listing<MemberComment>, Error> {
        let page: Listing<MemberComment> = self
            .0
            .get(&["users", name, "comments"], &page.query())
            .await?;
        if page.list.iter().any(|row| row.comment.anonymous) {
            return Err(Error::Protocol(
                "member feed links an anonymous comment to its author",
            ));
        }
        Ok(page)
    }
}
