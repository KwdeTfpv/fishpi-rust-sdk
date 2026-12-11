use super::super::{Channel, Ticket};
use crate::Error;
use futures_util::{SinkExt, StreamExt};
use serde::Deserialize;
use serde_json::{Value, json};
use std::time::{Duration, SystemTime, UNIX_EPOCH};
use tokio::{
    net::TcpStream,
    time::{Instant, timeout, timeout_at},
};
use tokio_tungstenite::{
    MaybeTlsStream, WebSocketStream, connect_async_with_config,
    tungstenite::{Message, protocol::WebSocketConfig},
};

pub(super) type Socket = WebSocketStream<MaybeTlsStream<TcpStream>>;

#[derive(Deserialize)]
pub(super) struct Frame {
    #[serde(rename = "type")]
    pub kind: String,
    pub data: Value,
}

impl Frame {
    pub fn empty(&self) -> bool {
        self.data
            .as_object()
            .is_some_and(|object| object.is_empty())
    }
}

pub(super) struct Connected {
    pub socket: Socket,
    pub expires_at: u64,
    pub node_name: Option<String>,
    pub deadline: Instant,
}

pub(super) async fn send(socket: &mut Socket, text: String) -> Result<(), Error> {
    timeout(Duration::from_secs(5), socket.send(Message::text(text)))
        .await
        .map_err(|_| Error::Realtime("socket write timed out"))?
        .map_err(|_| Error::Realtime("socket write failed"))
}

pub(super) async fn frame(socket: &mut Socket) -> Result<Frame, Error> {
    loop {
        match socket.next().await {
            Some(Ok(Message::Text(text))) => {
                let frame: Frame = serde_json::from_str(text.as_str())
                    .map_err(|_| Error::Protocol("invalid realtime frame"))?;
                if !frame.data.is_object() || frame.kind.is_empty() {
                    return Err(Error::Protocol("invalid realtime envelope"));
                }
                return Ok(frame);
            }
            Some(Ok(Message::Ping(_))) => {
                timeout(Duration::from_secs(5), socket.flush())
                    .await
                    .map_err(|_| Error::Realtime("socket write timed out"))?
                    .map_err(|_| Error::Realtime("socket write failed"))?;
            }
            Some(Ok(Message::Pong(_))) => (),
            Some(Ok(Message::Close(_))) | Some(Err(_)) | None => {
                return Err(Error::Realtime("connection lost"));
            }
            _ => return Err(Error::Protocol("expected realtime text frame")),
        }
    }
}

pub(super) async fn authenticate(channel: &Channel, ticket: Ticket) -> Result<Connected, Error> {
    let url = &ticket.url;
    if !matches!(url.scheme(), "wss" | "ws")
        || url.host().is_none()
        || !url.username().is_empty()
        || url.password().is_some()
        || url.query().is_some()
        || url.fragment().is_some()
    {
        return Err(Error::Protocol("invalid realtime socket URL"));
    }
    if ticket.deadline <= Instant::now() {
        return Err(Error::Realtime("ticket expired"));
    }
    if ticket.secret.is_empty() {
        return Err(Error::Protocol("empty realtime ticket"));
    }
    let handshake_deadline = ticket
        .deadline
        .min(Instant::now() + Duration::from_secs(30));
    timeout_at(handshake_deadline, async {
        let limit = Some(1024 * 1024);
        let config = WebSocketConfig::default()
            .max_frame_size(limit)
            .max_message_size(limit);
        let (mut socket, _) = connect_async_with_config(url.as_str(), Some(config), true)
            .await
            .map_err(|_| Error::Realtime("socket handshake failed"))?;
        let challenge = frame(&mut socket).await?;
        if challenge.kind != "authentication.required" || !challenge.empty() {
            return Err(Error::Protocol("expected authentication challenge"));
        }
        send(
            &mut socket,
            json!({"type":"authenticate","ticket":ticket.secret}).to_string(),
        )
        .await?;
        let ready = frame(&mut socket).await?;
        if ready.kind != "ready" || ready.data["channel"].as_str() != Some(channel.name()) {
            return Err(Error::Protocol("ready channel mismatch"));
        }
        match channel {
            Channel::Article(id) if ready.data["articleId"].as_str() == Some(id.as_str()) => (),
            Channel::Article(_) => return Err(Error::Protocol("ready article mismatch")),
            _ if ready.data.get("articleId").is_some() => {
                return Err(Error::Protocol("unexpected ready article"));
            }
            _ => (),
        }
        match channel {
            Channel::Chat if ready.data["presenceControl"].as_bool() == Some(true) => (),
            Channel::Chat => return Err(Error::Protocol("missing chat presence control")),
            _ if ready
                .data
                .get("presenceControl")
                .is_some_and(|v| v.as_bool() != Some(false)) =>
            {
                return Err(Error::Protocol("unexpected ready presence control"));
            }
            _ => (),
        }
        let expires_at = ready.data["expiresAt"]
            .as_u64()
            .ok_or(Error::Protocol("invalid ready expiration"))?;
        let node_name = match channel {
            Channel::Chat => match ready.data.get("nodeName") {
                None | Some(Value::Null) => None,
                Some(Value::String(name)) => {
                    Some(name.trim().to_owned()).filter(|name| !name.is_empty())
                }
                Some(_) => return Err(Error::Protocol("invalid ready node name")),
            },
            _ if ready.data.get("nodeName").is_some() => {
                return Err(Error::Protocol("unexpected ready node name"));
            }
            _ => None,
        };
        let now = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .map_err(|_| Error::Realtime("invalid system clock"))?;
        let remaining = Duration::from_millis(expires_at)
            .checked_sub(now)
            .filter(|v| !v.is_zero())
            .ok_or(Error::Realtime("connection authorization expired"))?;
        let deadline = Instant::now()
            .checked_add(remaining)
            .ok_or(Error::Protocol("invalid ready expiration"))?;
        Ok(Connected {
            socket,
            expires_at,
            node_name,
            deadline,
        })
    })
    .await
    .map_err(|_| Error::Realtime("ticket expired during authentication"))?
}
