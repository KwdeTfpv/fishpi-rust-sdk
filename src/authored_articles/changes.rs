use super::{ArticleOptions, EditKind, PublishKind, options::validate_text};
use crate::Error;
use serde::Serialize;
use crate::validation::chars_within;

#[derive(Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct NewArticle {
    pub title: String,
    pub content: String,
    #[serde(rename = "type", skip_serializing_if = "Option::is_none")]
    pub kind: Option<PublishKind>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub anonymous: Option<bool>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub good_post: Option<bool>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub draft_id: Option<String>,
    #[serde(flatten)]
    pub options: ArticleOptions,
}
impl NewArticle {
    pub fn new(title: impl Into<String>, content: impl Into<String>) -> Self {
        Self {
            title: title.into(),
            content: content.into(),
            kind: None,
            anonymous: None,
            good_post: None,
            draft_id: None,
            options: ArticleOptions::default(),
        }
    }
    pub(super) fn validate(&self) -> Result<(), Error> {
        validate_text(Some(&self.title), Some(&self.content))?;
        let kind = self.kind.unwrap_or(PublishKind::Ordinary);
        self.options.validate(Some(EditKind::Publishable(kind)))?;
        if kind == PublishKind::Question && self.options.qna_offer_point.unwrap_or(0) < 20 {
            return Err(Error::InvalidInput(
                "a question requires at least 20 offer points",
            ));
        }
        let reward_content = self.options.reward_content.as_deref().unwrap_or("");
        if self.options.reward_point.unwrap_or(0) == 0 {
            if !reward_content.is_empty() {
                return Err(Error::InvalidInput(
                    "free articles must not contain paid content",
                ));
            }
        } else if chars_within(reward_content, 0..=3) {
            return Err(Error::InvalidInput(
                "paid content requires at least 4 characters",
            ));
        }
        if self.good_post == Some(true)
            && self
                .options
                .tags
                .as_deref()
                .is_some_and(|tags| tags.split(',').any(|tag| tag.trim() == "新人报道"))
        {
            return Err(Error::InvalidInput(
                "newcomer articles cannot be marked as reward posts",
            ));
        }
        Ok(())
    }
}

#[derive(Clone, Default, PartialEq, Serialize)]
pub struct ArticleEdit {
    #[serde(skip_serializing_if = "Option::is_none")]
    pub title: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub content: Option<String>,
    #[serde(rename = "type", skip_serializing_if = "Option::is_none")]
    pub kind: Option<EditKind>,
    #[serde(flatten)]
    pub options: ArticleOptions,
}
impl ArticleEdit {
    pub(super) fn validate(&self) -> Result<(), Error> {
        if *self == Self::default() {
            return Err(Error::InvalidInput("article edit requires a change"));
        }
        validate_text(self.title.as_deref(), self.content.as_deref())?;
        self.options.validate(self.kind)?;
        if self.options.reward_content.as_ref().is_some_and(|content| {
            (!content.is_empty() || self.options.reward_point.unwrap_or(0) > 0)
                && chars_within(content, 0..=3)
        }) {
            return Err(Error::InvalidInput(
                "paid content requires at least 4 characters",
            ));
        }
        Ok(())
    }
}
