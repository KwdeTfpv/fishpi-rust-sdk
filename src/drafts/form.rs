use crate::{Error, reading::Statement};
use serde::{Deserialize, Serialize};
use crate::validation::{is_ascii_digits, utf16_within};

#[derive(Clone, Default, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct DraftHeading {
    pub title: String,
    pub tags: String,
    #[serde(rename = "type")]
    pub article_type: u8,
    pub column_id: String,
    pub column_title: String,
    pub chapter_no: String,
}

#[derive(Clone, Deserialize, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct DraftBody {
    pub content: String,
    pub thought_content: String,
    pub reward_content: String,
    pub reward_point: u32,
    pub qna_offer_point: u32,
    pub commentable: bool,
    pub anonymous: bool,
    pub notify_followers: bool,
    pub show_in_list: u8,
    pub statement: Statement,
}
impl Default for DraftBody {
    fn default() -> Self {
        Self {
            content: String::new(),
            thought_content: String::new(),
            reward_content: String::new(),
            reward_point: 0,
            qna_offer_point: 0,
            commentable: true,
            anonymous: false,
            notify_followers: false,
            show_in_list: 1,
            statement: Statement::None,
        }
    }
}

#[derive(Clone, Default, Serialize)]
pub struct DraftForm {
    #[serde(flatten)]
    pub heading: DraftHeading,
    #[serde(flatten)]
    pub body: DraftBody,
}
impl DraftForm {
    pub(super) fn validate(&self) -> Result<(), Error> {
        let h = &self.heading;
        let b = &self.body;
        if h.article_type > 6
            || b.show_in_list > 1
            || b.reward_point > i32::MAX as u32
            || b.qna_offer_point > i32::MAX as u32
        {
            return Err(Error::InvalidInput(
                "invalid draft type, visibility or points",
            ));
        }
        if h.column_id.len() > 19 || !is_ascii_digits(&h.column_id) {
            return Err(Error::InvalidInput("invalid draft column ID"));
        }
        for (text, max) in [
            (&h.title, 255),
            (&h.tags, 255),
            (&h.column_title, 64),
            (&h.chapter_no, 32),
            (&b.content, 1_024_000),
            (&b.thought_content, 1_024_000),
            (&b.reward_content, 102_400),
        ] {
            if !utf16_within(text, 0..=max) {
                return Err(Error::InvalidInput("draft field exceeds length limit"));
            }
        }
        if serde_json::to_vec(self)
            .map_err(|_| Error::InvalidInput("invalid draft"))?
            .len()
            > 8 * 1024 * 1024
        {
            return Err(Error::InvalidInput("draft exceeds 8 MiB"));
        }
        Ok(())
    }
}
#[derive(Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DraftSummary {
    pub id: String,
    pub summary: String,
    pub created_at: i64,
    pub updated_at: i64,
    #[serde(flatten)]
    pub heading: DraftHeading,
}
#[derive(Clone, Deserialize)]
pub struct DraftDetail {
    pub id: String,
    pub summary: String,
    #[serde(rename = "createdAt")]
    pub created_at: i64,
    #[serde(rename = "updatedAt")]
    pub updated_at: i64,
    #[serde(flatten)]
    pub heading: DraftHeading,
    #[serde(flatten)]
    pub body: DraftBody,
}
impl DraftDetail {
    pub fn into_form(self) -> DraftForm {
        DraftForm {
            heading: self.heading,
            body: self.body,
        }
    }
}
