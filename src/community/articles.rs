use super::{Community, Listing, PageRequest};
use crate::Error;
use serde::Deserialize;

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PublicAuthor {
    pub id: String,
    pub user_name: String,
    pub user_nickname: String,
    #[serde(rename = "userAvatarURL")]
    pub user_avatar_url: String,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Stick {
    pub active: bool,
    pub permanent: bool,
    pub expires_at: Option<i64>,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ArticleSummary {
    pub id: String,
    pub title: String,
    pub preview: String,
    pub tags: String,
    #[serde(rename = "type")]
    pub article_type: i64,
    pub anonymous: bool,
    pub author: PublicAuthor,
    pub permalink: String,
    pub created_at: i64,
    pub updated_at: i64,
    pub comment_count: u64,
    pub view_count: u64,
    pub perfect: Option<bool>,
    pub stick: Option<Stick>,
}

#[derive(Debug, Clone, Copy, Default)]
pub enum TopicOrder {
    #[default]
    Latest,
    Active,
    Hot,
    Comments,
}
impl TopicOrder {
    pub(crate) fn wire(self) -> &'static str {
        match self {
            Self::Latest => "latest",
            Self::Active => "active",
            Self::Hot => "hot",
            Self::Comments => "comments",
        }
    }
}
#[derive(Debug, Clone, Copy, Default)]
pub enum TopicKind {
    #[default]
    All,
    Recent,
    Long,
}
impl TopicKind {
    pub(crate) fn wire(self) -> &'static str {
        match self {
            Self::All => "all",
            Self::Recent => "recent",
            Self::Long => "long",
        }
    }
}

#[derive(Debug, Clone, Copy, Default)]
pub struct TopicFeed {
    pub sort: TopicOrder,
    pub kind: TopicKind,
    pub page: PageRequest,
}
impl TopicFeed {
    pub(super) fn query(self) -> Vec<(&'static str, String)> {
        let mut query = self.page.query();
        query.extend([
            ("sort", self.sort.wire().into()),
            ("type", self.kind.wire().into()),
        ]);
        query
    }
}

#[derive(Debug, Clone, Copy, Default)]
pub enum ArticleOrder {
    #[default]
    Latest,
    Active,
    Hot,
    Comments,
    MonthComments,
}
impl ArticleOrder {
    fn wire(self) -> &'static str {
        match self {
            Self::Latest => "latest",
            Self::Active => "active",
            Self::Hot => "hot",
            Self::Comments => "comments",
            Self::MonthComments => "month-comments",
        }
    }
}
#[derive(Debug, Clone, Copy, Default)]
pub enum ArticleKind {
    #[default]
    Recent,
    Long,
    Qna,
    Perfect,
}
impl ArticleKind {
    fn wire(self) -> &'static str {
        match self {
            Self::Recent => "recent",
            Self::Long => "long",
            Self::Qna => "qna",
            Self::Perfect => "perfect",
        }
    }
}
#[derive(Debug, Clone, Copy, Default)]
pub struct ArticleFeed {
    pub sort: ArticleOrder,
    pub kind: ArticleKind,
    pub page: PageRequest,
}
impl Community<'_> {
    pub async fn articles(&self, filter: ArticleFeed) -> Result<Listing<ArticleSummary>, Error> {
        let mut query = filter.page.query();
        query.extend([
            ("sort", filter.sort.wire().into()),
            ("type", filter.kind.wire().into()),
        ]);
        self.0.get(&["articles"], &query).await
    }
}
