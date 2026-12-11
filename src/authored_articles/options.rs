use crate::{Error, reading::Statement};
use serde::{Deserialize, Serialize, Serializer};
use crate::validation::{chars_within, has_control_or_whitespace, is_http_url};

#[derive(Clone, Copy, Debug, Eq, PartialEq, Serialize)]
#[repr(u8)]
#[serde(into = "u8")]
pub enum PublishKind {
    Ordinary = 0,
    Discussion = 1,
    CityBroadcast = 2,
    Question = 5,
    LongForm = 6,
}
impl From<PublishKind> for u8 {
    fn from(kind: PublishKind) -> Self {
        kind as u8
    }
}

#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub enum EditKind {
    Publishable(PublishKind),
    ExistingThought,
}
impl Serialize for EditKind {
    fn serialize<S: Serializer>(&self, serializer: S) -> Result<S::Ok, S::Error> {
        serializer.serialize_u8(match self {
            Self::Publishable(kind) => u8::from(*kind),
            Self::ExistingThought => 3,
        })
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize)]
#[serde(try_from = "u8", into = "u8")]
pub enum ListVisibility {
    Hidden,
    Listed,
}
impl TryFrom<u8> for ListVisibility {
    type Error = &'static str;
    fn try_from(value: u8) -> Result<Self, Self::Error> {
        match value {
            0 => Ok(Self::Hidden),
            1 => Ok(Self::Listed),
            _ => Err("invalid showInList"),
        }
    }
}
impl From<ListVisibility> for u8 {
    fn from(value: ListVisibility) -> Self {
        match value {
            ListVisibility::Hidden => 0,
            ListVisibility::Listed => 1,
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct ChapterNumber(u32);
impl ChapterNumber {
    pub fn new(value: u32) -> Result<Self, Error> {
        if (1..=i32::MAX as u32).contains(&value) {
            Ok(Self(value))
        } else {
            Err(Error::InvalidInput(
                "chapter number must be in 1..=2147483647",
            ))
        }
    }
    pub fn get(self) -> u32 {
        self.0
    }
}
impl Serialize for ChapterNumber {
    fn serialize<S: Serializer>(&self, serializer: S) -> Result<S::Ok, S::Error> {
        serializer.collect_str(&self.0)
    }
}

#[derive(Clone, Default, PartialEq, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct ArticleOptions {
    #[serde(skip_serializing_if = "Option::is_none")]
    pub tags: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub reward_point: Option<u64>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub reward_content: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub qna_offer_point: Option<u64>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub commentable: Option<bool>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub show_in_list: Option<ListVisibility>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub statement: Option<Statement>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub notify_followers: Option<bool>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub column_id: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub column_title: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub chapter_no: Option<ChapterNumber>,
    #[serde(rename = "columnCoverURL", skip_serializing_if = "Option::is_none")]
    pub column_cover_url: Option<String>,
}

impl ArticleOptions {
    pub(super) fn validate(&self, kind: Option<EditKind>) -> Result<(), Error> {
        if self.tags.as_ref().is_some_and(|s| !chars_within(s, 0..=255)) {
            return Err(Error::InvalidInput("article tags exceed 255 characters"));
        }
        if self
            .reward_content
            .as_ref()
            .is_some_and(|s| !chars_within(s, 0..=102_400))
        {
            return Err(Error::InvalidInput(
                "article reward content exceeds 102400 characters",
            ));
        }
        if self
            .column_title
            .as_ref()
            .is_some_and(|s| !chars_within(s, 0..=64))
        {
            return Err(Error::InvalidInput("column title exceeds 64 characters"));
        }
        if self.column_title.as_ref().is_some_and(|s| !s.is_empty())
            && self.column_id.as_ref().is_some_and(|s| !s.is_empty())
        {
            return Err(Error::InvalidInput(
                "choose an existing column or a new column title",
            ));
        }
        if self
            .column_cover_url
            .as_deref()
            .is_some_and(|s| !valid_cover(s))
        {
            return Err(Error::InvalidInput("invalid column cover URL"));
        }
        if kind.is_some()
            && kind != Some(EditKind::Publishable(PublishKind::LongForm))
            && (self.column_id.as_ref().is_some_and(|v| !v.is_empty())
                || self.column_title.as_ref().is_some_and(|v| !v.is_empty())
                || self
                    .column_cover_url
                    .as_ref()
                    .is_some_and(|v| !v.is_empty())
                || self.chapter_no.is_some())
        {
            return Err(Error::InvalidInput(
                "only long articles have column chapters",
            ));
        }
        match (kind, self.qna_offer_point) {
            (_, Some(1..=19)) | (Some(EditKind::Publishable(PublishKind::Question)), Some(0)) => {
                return Err(Error::InvalidInput(
                    "a question requires at least 20 offer points",
                ));
            }
            (Some(k), Some(v)) if k != EditKind::Publishable(PublishKind::Question) && v > 0 => {
                return Err(Error::InvalidInput("only a question can offer points"));
            }
            _ => (),
        }
        Ok(())
    }
}
fn valid_cover(s: &str) -> bool {
    if s.is_empty() {
        return true;
    }
    if !chars_within(s, 0..=1024)
        || s.contains('\\')
        || has_control_or_whitespace(s)
    {
        return false;
    }
    if s.starts_with('/') {
        return !s.starts_with("//");
    }
    is_http_url(s)
}

pub(super) fn validate_text(title: Option<&str>, content: Option<&str>) -> Result<(), Error> {
    if title.is_some_and(|s| s.trim().is_empty() || !chars_within(s, 0..=255)) {
        return Err(Error::InvalidInput(
            "article title must contain 1..=255 characters",
        ));
    }
    if content.is_some_and(|s| !chars_within(s, 4..=1_024_000)) {
        return Err(Error::InvalidInput(
            "article content must contain 4..=1024000 characters",
        ));
    }
    Ok(())
}
