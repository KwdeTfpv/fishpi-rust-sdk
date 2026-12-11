use super::{listing, page_request};
use crate::accounts::{NativeError, text};
use fishpi_sdk::{IdempotencyKey, breezemoons::Breezemoon};
use serde_json::{Value, json};

fn entry(row: Breezemoon) -> Value {
    json!({"id": row.id, "authorId": row.author.id, "author": row.author.user_name, "nickname": row.author.user_nickname,
        "avatar": row.author.user_avatar_url, "content": row.content, "html": row.content_html,
        "createdAt": row.created_at, "updatedAt": row.updated_at})
}

call_session!(Java_dev_fishpi_mobile_data_HomeFeedNative_timeline, _e, handle, s, page: int => {
    let request = page_request(page)?;
    let result = s.breezemoons().list(request).await?;
    listing(page, result.pagination, result.list.into_iter().map(entry).collect())
});

call_session!(Java_dev_fishpi_mobile_data_HomeFeedNative_authorTimeline, env, handle, s, name: str, page: int => {
    let request = page_request(page)?;
    let result = s.breezemoons().by_author(&name, request).await?;
    listing(page, result.pagination, result.list.into_iter().map(entry).collect())
});

call_session!(Java_dev_fishpi_mobile_data_HomeFeedNative_publish, env, handle, s, key: jstr, content: jstr => {
    let key = IdempotencyKey::new(&text(env, &key)?)?;
    let content = text(env, &content)?;
    let receipt = s.my_breezemoons().prepare_publish(key, &content)?.submit().await?;
    if receipt.id.is_empty() || receipt.author.id.is_empty() { return Err(NativeError::protocol("清风发布回执缺少标识")); }
    Ok(entry(receipt))
});
