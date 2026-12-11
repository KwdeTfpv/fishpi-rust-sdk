use crate::accounts::{NativeError, NativeResult, text};
use fishpi_sdk::{
    IdempotencyKey, Pagination,
    community::PageRequest,
    milestones::{
        CalendarDate, Event, EventDraft, Media, MediaKind, PublishedEvent, ReviewStatus,
        Submission,
    },
};
use jni::sys::jint;
use serde_json::{Value, json};

fn page(p: jint) -> NativeResult<PageRequest> {
    Ok(PageRequest::new(
        p.try_into().map_err(|_| NativeError::invalid("页码无效"))?,
        20,
    )?)
}

fn listing(rows: Vec<Value>, p: Pagination, requested: jint) -> NativeResult<Value> {
    if p.p != requested as u64 || (rows.is_empty() && p.p < p.page_count) {
        return Err(NativeError::protocol("大事记分页不一致"));
    }
    Ok(json!({
        "rows": rows,
        "page": p.p,
        "hasMore": p.p < p.page_count && p.p < 42_949_672,
    }))
}

fn media_kind(kind: MediaKind) -> &'static str {
    match kind {
        MediaKind::Image => "image",
        MediaKind::Video => "video",
    }
}

fn media_value(media: &Media) -> Value {
    json!({
        "url": media.url,
        "kind": media_kind(media.kind),
        "caption": media.caption,
    })
}

fn event_value(event: &Event) -> Value {
    json!({
        "id": event.id,
        "title": event.title,
        "date": event.date.as_str(),
        "endDate": event.end_date.as_ref().map(CalendarDate::as_str),
        "link": event.link,
        "media": event.media.as_ref().map(media_value),
    })
}

fn published_value(event: &PublishedEvent) -> Value {
    let mut value = event_value(&event.event);
    value["content"] = json!(event.content);
    value["contentHtml"] = json!(event.content_html);
    value
}

fn review_wire(status: ReviewStatus) -> &'static str {
    match status {
        ReviewStatus::Pending => "pending",
        ReviewStatus::Approved => "approved",
        ReviewStatus::Rejected => "rejected",
    }
}

fn review_parse(value: &str) -> NativeResult<Option<ReviewStatus>> {
    match value.trim() {
        "" => Ok(None),
        "pending" => Ok(Some(ReviewStatus::Pending)),
        "approved" => Ok(Some(ReviewStatus::Approved)),
        "rejected" => Ok(Some(ReviewStatus::Rejected)),
        _ => Err(NativeError::invalid("投稿状态无效")),
    }
}

fn submission_value(submission: &Submission) -> Value {
    let mut value = event_value(&submission.event);
    value["content"] = json!(submission.saved_content);
    value["status"] = json!(review_wire(submission.status));
    value["createdAt"] = json!(submission.created_at);
    value["updatedAt"] = json!(submission.updated_at);
    value
}

fn optional_date(value: String) -> NativeResult<Option<CalendarDate>> {
    if value.trim().is_empty() {
        return Ok(None);
    }
    Ok(Some(CalendarDate::parse(value.trim())?))
}

call_session!(Java_dev_fishpi_mobile_data_MilestonesNative_timeline, _e, owner, s, p: int => {
    let r = s.milestones().timeline(page(p)?).await?;
    listing(r.list.iter().map(published_value).collect(), r.pagination, p)
});

call_session!(Java_dev_fishpi_mobile_data_MilestonesNative_event, e, owner, s, id: str => {
    let event = s.milestones().event(&id).await?;
    Ok(published_value(&event))
});

call_session!(Java_dev_fishpi_mobile_data_MilestonesNative_submissions, e, owner, s, status: jstr, p: int => {
    let filter = review_parse(&text(e, &status)?)?;
    let r = s
        .milestone_submissions()
        .list(filter, page(p)?)
        .await?;
    listing(
        r.list.iter().map(submission_value).collect(),
        r.pagination,
        p,
    )
});

call_session!(Java_dev_fishpi_mobile_data_MilestonesNative_submission, e, owner, s, id: str => {
    let submission = s.milestone_submissions().detail(&id).await?;
    Ok(submission_value(&submission))
});

call_session!(Java_dev_fishpi_mobile_data_MilestonesNative_submit, e, owner, s, key: jstr, title: jstr, date: jstr, end_date: jstr, markdown: jstr, link: jstr, media_url: jstr, media_type: jstr, media_caption: jstr => {
    let key = IdempotencyKey::new(&text(e, &key)?)?;
    let title = text(e, &title)?;
    let date = CalendarDate::parse(text(e, &date)?.trim())?;
    let end_date = optional_date(text(e, &end_date)?)?;
    let markdown = text(e, &markdown)?;
    let link = text(e, &link)?;
    let media_url = text(e, &media_url)?;
    let media_type = text(e, &media_type)?;
    let media_caption = text(e, &media_caption)?;
    let media = if media_url.trim().is_empty() {
        None
    } else {
        let kind = match media_type.trim() {
            "image" => MediaKind::Image,
            "video" => MediaKind::Video,
            _ => return Err(NativeError::invalid("附件类型无效")),
        };
        Some(Media {
            url: media_url,
            kind,
            caption: media_caption,
        })
    };
    let receipt = s
        .milestone_submissions()
        .prepare(
            key,
            EventDraft {
                title,
                date,
                end_date,
                markdown,
                media,
                link: if link.is_empty() { None } else { Some(link) },
            },
        )?
        .submit()
        .await?;
    Ok(json!({
        "id": receipt.id,
        "status": review_wire(receipt.status),
        "createdAt": receipt.created_at,
        "updatedAt": receipt.updated_at,
    }))
});
