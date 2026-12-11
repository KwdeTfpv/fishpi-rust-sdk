use super::request::perform;
use crate::accounts::text;
use fishpi_sdk::IdempotencyKey;
use serde_json::json;

call!(Java_dev_fishpi_mobile_data_DirectMessagesNative_send, env, handle, request: long, peer: str, key: jstr, content: jstr => {
    let key = IdempotencyKey::new(&text(env, &key)?)?;
    let body = text(env, &content)?;
    perform(handle, request, |s| async move {
        let r = s
            .conversations()
            .prepare_message(&peer, key, body)?
            .send()
            .await?;
        Ok(json!({"id":r.id,"peerId":r.peer_id,"sentAt":r.sent_at}))
    })
});

call!(Java_dev_fishpi_mobile_data_DirectMessagesNative_withdraw, env, handle, request: long, id: str, key: jstr => {
    let key = IdempotencyKey::new(&text(env, &key)?)?;
    perform(handle, request, |s| async move {
        let r = s.conversations().withdraw(&id, &key).await?;
        Ok(json!({"id":r.id,"peerId":r.peer_id,"removed":r.removed}))
    })
});

call!(Java_dev_fishpi_mobile_data_DirectMessagesNative_markRead, env, handle, request: long, peer: jstr, key: jstr => {
    let peer = if peer.is_null() {
        None
    } else {
        Some(text(env, &peer)?)
    };
    let key = IdempotencyKey::new(&text(env, &key)?)?;
    perform(handle, request, |s| async move {
        let api = s.conversations();
        let r = match peer {
            Some(id) => api.mark_read(&id, &key).await?,
            None => api.mark_all_read(&key).await?,
        };
        Ok(json!({"changed":r.changed}))
    })
});
