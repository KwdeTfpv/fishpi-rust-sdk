use super::chat;
use crate::{
    accounts::{NativeError, NativeResult},
    notice_center,
};
use fishpi_sdk::{
    Session,
    chatroom::{HistoryCursor, HistoryPage, OnlineUsers, Topic},
    community::PageRequest,
    notifications::NotificationQuery,
    realtime::{Channel, ChatWindow, ChatWindowState, CurrentView, Snapshot, Subscription},
};
use serde_json::{Value, json};

fn room(page: HistoryPage, topic: Topic, roster: OnlineUsers) -> Value {
    json!({"rows":page.list.iter().map(chat::message).collect::<Vec<_>>(),"topic":topic.text,
        "nextBefore":page.next_before,"hasMore":page.has_more,
        "onlineCount":roster.pagination.total,"onlineUsers":roster.list.into_iter().map(|u|json!({"name":u.user_name,"avatar":u.user_avatar_url,"id":u.id})).collect::<Vec<_>>(),
        "nodesComplete":roster.nodes_complete,"sampledAt":roster.nodes_sampled_at,"moreUsers":roster.has_more})
}

pub(super) async fn read(
    session: &Session,
    channel: &Channel,
    sub: Option<&Subscription>,
) -> NativeResult<Value> {
    let head = PageRequest::new(1, 50)?;
    let notices = NotificationQuery::default().with_page(1, 50)?;
    let view = match channel {
        Channel::Chat => CurrentView::Chat {
            window: ChatWindow::History {
                cursor: HistoryCursor::Latest,
                size: Some(50),
            },
            roster: Some(head),
        },
        Channel::Messages => CurrentView::Conversations {
            page: Some(1),
            size: Some(50),
        },
        Channel::Notifications => CurrentView::Notifications {
            page: Some(notices),
        },
        _ => return Err(NativeError::invalid("订阅频道不支持移动端首页")),
    };
    let data = if let Some(sub) = sub {
        sub.reconcile(&view).await?
    } else {
        match channel {
            Channel::Chat => {
                let chat = session.chatroom();
                let (history, topic, roster) = tokio::try_join!(
                    chat.history(&HistoryCursor::Latest, Some(50)),
                    chat.topic(),
                    chat.online_users(head)
                )?;
                Snapshot::Chat {
                    window: ChatWindowState::History(history),
                    topic,
                    roster: Some(roster),
                }
            }
            Channel::Messages => {
                let inbox = session.conversations();
                let (unread, page) =
                    tokio::try_join!(inbox.unread_count(), inbox.list(Some(1), Some(50)))?;
                Snapshot::Conversations { unread, page }
            }
            Channel::Notifications => {
                let inbox = session.notifications();
                let (unread, page) = tokio::try_join!(inbox.unread_count(), inbox.list(notices))?;
                Snapshot::Notifications {
                    unread,
                    page: Some(page),
                }
            }
            _ => return Err(NativeError::invalid("未知订阅频道")),
        }
    };
    Ok(match data {
        Snapshot::Chat {
            window: ChatWindowState::History(page),
            topic,
            roster: Some(roster),
        } => room(page, topic, roster),
        Snapshot::Conversations { unread, page } => {
            json!({"unread":unread,"total":page.pagination.total,"pageCount":page.pagination.page_count,
            "rows":page.list.into_iter().map(crate::direct_messages::conversation).collect::<Vec<_>>()})
        }
        Snapshot::Notifications {
            unread,
            page: Some(page),
        } => json!({"unread":unread.total,"categories":notice_center::counts(&unread.categories),
            "total":page.pagination.total,"pageCount":page.pagination.page_count,"rows":page.list.iter().map(notice_center::row).collect::<Vec<_>>()}),
        _ => return Err(NativeError::protocol("实时对账窗口不匹配")),
    })
}
