use super::{
    ArticleSummary, Community, Listing, PageRequest, PublicAuthor, TopicFeed, TopicOrder,
    size_param,
};
use crate::Error;
use serde::Deserialize;
use std::collections::HashSet;
use crate::validation::{is_ascii_digits, utf16_within};

#[derive(Debug, Clone, Deserialize)]
pub struct CityMember {
    #[serde(flatten)]
    pub member: PublicAuthor,
    #[serde(rename = "userIntro")]
    pub introduction: String,
}
#[derive(Debug, Clone, Copy, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Statistics {
    pub member_count: u64,
    pub article_count: u64,
    pub comment_count: u64,
    pub domain_count: u64,
    pub tag_count: u64,
    pub link_count: u64,
    pub online_visitor_count: u64,
    pub online_member_count: u64,
    pub peak_online_visitor_count: u64,
}
#[derive(Clone, Copy, Debug)]
pub struct DiscoverySample<'a> {
    size: u8,
    excluded: Option<&'a str>,
}
impl Default for DiscoverySample<'_> {
    fn default() -> Self {
        Self {
            size: 8,
            excluded: None,
        }
    }
}
impl<'a> DiscoverySample<'a> {
    pub fn new(size: u8, excluded: Option<&'a str>) -> Result<Self, Error> {
        if !(1..=20).contains(&size)
            || excluded.is_some_and(|s| {
                !(1..=32).contains(&s.len()) || !is_ascii_digits(s)
            })
        {
            return Err(Error::InvalidInput(
                "expected sample size 1..20 and optional 1..32 digit excluded article ID",
            ));
        }
        Ok(Self { size, excluded })
    }
}
#[derive(Deserialize)]
struct Items<T> {
    list: Vec<T>,
}
fn city(name: &str) -> Result<&str, Error> {
    if name.trim().is_empty() || !utf16_within(name, 0..=64) {
        return Err(Error::InvalidInput("invalid city name"));
    }
    Ok(name)
}
impl Community<'_> {
    pub async fn search(
        &self,
        keyword: &str,
        filter: TopicFeed,
    ) -> Result<Listing<ArticleSummary>, Error> {
        let keyword = keyword.trim();
        if !utf16_within(keyword, 1..=100) {
            return Err(Error::InvalidInput(
                "search keyword must be 1 to 100 characters",
            ));
        }
        let mut q = filter.query();
        q.push(("q", keyword.into()));
        self.0.get(&["search"], &q).await
    }
    pub async fn discover(
        &self,
        sample: DiscoverySample<'_>,
    ) -> Result<Vec<ArticleSummary>, Error> {
        let mut q = vec![size_param(sample.size)];
        if let Some(id) = sample.excluded {
            q.push(("excludeId", id.to_owned()));
        }
        let data: Items<ArticleSummary> = self.0.get(&["articles", "random"], &q).await?;
        let mut seen = HashSet::new();
        if data.list.len() > usize::from(sample.size)
            || data
                .list
                .iter()
                .any(|a| sample.excluded == Some(a.id.as_str()) || !seen.insert(&a.id))
        {
            return Err(Error::Protocol("invalid random article sample"));
        }
        Ok(data.list)
    }
    pub async fn city_articles(
        &self,
        name: &str,
        sort: TopicOrder,
        page: PageRequest,
    ) -> Result<Listing<ArticleSummary>, Error> {
        let mut q = page.query();
        q.push(("sort", sort.wire().into()));
        let data: Listing<ArticleSummary> =
            self.0.get(&["cities", city(name)?, "articles"], &q).await?;
        if data.list.iter().any(|a| a.anonymous) {
            return Err(Error::Protocol(
                "city feed linked an anonymous author to a location",
            ));
        }
        Ok(data)
    }
    pub async fn city_members(
        &self,
        name: &str,
        page: PageRequest,
    ) -> Result<Listing<CityMember>, Error> {
        self.0
            .get(&["cities", city(name)?, "users"], &page.query())
            .await
    }
    pub async fn recent_members(&self) -> Result<Vec<PublicAuthor>, Error> {
        let data: Items<PublicAuthor> = self.0.get(&["recent-members"], &[]).await?;
        if data.list.len() > 20 {
            return Err(Error::Protocol("unexpected recent member count"));
        }
        Ok(data.list)
    }
    pub async fn statistics(&self) -> Result<Statistics, Error> {
        self.0.get(&["statistics"], &[]).await
    }
}
