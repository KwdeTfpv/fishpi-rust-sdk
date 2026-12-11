use super::{CommentInteractions, ParagraphState, Reading};
use crate::{
    Error, Pagination,
    community::{Listing, PageRequest, PublicAuthor},
};
use serde::Deserialize;

#[derive(Clone, Copy, Debug, Default)]
pub enum CommentOrder {
    #[default]
    Oldest,
    Latest,
    Hot,
}
impl CommentOrder {
    pub(crate) fn wire(self) -> &'static str {
        match self {
            Self::Oldest => "oldest",
            Self::Latest => "latest",
            Self::Hot => "hot",
        }
    }
}

#[derive(Clone, Debug)]
pub enum CommentQuery {
    Flat {
        page: PageRequest,
        sort: CommentOrder,
    },
    Threads {
        page: u32,
    },
    Replies {
        root_id: String,
        page: u32,
    },
}
impl Default for CommentQuery {
    fn default() -> Self {
        Self::Flat {
            page: PageRequest::default(),
            sort: CommentOrder::Oldest,
        }
    }
}

#[derive(Clone, Debug)]
pub struct CommentText {
    pub markdown: String,
    pub html: String,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(from = "Row")]
pub struct Comment {
    pub id: String,
    pub article_id: String,
    pub parent_id: String,
    pub content: Option<CommentText>,
    pub created_at: i64,
    pub anonymous: bool,
    pub author: PublicAuthor,
    pub interactions: Option<CommentInteractions>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct Row {
    id: String,
    article_id: String,
    parent_id: String,
    content: String,
    content_html: String,
    content_visible: bool,
    created_at: i64,
    anonymous: bool,
    author: PublicAuthor,
    interactions: Option<CommentInteractions>,
}
impl From<Row> for Comment {
    fn from(mut row: Row) -> Self {
        if row.anonymous {
            row.author.id.clear();
        }
        Self {
            id: row.id,
            article_id: row.article_id,
            parent_id: row.parent_id,
            content: row.content_visible.then_some(CommentText {
                markdown: row.content,
                html: row.content_html,
            }),
            created_at: row.created_at,
            anonymous: row.anonymous,
            author: row.author,
            interactions: if row.content_visible {
                row.interactions
            } else {
                None
            },
        }
    }
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Thread {
    #[serde(flatten)]
    pub root: Comment,
    pub reply_count: u64,
    pub replies: Vec<Comment>,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Replies {
    pub root_id: String,
    pub list: Vec<Comment>,
    pub pagination: Pagination,
}

#[derive(Clone, Debug)]
pub enum CommentPage {
    Flat(Listing<Comment>),
    Threads(Listing<Thread>),
    Replies(Replies),
}

#[derive(Clone, Debug, Deserialize)]
pub struct Paragraph {
    pub id: String,
    pub kind: String,
    pub index: i64,
    pub state: ParagraphState,
}

#[derive(Clone, Debug, Deserialize)]
pub struct CommentDetail {
    #[serde(flatten)]
    pub comment: Comment,
    #[serde(rename = "type")]
    pub kind: CommentKind,
    pub paragraph: Option<Paragraph>,
    pub permalink: String,
}

#[derive(Clone, Copy, Debug, Deserialize, PartialEq, Eq)]
#[serde(try_from = "u8")]
pub enum CommentKind {
    Normal,
    Paragraph,
}
impl TryFrom<u8> for CommentKind {
    type Error = &'static str;
    fn try_from(value: u8) -> Result<Self, Self::Error> {
        match value {
            0 => Ok(Self::Normal),
            1 => Ok(Self::Paragraph),
            _ => Err("invalid comment type"),
        }
    }
}

impl Reading<'_> {
    pub async fn comments(&self, id: &str, query: CommentQuery) -> Result<CommentPage, Error> {
        let path = ["articles", id, "comments"];
        match query {
            CommentQuery::Flat { page, sort } => {
                let mut params = page.query();
                params.push(("sort", sort.wire().to_owned()));
                self.0.get(&path, &params).await.map(CommentPage::Flat)
            }
            CommentQuery::Threads { page } => {
                let mut params = PageRequest::new(page, 20)?.query();
                params.push(("view", "threads".into()));
                let page: Listing<Thread> = self.0.get(&path, &params).await?;
                if page
                    .list
                    .iter()
                    .any(|t| t.replies.len() > 3 || t.replies.len() as u64 > t.reply_count)
                {
                    return Err(Error::Protocol("invalid thread reply preview"));
                }
                Ok(CommentPage::Threads(page))
            }
            CommentQuery::Replies { page, root_id } => {
                if root_id.trim().is_empty() {
                    return Err(Error::InvalidInput("reply pages require a root comment ID"));
                }
                let mut params = PageRequest::new(page, 20)?.query();
                params.extend([("view", "replies".into()), ("rootId", root_id.clone())]);
                let replies: Replies = self.0.get(&path, &params).await?;
                if replies.root_id != root_id {
                    return Err(Error::Protocol("unexpected reply thread"));
                }
                Ok(CommentPage::Replies(replies))
            }
        }
    }

    pub async fn comment(&self, id: &str) -> Result<CommentDetail, Error> {
        self.0.get(&["comments", id], &[]).await
    }
}
