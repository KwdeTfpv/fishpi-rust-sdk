mod calendar;
mod submission;
use crate::{
    Error, FishPi, Session,
    community::{Listing, PageRequest},
    resource::Reader,
};
pub use calendar::CalendarDate;
use serde::{Deserialize, Serialize};
pub use submission::*;

#[derive(Debug, Copy, Clone, PartialEq, Eq, Deserialize, Serialize)]
#[serde(rename_all = "lowercase")]
pub enum MediaKind {
    Image,
    Video,
}
#[derive(Debug, Clone)]
pub struct Media {
    pub url: String,
    pub kind: MediaKind,
    pub caption: String,
}
#[derive(Deserialize)]
struct MediaWire {
    url: String,
    #[serde(rename = "type")]
    kind: String,
    caption: String,
}
fn decode_media<'de, D: serde::Deserializer<'de>>(d: D) -> Result<Option<Media>, D::Error> {
    use serde::de::Error as _;
    let raw = Option::<MediaWire>::deserialize(d)?;
    match raw {
        Some(v) if !v.url.is_empty() => Ok(Some(Media {
            url: v.url,
            kind: match v.kind.as_str() {
                "image" => MediaKind::Image,
                "video" => MediaKind::Video,
                _ => return Err(D::Error::custom("unexpected milestone media type")),
            },
            caption: v.caption,
        })),
        _ => Ok(None),
    }
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Event {
    pub id: String,
    pub title: String,
    pub date: CalendarDate,
    #[serde(deserialize_with = "calendar::optional")]
    pub end_date: Option<CalendarDate>,
    pub link: String,
    #[serde(deserialize_with = "decode_media")]
    pub media: Option<Media>,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PublishedEvent {
    #[serde(flatten)]
    pub event: Event,
    pub content: String,
    pub content_html: String,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Submission {
    #[serde(flatten)]
    pub event: Event,
    #[serde(rename = "content")]
    pub saved_content: String,
    pub status: ReviewStatus,
    pub created_at: i64,
    pub updated_at: i64,
}
#[derive(Debug, Copy, Clone, PartialEq, Eq, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum ReviewStatus {
    Pending,
    Approved,
    Rejected,
}
impl ReviewStatus {
    fn wire(self) -> &'static str {
        match self {
            Self::Pending => "pending",
            Self::Approved => "approved",
            Self::Rejected => "rejected",
        }
    }
}
pub struct Milestones<'a>(Reader<'a>);
scoped!(FishPi, Milestones, milestones, guest);
scoped!(Session, MilestoneSubmissions, milestone_submissions, self);
impl Session {
    pub fn milestones(&self) -> Milestones<'_> {
        Milestones(Reader::Account(self))
    }
}
impl Milestones<'_> {
    pub async fn timeline(&self, page: PageRequest) -> Result<Listing<PublishedEvent>, Error> {
        self.0.get(&["milestones"], &page.query()).await
    }
    pub async fn event(&self, id: &str) -> Result<PublishedEvent, Error> {
        let v: PublishedEvent = self.0.get(&["milestones", id], &[]).await?;
        if v.event.id != id {
            return Err(Error::Protocol("unexpected milestone ID"));
        }
        Ok(v)
    }
}
pub struct MilestoneSubmissions<'a>(&'a Session);
impl MilestoneSubmissions<'_> {
    pub async fn list(
        &self,
        filter: Option<ReviewStatus>,
        page: PageRequest,
    ) -> Result<Listing<Submission>, Error> {
        let mut q = page.query();
        if let Some(s) = filter {
            q.push(("status", s.wire().into()));
        }
        self.0.api_get(&["me", "milestones"], &q).await
    }
    pub async fn detail(&self, id: &str) -> Result<Submission, Error> {
        let v: Submission = self.0.api_get(&["me", "milestones", id], &[]).await?;
        if v.event.id != id {
            return Err(Error::Protocol("unexpected submission ID"));
        }
        Ok(v)
    }
}
