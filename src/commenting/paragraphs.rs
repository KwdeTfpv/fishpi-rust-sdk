use super::{ParagraphAnchor, validate_id};
use crate::{
    Error, Pagination,
    community::{Listing, PageRequest},
    reading::{CommentDetail, CommentKind, CommentOrder, ParagraphState, Reading},
};
use serde::Deserialize;

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CurrentParagraph {
    pub id: ParagraphAnchor,
    pub kind: String,
    pub index: u64,
    pub snapshot: String,
    pub state: ParagraphState,
    pub comment_count: u64,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ParagraphPage {
    pub list: Vec<CurrentParagraph>,
    pub pagination: Pagination,
    pub content_html: Option<String>,
}

#[derive(Debug, Clone, Copy, Default)]
pub enum ParagraphFilter {
    #[default]
    Active,
    Orphaned,
    All,
}

impl ParagraphFilter {
    fn wire(self) -> &'static str {
        match self {
            Self::Active => "active",
            Self::Orphaned => "orphaned",
            Self::All => "all",
        }
    }
    fn includes(self, state: ParagraphState) -> bool {
        matches!(
            (self, state),
            (Self::All, _)
                | (Self::Active, ParagraphState::Active)
                | (Self::Orphaned, ParagraphState::Orphaned)
        )
    }
}

#[derive(Clone, Debug, Default)]
pub struct ParagraphCommentQuery {
    pub paragraph: Option<ParagraphAnchor>,
    pub state: ParagraphFilter,
    pub sort: CommentOrder,
    pub page: PageRequest,
}

impl Reading<'_> {
    pub async fn paragraphs(
        &self,
        article_id: &str,
        page: PageRequest,
        include_content: bool,
    ) -> Result<ParagraphPage, Error> {
        validate_id(article_id)?;
        let mut query = page.query();
        query.push(("includeContent", include_content.to_string()));
        let page: ParagraphPage = self
            .0
            .get(&["articles", article_id, "paragraphs"], &query)
            .await?;
        if page.content_html.is_some() != include_content
            || page
                .list
                .iter()
                .any(|p| !matches!(p.state, ParagraphState::Active))
        {
            return Err(Error::Protocol("invalid current paragraph page"));
        }
        Ok(page)
    }

    pub async fn paragraph_comments(
        &self,
        article_id: &str,
        options: ParagraphCommentQuery,
    ) -> Result<Listing<CommentDetail>, Error> {
        validate_id(article_id)?;
        let mut query = options.page.query();
        query.extend([
            ("state", options.state.wire().into()),
            ("sort", options.sort.wire().into()),
        ]);
        if let Some(anchor) = &options.paragraph {
            query.push(("paragraphId", anchor.as_str().to_owned()));
        }
        let page: Listing<CommentDetail> = self
            .0
            .get(&["articles", article_id, "paragraph-comments"], &query)
            .await?;
        for item in &page.list {
            if item.comment.article_id != article_id
                || item.kind != CommentKind::Paragraph
                || !item.paragraph.as_ref().is_some_and(|p| {
                    options.state.includes(p.state)
                        && options
                            .paragraph
                            .as_ref()
                            .is_none_or(|anchor| p.id == anchor.as_str())
                })
            {
                return Err(Error::Protocol("unexpected paragraph comment association"));
            }
        }
        Ok(page)
    }
}
