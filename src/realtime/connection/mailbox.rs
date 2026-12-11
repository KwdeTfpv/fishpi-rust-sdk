use super::{RealtimeEvent, SubscriptionUpdate};
use std::{
    collections::VecDeque,
    sync::{Arc, Mutex, MutexGuard},
};
use tokio::sync::Notify;

#[derive(Default)]
pub(super) struct Mailbox {
    queue: Mutex<VecDeque<SubscriptionUpdate>>,
    wake: Notify,
}

impl Mailbox {
    fn queue(&self) -> MutexGuard<'_, VecDeque<SubscriptionUpdate>> {
        self.queue.lock().unwrap_or_else(|p| p.into_inner())
    }

    pub(super) fn push(&self, update: SubscriptionUpdate) {
        let mut queue = self.queue();
        use RealtimeEvent::{
            ArticleChanged, BreezemoonsChanged, MessagesChanged, NotificationsChanged,
        };
        use SubscriptionUpdate::Event;
        let redundant = match (queue.back(), &update) {
            (Some(Event(MessagesChanged)), Event(MessagesChanged))
            | (Some(Event(NotificationsChanged)), Event(NotificationsChanged))
            | (Some(Event(BreezemoonsChanged)), Event(BreezemoonsChanged)) => true,
            (
                Some(Event(ArticleChanged { article_id: old })),
                Event(ArticleChanged { article_id: new }),
            ) => old == new,
            _ => false,
        };
        if redundant {
            return;
        }
        if queue.len() >= 64 {
            let phase = queue.iter().rev().find_map(|u| match u {
                SubscriptionUpdate::Ready {
                    expires_at,
                    node_name,
                } => Some(SubscriptionUpdate::Ready {
                    expires_at: *expires_at,
                    node_name: node_name.clone(),
                }),
                SubscriptionUpdate::Reconnecting => Some(SubscriptionUpdate::Reconnecting),
                _ => None,
            });
            queue.clear();
            if let Some(phase) = phase {
                queue.push_back(phase);
            }
            queue.push_back(SubscriptionUpdate::Reconcile);
        }
        queue.push_back(update);
        drop(queue);
        self.wake.notify_one();
    }

    pub(super) fn pop(&self) -> Option<SubscriptionUpdate> {
        self.queue().pop_front()
    }

    pub(super) async fn next(self: &Arc<Self>) -> SubscriptionUpdate {
        loop {
            if let Some(next) = self.pop() {
                return next;
            }
            self.wake.notified().await;
        }
    }
}
