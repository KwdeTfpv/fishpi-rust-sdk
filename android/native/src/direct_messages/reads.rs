use super::{request::perform, view};
use crate::accounts::{NativeError, text};
use fishpi_sdk::conversations::HistoryCursor;
use serde_json::json;

call!(Java_dev_fishpi_mobile_data_DirectMessagesNative_profile, env, handle, request: long, username: jstr => {
    let name = text(env, &username)?;
    perform(handle, request, |s| async move {
        let p = s.member_pages().profile(&name, false).await?;
        Ok(
            json!({"id":p.id,"userName":p.user_name,"nickname":p.user_nickname,"avatar":p.avatar_url,"available":true,"builtin":false}),
        )
    })
});

call!(Java_dev_fishpi_mobile_data_DirectMessagesNative_list, _e, handle, request: long, page: long => {
    let page = u64::try_from(page).map_err(|_| NativeError::invalid("页码无效"))?;
    perform(handle, request, |s| async move {
        let page = s.conversations().list(Some(page), Some(50)).await?;
        let p = page.pagination;
        Ok(
            json!({"rows":page.list.into_iter().map(view::conversation).collect::<Vec<_>>(),"page":p.p,"pageCount":p.page_count,"total":p.total}),
        )
    })
});

call!(Java_dev_fishpi_mobile_data_DirectMessagesNative_conversation, env, handle, request: long, peer: str => {
    perform(handle, request, |s| async move {
        Ok(view::conversation(
            s.conversations().conversation(&peer).await?,
        ))
    })
});

call!(Java_dev_fishpi_mobile_data_DirectMessagesNative_history, env, handle, request: long, peer: str, before: jstr => {
    let cursor = if before.is_null() {
        HistoryCursor::Latest
    } else {
        HistoryCursor::Before(text(env, &before)?)
    };
    perform(handle, request, |s| async move {
        let page = s.conversations().history(&peer, &cursor, Some(50)).await?;
        Ok(
            json!({"peerId":page.peer_id,"peer":view::peer(page.peer),"rows":page.list.into_iter().map(view::message).collect::<Vec<_>>(),"more":page.has_more,"before":page.next_before}),
        )
    })
});

call!(Java_dev_fishpi_mobile_data_DirectMessagesNative_message, env, handle, request: long, id: str => {
    perform(handle, request, |s| async move {
        let detail = s.conversations().message(&id).await?;
        Ok(json!({"peerId":detail.peer_id,"row":view::message(detail.message)}))
    })
});

call!(Java_dev_fishpi_mobile_data_DirectMessagesNative_unread, _e, handle, request: long => {
    perform(handle, request, |s| async move {
        Ok(json!({"count":s.conversations().unread_count().await?}))
    })
});
