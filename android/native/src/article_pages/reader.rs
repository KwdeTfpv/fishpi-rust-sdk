use super::feeds::summary;
use super::*;
use fishpi_sdk::reading::{CommentOrder, CommentPage, CommentQuery, ContentFormat, Vote};
pub(super) fn vote(v: Option<Vote>) -> i8 {
    match v {
        None => 0,
        Some(Vote::Up) => 1,
        Some(Vote::Down) => -1,
    }
}
pub(super) async fn detail(s: Session, id: String) -> NativeResult<Value> {
    target(&id)?;
    let d = s.reading().article(&id, true).await?;
    same(&id, &d.summary.id)?;
    let mut a = summary(&d.summary);
    a["type"] = d.summary.article_type.into();
    a["statement"] = json!(d.statement);
    a["qna"] = json!(
        d.qna
            .map(|q| json!({"offer":q.offer_point,"accepted":q.accepted}))
    );
    a["content"] = d.content.into();
    a["contentHtml"] = d.content_html.into();
    a["thought"] = matches!(d.content_format, ContentFormat::Thought).into();
    a["commentable"] = json!(d.commentable);
    a["rewardPoint"] = d.reward_point.into();
    a["rewarded"] = d.rewarded.into();
    a["rewardContent"] = if d.rewarded {
        d.reward_content
    } else {
        String::new()
    }
    .into();
    a["rewardContentHtml"] = if d.rewarded {
        d.reward_content_html
    } else {
        String::new()
    }
    .into();
    if let Some(i) = d.interactions {
        if let Some(v) = i.vote {
            same(&id, &v.id)?;
            a["vote"] = json!({"value":vote(v.vote),"up":v.up_count,"down":v.down_count});
        }
        if let Some(t) = i.thanks {
            same(&id, &t.id)?;
            a["thanks"] = json!({"selected":t.thanked,"count":t.thank_count,"cost":t.thank_point});
        }
        if let Some(v) = i.collection {
            same(&id, &v.target_id)?;
            a["collected"] = v.following.into();
        }
        if let Some(v) = i.subscription {
            same(&id, &v.target_id)?;
            a["subscribed"] = v.following.into();
        }
    }
    Ok(a)
}
pub(super) async fn comments(s: Session, id: String, n: i32, oldest: bool) -> NativeResult<Value> {
    target(&id)?;
    let CommentPage::Flat(x) = s
        .reading()
        .comments(
            &id,
            CommentQuery::Flat {
                page: page(n)?,
                sort: if oldest {
                    CommentOrder::Oldest
                } else {
                    CommentOrder::Latest
                },
            },
        )
        .await?
    else {
        return Err(NativeError::protocol("评论视图不符"));
    };
    listing(
        n,
        x.pagination,
        x.list
            .into_iter()
            .map(|x| discussion::row(&id, x))
            .collect::<NativeResult<_>>()?,
    )
}
pub(super) async fn locate_comment(s: Session, id: String, comment: String) -> NativeResult<Value> {
    target(&id)?;
    target(&comment)?;
    let loc = s
        .reading()
        .location(&comment, fishpi_sdk::reading::LocationView::Flat)
        .await?;
    same(&id, &loc.article_id)?;
    same(&comment, &loc.id)?;
    if loc.paragraph.is_some() {
        return Err(NativeError::protocol("热评不是普通评论"));
    }
    let n = i32::try_from(loc.page).map_err(|_| NativeError::protocol("评论页码无效"))?;
    let result = comments(s, id, n, true).await?;
    let row = result["rows"].as_array().and_then(|rows| {
        rows.iter()
            .find(|row| row["id"].as_str() == Some(comment.as_str()))
    });
    Ok(json!({"comment": row}))
}

pub(super) async fn heat(s: Session, id: String) -> NativeResult<Value> {
    target(&id)?;
    Ok(json!({"heat":s.reading().heat(&id).await?.local_connections}))
}
pub(super) async fn record_displayed(s: Session, id: String) -> NativeResult<Value> {
    target(&id)?;
    let r = s.content_actions().record_displayed_article(&id).await?;
    same(&id, &r.article_id)?;
    Ok(json!({"recorded":r.recorded}))
}
