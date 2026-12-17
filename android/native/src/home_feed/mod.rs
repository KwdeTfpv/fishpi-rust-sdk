mod activity;
mod hot_comment;
mod timeline;

use crate::accounts::{NativeError, NativeResult};
use fishpi_sdk::{Pagination, community::{ArticleFeed, ArticleKind, ArticleOrder, PageRequest}};
use jni::sys::jint;
use serde_json::{Value, json};

fn page_request(page: jint) -> NativeResult<PageRequest> {
    let page = u32::try_from(page).map_err(|_| NativeError::invalid("页码无效"))?;
    Ok(PageRequest::new(page, 20)?)
}

fn listing(page: jint, pagination: Pagination, rows: Vec<Value>) -> NativeResult<Value> {
    if pagination.p != page as u64 {
        return Err(NativeError::protocol("服务返回的页码不符"));
    }
    let more = pagination.p < pagination.page_count;
    Ok(json!({"rows": rows, "page": pagination.p, "hasMore": more && page < 42_949_672}))
}

call_session!(Java_dev_fishpi_mobile_data_HomeFeedNative_recentArticles, _e, handle, s, page: int => {
    let filter = ArticleFeed { page: page_request(page)?, kind: ArticleKind::Recent, sort: ArticleOrder::Latest };
    let result = s.community().articles(filter).await?;
    let rows = result.list.into_iter().map(|a| json!({
        "id": a.id, "title": a.title, "tags": a.tags, "anonymous": a.anonymous,
        "author": if a.anonymous { String::new() } else { a.author.user_name },
        "preview": a.preview, "views": a.view_count,
        "nickname": if a.anonymous { String::new() } else { a.author.user_nickname },
        "avatar": if a.anonymous { String::new() } else { a.author.user_avatar_url },
        "createdAt": a.created_at, "comments": a.comment_count, "perfect": a.perfect,
        "stickActive": a.stick.map(|v| v.active)
    })).collect();
    listing(page, result.pagination, rows)
});
