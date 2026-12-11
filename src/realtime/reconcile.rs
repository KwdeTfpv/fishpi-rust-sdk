use super::{Channel, Subscription};
use crate::{
    Error, breezemoons::BreezemoonPage, chatroom, community::PageRequest, conversations,
    notifications, reading,
};

#[derive(Clone, Debug)]
pub enum ChatWindow {
    History {
        cursor: chatroom::HistoryCursor,
        size: Option<u8>,
    },
    Context {
        anchor: chatroom::MessageId,
        radius: Option<u8>,
    },
}

#[derive(Clone, Debug)]
pub enum CurrentView {
    Chat {
        window: ChatWindow,
        roster: Option<PageRequest>,
    },
    Notifications {
        page: Option<notifications::NotificationQuery>,
    },
    Conversations {
        page: Option<u64>,
        size: Option<u8>,
    },
    Conversation {
        peer_id: String,
        cursor: conversations::HistoryCursor,
        size: Option<u8>,
    },
    Article {
        include_heat: bool,
        include_interactions: bool,
        comments: Option<reading::CommentQuery>,
    },
    Breezemoons {
        page: PageRequest,
    },
}

#[derive(Clone, Debug)]
pub enum ChatWindowState {
    History(chatroom::HistoryPage),
    Context(chatroom::MessageContext),
}

#[derive(Clone, Debug)]
pub enum Snapshot {
    Chat {
        window: ChatWindowState,
        topic: chatroom::Topic,
        roster: Option<chatroom::OnlineUsers>,
    },
    Notifications {
        unread: notifications::UnreadCount,
        page: Option<notifications::NotificationPage>,
    },
    Conversations {
        unread: u64,
        page: conversations::ConversationPage,
    },
    Conversation {
        unread: u64,
        history: conversations::HistoryPage,
    },
    Article {
        detail: Box<reading::ArticleDetail>,
        heat: Option<reading::ArticleHeat>,
        comments: Option<reading::CommentPage>,
    },
    Breezemoons(BreezemoonPage),
}

impl Subscription {
    pub async fn reconcile(&self, view: &CurrentView) -> Result<Snapshot, Error> {
        let session = self.session();
        let mut ended = session.watch_end();
        tokio::select! {
            biased;
            _ = ended.wait_for(|v| *v) => Err(Error::SessionExpired),
            result = async {
                match (self.channel(), view) {
                    (Channel::Chat, CurrentView::Chat {window, roster}) => {
                        let chat = session.chatroom();
                        let (window, topic, roster) = tokio::try_join!(async { match window {
                            ChatWindow::History {cursor,size} => chat.history(cursor,*size).await.map(ChatWindowState::History),
                            ChatWindow::Context {anchor,radius} => chat.context(anchor,*radius).await.map(ChatWindowState::Context),
                        }}, chat.topic(), async {match roster {Some(page)=>chat.online_users(*page).await.map(Some), None=>Ok(None)}})?;
                        Ok(Snapshot::Chat {window, topic, roster})
                    },
                    (Channel::Notifications, CurrentView::Notifications {page}) => {
                        let inbox = session.notifications();
                        let (unread,page)=tokio::try_join!(inbox.unread_count(),async {match page {Some(p)=>inbox.list(*p).await.map(Some),None=>Ok(None)}})?;
                        Ok(Snapshot::Notifications{unread,page})
                    },
                    (Channel::Messages, CurrentView::Conversations{page,size}) => {
                        let inbox=session.conversations();
                        let (unread,page)=tokio::try_join!(inbox.unread_count(),inbox.list(*page,*size))?;
                        Ok(Snapshot::Conversations{unread,page})
                    },
                    (Channel::Messages, CurrentView::Conversation{peer_id,cursor,size}) => {
                        let inbox=session.conversations();
                        let (unread,history)=tokio::try_join!(inbox.unread_count(), inbox.history(peer_id,cursor,*size))?;
                        Ok(Snapshot::Conversation{unread,history})
                    },
                    (Channel::Article(id), CurrentView::Article{include_interactions,comments,include_heat}) => {
                        let reading=session.reading();
                        let (detail, comments, heat)=tokio::try_join!(reading.article(id,*include_interactions),async {match comments {Some(q)=>reading.comments(id,q.clone()).await.map(Some),None=>Ok(None)}},async {if *include_heat {reading.heat(id).await.map(Some)} else {Ok(None)}})?;
                        Ok(Snapshot::Article{detail:Box::new(detail),comments,heat})
                    },
                    (Channel::Breezemoons, CurrentView::Breezemoons{page}) => Ok(Snapshot::Breezemoons(session.breezemoons().list(*page).await?)),
                    _ => Err(Error::InvalidInput("view does not belong to subscription channel")),
                }
            } => result,
        }
    }
}
