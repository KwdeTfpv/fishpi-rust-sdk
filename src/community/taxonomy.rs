use super::{ArticleSummary, Community, Listing, PageRequest, TopicFeed};
use crate::Error;
use serde::Deserialize;

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Domain {
    pub id: String,
    pub title: String,
    pub uri: String,
    pub description: String,
    #[serde(rename = "iconURL")]
    pub icon_url: String,
    pub tag_count: u64,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Tag {
    pub id: String,
    pub title: String,
    pub uri: String,
    pub description: String,
    #[serde(rename = "iconURL")]
    pub icon_url: String,
    pub article_count: u64,
    pub follower_count: u64,
}

impl Community<'_> {
    pub async fn domains(&self, page: PageRequest) -> Result<Listing<Domain>, Error> {
        self.0.get(&["domains"], &page.query()).await
    }
    pub async fn domain(&self, id: &str) -> Result<Domain, Error> {
        self.0.get(&["domains", id], &[]).await
    }
    pub async fn tags(&self, page: PageRequest) -> Result<Listing<Tag>, Error> {
        self.0.get(&["tags"], &page.query()).await
    }
    pub async fn tag(&self, id: &str) -> Result<Tag, Error> {
        self.0.get(&["tags", id], &[]).await
    }
    pub async fn domain_tags(
        &self,
        domain: &str,
        page: PageRequest,
    ) -> Result<Listing<Tag>, Error> {
        self.0
            .get(&["domains", domain, "tags"], &page.query())
            .await
    }
    pub async fn domain_articles(
        &self,
        domain: &str,
        filter: TopicFeed,
    ) -> Result<Listing<ArticleSummary>, Error> {
        self.0
            .get(&["domains", domain, "articles"], &filter.query())
            .await
    }
    pub async fn tag_articles(
        &self,
        tag: &str,
        filter: TopicFeed,
    ) -> Result<Listing<ArticleSummary>, Error> {
        self.0
            .get(&["tags", tag, "articles"], &filter.query())
            .await
    }
}
