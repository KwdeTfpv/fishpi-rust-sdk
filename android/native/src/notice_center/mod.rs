use crate::accounts::{NativeError, NativeResult, text};
use fishpi_sdk::{
    IdempotencyKey,
    community::{ArticleSummary, PublicAuthor},
    notifications::{
        CategoryCounts, Notification, NotificationCategory, NotificationQuery, ReadStatus,
    },
};
use serde_json::{Value, json};

fn actor_json(a: &PublicAuthor) -> Value {
    json!({"id":a.id,"userName":a.user_name,"nickname":a.user_nickname,"avatarUrl":a.user_avatar_url})
}

fn article_json(a: &ArticleSummary) -> Value {
    json!({"id":a.id,"title":a.title,"preview":a.preview,"commentCount":a.comment_count,"viewCount":a.view_count,"permalink":a.permalink,
        "author": if a.anonymous { None } else { Some(actor_json(&a.author)) }})
}

fn comment_json(m: &fishpi_sdk::notifications::NotificationComment) -> Value {
    json!({"id":m.id,"articleId":m.article_id,"content":m.content,"contentHtml":m.content_html,"permalink":m.permalink,
        "author":m.author.as_ref().map(actor_json)})
}

pub(crate) fn row(n: &Notification) -> Value {
    let c = n.content.as_ref();
    let article_id = c.and_then(|c| {
        c.article
            .as_ref()
            .map(|a| a.id.as_str())
            .or_else(|| c.comment.as_ref().map(|m| m.article_id.as_str()))
    });
    json!({"id":n.id,"type":n.notification_type,"category":n.category,"read":n.has_read,"title":n.title,"createdAt":n.created_at,
        "description":n.description,"descriptionHtml":n.description_html,"available":c.is_some(),"contentAvailable":c.is_some(),
        "articleId":article_id,
        "actor":c.and_then(|c| c.actor.as_ref()).map(|a| &a.user_name),"url":c.and_then(|c|c.url.as_ref()),
        "actorInfo":c.and_then(|c| c.actor.as_ref()).map(actor_json),
        "article":c.and_then(|c| c.article.as_ref()).map(article_json),
        "comment":c.and_then(|c| c.comment.as_ref()).map(comment_json)})
}

pub(crate) fn counts(c: &CategoryCounts) -> Value {
    json!({"commented":c.commented,"reply":c.reply,"at":c.at,"following":c.following,"point":c.point,"broadcast":c.broadcast,"sys-announce":c.sys_announce,"other":c.other})
}

fn category(value: &str) -> NativeResult<Option<NotificationCategory>> {
    if value == "all" {
        return Ok(None);
    }
    serde_json::from_value(Value::String(value.into()))
        .map(Some)
        .map_err(|_| NativeError::invalid("通知分类无效"))
}

call_session!(Java_dev_fishpi_mobile_data_NoticeNative_page, env, owner, s, group: jstr, status: jstr, page: int => {
    let mut query = NotificationQuery::default().with_page(
        page.try_into()
            .map_err(|_| NativeError::invalid("页码无效"))?,
        50,
    )?;
    query.category = category(&text(env, &group)?)?;
    query.status = match text(env, &status)?.as_str() {
        "all" => ReadStatus::All,
        "unread" => ReadStatus::Unread,
        "read" => ReadStatus::Read,
        _ => return Err(NativeError::invalid("阅读状态无效")),
    };
    let p = s.notifications().list(query).await?;
    if p.pagination.p != page as u64 || p.pagination.size != 50 {
        return Err(NativeError::protocol("通知分页与请求不符"));
    }
    let mut ids = std::collections::HashSet::new();
    if p.list.iter().any(|n| n.id.is_empty() || !ids.insert(n.id.as_str())) {
        return Err(NativeError::protocol("通知列表包含无效编号"));
    }
    Ok(
        json!({"rows":p.list.iter().map(row).collect::<Vec<_>>(),"page":p.pagination.p,"pageCount":p.pagination.page_count,"total":p.pagination.total}),
    )
});

call_session!(Java_dev_fishpi_mobile_data_NoticeNative_counts, _e, owner, s => {
    let c = s.notifications().unread_count().await?;
    Ok(json!({"unread":c.total,"categories":counts(&c.categories)}))
});

call_session!(Java_dev_fishpi_mobile_data_NoticeNative_detail, env, owner, s, id: str => {
    let n = s.notifications().detail(&id).await?;
    if n.id != id {
        return Err(NativeError::protocol("通知编号不一致"));
    }
    Ok(row(&n))
});

call_session!(Java_dev_fishpi_mobile_data_NoticeNative_change, env, owner, s, action: str, target: str, key: jstr => {
    let key = IdempotencyKey::new(&text(env, &key)?)?;
    let notices = s.notifications();
    let result = match action.as_str() {
        "read-one" => notices.mark_read(&target, &key).await?,
        "read-group" => notices.mark_many_read(category(&target)?, &key).await?,
        "delete-one" => notices.delete(&target, &key).await?,
        "delete-group" => {
            notices
                .delete_category(
                    category(&target)?
                        .ok_or_else(|| NativeError::invalid("请选择具体的通知分类"))?,
                    &key,
                )
                .await?
        }
        _ => return Err(NativeError::invalid("通知操作无效")),
    };
    Ok(json!({"changed":result.changed}))
});

