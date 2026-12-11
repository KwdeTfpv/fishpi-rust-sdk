use super::{CommentKind, Reading};
use crate::Error;
use serde::Deserialize;

#[derive(Clone, Copy, Debug, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum ParagraphState {
    Active,
    Orphaned,
}

#[derive(Clone, Debug, Deserialize)]
pub struct ParagraphGroup {
    pub id: String,
    pub state: ParagraphState,
}

#[derive(Clone, Copy, Debug, Default)]
pub enum LocationView {
    #[default]
    Flat,
    Threads,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CommentLocation {
    pub id: String,
    pub article_id: String,
    #[serde(rename = "type")]
    pub kind: CommentKind,
    pub page: u32,
    pub size: u8,
    pub paragraph: Option<ParagraphGroup>,
    pub root_id: Option<String>,
    pub reply_page: Option<u32>,
}

impl Reading<'_> {
    pub async fn location(&self, id: &str, view: LocationView) -> Result<CommentLocation, Error> {
        let params = match view {
            LocationView::Flat => Vec::new(),
            LocationView::Threads => vec![("view", "threads".to_owned())],
        };
        let location: CommentLocation = self.0.get(&["comments", id, "location"], &params).await?;
        if location.size != 20
            || location.page == 0
            || (location.kind == CommentKind::Paragraph) != location.paragraph.is_some()
        {
            return Err(Error::Protocol("invalid comment location"));
        }
        if matches!(view, LocationView::Threads) && location.kind == CommentKind::Normal {
            match (&location.root_id, location.reply_page) {
                (Some(root), Some(n)) if !root.is_empty() && (root == &location.id) == (n == 0) => {
                }
                _ => return Err(Error::Protocol("invalid threaded comment location")),
            }
        }
        Ok(location)
    }
}
