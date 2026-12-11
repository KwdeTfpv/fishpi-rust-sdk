use super::{CalendarDate, Media, MediaKind, MilestoneSubmissions, ReviewStatus};
use crate::{Error, IdempotencyKey, Session};
use crate::session::checked;
use reqwest::{Method, Url};
use serde::{Deserialize, Serialize};
use crate::validation::{has_control_or_whitespace, utf16_within};

pub struct EventDraft {
    pub title: String,
    pub date: CalendarDate,
    pub end_date: Option<CalendarDate>,
    pub markdown: String,
    pub media: Option<Media>,
    pub link: Option<String>,
}
#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct Form {
    title: String,
    date: CalendarDate,
    #[serde(skip_serializing_if = "Option::is_none")]
    end_date: Option<CalendarDate>,
    content: String,
    #[serde(rename = "mediaURL", skip_serializing_if = "Option::is_none")]
    media_url: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    media_type: Option<MediaKind>,
    #[serde(skip_serializing_if = "Option::is_none")]
    media_caption: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    link: Option<String>,
}
fn address(v: &str) -> bool {
    if !utf16_within(v, 0..=1024)
        || has_control_or_whitespace(v)
        || v.contains('\\')
    {
        return false;
    }
    if v.starts_with('/') {
        return !v.starts_with("//");
    }
    Url::parse(v).is_ok_and(|u| {
        matches!(u.scheme(), "http" | "https")
            && u.has_host()
            && u.username().is_empty()
            && u.password().is_none()
    })
}
pub struct PreparedSubmission {
    session: Session,
    key: IdempotencyKey,
    form: Form,
}
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SubmissionReceipt {
    pub id: String,
    pub status: ReviewStatus,
    pub created_at: i64,
    pub updated_at: i64,
}
impl MilestoneSubmissions<'_> {
    pub fn prepare(
        &self,
        key: IdempotencyKey,
        event: EventDraft,
    ) -> Result<PreparedSubmission, Error> {
        let title = event.title.trim();
        if title.is_empty()
            || !utf16_within(title, 0..=255)
            || event.markdown.trim().is_empty()
            || !utf16_within(&event.markdown, 0..=102400)
        {
            return Err(Error::InvalidInput(
                "invalid milestone title or Markdown length",
            ));
        }
        if event.end_date.as_ref().is_some_and(|end| end < &event.date) {
            return Err(Error::InvalidInput("end date precedes the milestone"));
        }
        let link = event.link.filter(|s| !s.is_empty());
        if link.as_deref().is_some_and(|v| !address(v)) {
            return Err(Error::InvalidInput("invalid milestone link"));
        }
        let (url, kind, caption) = match event.media {
            Some(m) => {
                if !address(&m.url) || !utf16_within(&m.caption, 0..=255) {
                    return Err(Error::InvalidInput(
                        "invalid milestone media URL or caption",
                    ));
                }
                (Some(m.url), Some(m.kind), Some(m.caption))
            }
            None => (None, None, None),
        };
        Ok(PreparedSubmission {
            session: self.0.clone(),
            key,
            form: Form {
                title: title.into(),
                date: event.date,
                end_date: event.end_date,
                content: event.markdown,
                media_url: url,
                media_type: kind,
                media_caption: caption,
                link,
            },
        })
    }
}
impl PreparedSubmission {
    pub async fn submit(&self) -> Result<SubmissionReceipt, Error> {
        let receipt: SubmissionReceipt = self
            .session
            .api_write(Method::POST, &["milestones"], &self.key, &self.form)
            .await?;
        checked(
            receipt,
            |r| r.status == ReviewStatus::Pending && !r.id.is_empty(),
            "unexpected milestone submission receipt",
        )
    }
}
