mod connection;
mod events;
mod reconcile;

pub use connection::{Subscription, SubscriptionUpdate};
pub use events::*;
pub use reconcile::*;

use crate::{Error, Session};
use reqwest::{Method, Url};
use serde::Deserialize;
use tokio::time::{Duration, Instant};
use crate::validation::has_control;

#[derive(Clone, Debug, PartialEq, Eq)]
pub enum Channel {
    Notifications,
    Messages,
    Article(String),
    Breezemoons,
    Chat,
}

impl Channel {
    pub fn name(&self) -> &'static str {
        match self {
            Self::Notifications => "notifications",
            Self::Messages => "messages",
            Self::Article(_) => "article",
            Self::Breezemoons => "breezemoons",
            Self::Chat => "chat",
        }
    }
}

struct Ticket {
    url: Url,
    secret: String,
    deadline: Instant,
}

impl Session {
    async fn issue_ticket(&self, channel: &Channel) -> Result<Ticket, Error> {
        #[derive(Deserialize)]
        #[serde(rename_all = "camelCase")]
        struct Issued {
            ticket: String,
            expires_in: u64,
            path: String,
            channel: String,
            article_id: Option<String>,
        }
        let path: &[&str] = match channel {
            Channel::Notifications => &["realtime", "tickets"],
            Channel::Messages => &["me", "messages", "realtime-ticket"],
            Channel::Article(id) => &["articles", id, "realtime-ticket"],
            Channel::Breezemoons => &["breezemoons", "realtime-ticket"],
            Channel::Chat => &["chat", "realtime-ticket"],
        };
        let start = Instant::now();
        let grant: Issued = self
            .api_command(Method::POST, path, &[], None, None::<&()>)
            .await?;
        if grant.channel != channel.name()
            || grant.article_id.as_deref()
                != match channel {
                    Channel::Article(id) => Some(id.as_str()),
                    _ => None,
                }
        {
            return Err(Error::Protocol("ticket belongs to another channel"));
        }
        if !(1..=60).contains(&grant.expires_in)
            || grant.ticket.is_empty()
            || has_control(&grant.ticket)
        {
            return Err(Error::Protocol("invalid realtime grant"));
        }
        Ok(Ticket {
            url: self.socket_url(&grant.path)?,
            secret: grant.ticket,
            deadline: start + Duration::from_secs(grant.expires_in),
        })
    }
}
