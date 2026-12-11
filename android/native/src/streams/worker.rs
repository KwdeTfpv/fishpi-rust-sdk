use super::{chat, snapshot};
use crate::accounts::{NativeError, NativeResult};
use fishpi_sdk::{
    Session,
    community::PageRequest,
    realtime::{Channel, ChatEvent, RealtimeEvent, Subscription, SubscriptionUpdate},
};
use serde_json::{Value, json};
use tokio::sync::{mpsc, watch};

type Output = mpsc::Sender<NativeResult<Value>>;
async fn send(out: &Output, frame: Value) -> NativeResult<()> {
    out.send(Ok(frame))
        .await
        .map_err(|_| NativeError::invalid("实时读取已结束"))
}
async fn reconcile(
    s: &Session,
    ch: &Channel,
    sub: Option<&Subscription>,
    out: &Output,
    reason: &str,
) -> NativeResult<()> {
    match ch {
        Channel::Breezemoons => {
            return send(out, json!({"type":"breezemoonsChanged","reason":reason})).await;
        }
        Channel::Article(id) => {
            return send(
                out,
                json!({"type":"articleChanged","articleId":id,"reason":reason}),
            )
            .await;
        }
        _ => (),
    }
    send(out, json!({"type":"refreshing"})).await?;
    let frame = match snapshot::read(s, ch, sub).await {
        Ok(data) => json!({"type":"snapshot","reason":reason,"data":data}),
        Err(error) => json!({"type":"syncError","error":error.json()}),
    };
    send(out, frame).await
}
async fn roster(s: &Session) -> NativeResult<Value> {
    let users = s.chatroom().online_users(PageRequest::new(1, 50)?).await?;
    Ok(
        json!({"type":"roster","onlineCount":users.pagination.total,"onlineUsers":users.list.into_iter().map(|u|json!({"name":u.user_name,"avatar":u.user_avatar_url,"id":u.id})).collect::<Vec<_>>(),
        "nodesComplete":users.nodes_complete,"sampledAt":users.nodes_sampled_at,"moreUsers":users.has_more}),
    )
}
async fn consume(
    s: &Session,
    ch: &Channel,
    sub: &Subscription,
    out: &Output,
    update: SubscriptionUpdate,
) -> NativeResult<()> {
    match update {
        SubscriptionUpdate::Ready { expires_at, node_name } => {
            send(
                out,
                json!({"type":"ready","expiresAt":expires_at,"nodeName":node_name}),
            )
            .await?;
            reconcile(s, ch, Some(sub), out, "ready").await
        }
        SubscriptionUpdate::Reconnecting => send(out, json!({"type":"reconnecting"})).await,
        SubscriptionUpdate::Reconcile
        | SubscriptionUpdate::Event(RealtimeEvent::Chat(ChatEvent::SyncRequired)) => {
            reconcile(s, ch, Some(sub), out, "resync").await
        }
        SubscriptionUpdate::Event(
            RealtimeEvent::MessagesChanged
            | RealtimeEvent::NotificationsChanged
            | RealtimeEvent::BreezemoonsChanged,
        ) => reconcile(s, ch, Some(sub), out, "changed").await,
        SubscriptionUpdate::Event(RealtimeEvent::ArticleChanged { article_id }) if matches!(ch, Channel::Article(id) if id == &article_id) => {
            reconcile(s, ch, Some(sub), out, "changed").await
        }
        SubscriptionUpdate::Event(RealtimeEvent::Chat(e)) => {
            let presence = matches!(&e, ChatEvent::Presence(_));
            match chat::event(s, e).await {
                Ok(frame) => send(out, frame).await?,
                Err(e) => {
                    send(out, json!({"type":"syncError","error":e.json()})).await?;
                    return reconcile(s, ch, Some(sub), out, "resync").await;
                }
            }
            if presence {
                let frame = roster(s)
                    .await
                    .unwrap_or_else(|e| json!({"type":"syncError","error":e.json()}));
                send(out, frame).await?;
            }
            Ok(())
        }
        _ => Err(NativeError::protocol("收到其他频道事件")),
    }
}

pub(super) async fn serve(
    s: Session,
    ch: Channel,
    out: &Output,
    mut requests: mpsc::Receiver<()>,
    mut desired: watch::Receiver<Option<bool>>,
) -> NativeResult<()> {
    loop {
        send(out, json!({"type":"connecting"})).await?;
        let connection = match s.subscribe(ch.clone()).await {
            Ok(mut sub) => 'connected: {
                let initial = *desired.borrow_and_update();
                if let Some(active) = initial
                    && let Err(e) = sub.set_presence(active)
                {
                    break 'connected e.into();
                }
                loop {
                    tokio::select! {
                        r = requests.recv() => {
                            if r.is_none() { return Ok(()) }
                            reconcile(&s, &ch, Some(&sub), out, "manual").await?;
                        }
                        changed = desired.changed(), if ch == Channel::Chat => {
                            if changed.is_err() { return Ok(()) }
                            let active = *desired.borrow_and_update();
                            if let Some(active) = active && let Err(e) = sub.set_presence(active) { break 'connected e.into(); }
                        }
                        update = sub.recv() => match update {
                            Ok(Some(update)) => consume(&s, &ch, &sub, out, update).await?,
                            Ok(None) => break 'connected NativeError::invalid("实时连接已关闭"),
                            Err(e) => break 'connected e.into(),
                        }
                    }
                }
            }
            Err(e) => e.into(),
        };
        send(out, json!({"type":"failed","error":connection.json()})).await?;
        reconcile(&s, &ch, None, out, "offline").await?;
        if requests.recv().await.is_none() {
            return Ok(());
        }
    }
}
