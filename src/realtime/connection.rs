mod mailbox;
mod wire;

use super::{Channel, RealtimeEvent, parse_event};
use crate::{Error, Session};
use mailbox::Mailbox;
use std::{sync::Arc, time::Duration};
use tokio::{
    sync::watch,
    task::JoinHandle,
    time::{Instant, MissedTickBehavior, interval_at, sleep, sleep_until, timeout_at},
};
use wire::{Connected, authenticate, frame, send};

pub enum SubscriptionUpdate {
    Ready {
        expires_at: u64,
        node_name: Option<String>,
    },
    Reconnecting,
    Reconcile,
    Event(RealtimeEvent),
}

pub struct Subscription {
    session: Session,
    channel: Channel,
    updates: Arc<Mailbox>,
    end: watch::Receiver<bool>,
    presence: watch::Sender<Option<bool>>,
    worker: Option<JoinHandle<Result<(), Error>>>,
    finished: Option<Result<(), Error>>,
}

impl Subscription {
    pub(super) fn session(&self) -> &Session {
        &self.session
    }

    pub fn channel(&self) -> &Channel {
        &self.channel
    }

    pub fn set_presence(&self, active: bool) -> Result<(), Error> {
        if self.channel != Channel::Chat {
            return Err(Error::InvalidInput("presence is only available for chat"));
        }
        if *self.end.borrow() || self.worker.as_ref().is_none_or(JoinHandle::is_finished) {
            return Err(Error::Realtime("subscription is closed"));
        }
        self.presence
            .send(Some(active))
            .map_err(|_| Error::Realtime("subscription is closed"))
    }

    pub fn cancel(&mut self) {
        self.finished = None;
        if let Some(worker) = self.worker.take() {
            worker.abort();
        }
    }

    pub async fn recv(&mut self) -> Result<Option<SubscriptionUpdate>, Error> {
        loop {
            if self.worker.is_none() && self.finished.is_none() {
                return Ok(None);
            }
            if *self.end.borrow() {
                self.cancel();
                return Err(Error::SessionExpired);
            }
            if let Some(update) = self.updates.pop() {
                return Ok(Some(update));
            }
            if let Some(result) = self.finished.take() {
                return result.map(|()| None);
            }
            if let Some(worker) = &mut self.worker {
                tokio::select! {
                    biased;
                    _ = ended(&mut self.end) => {
                        self.cancel();
                        return Err(Error::SessionExpired);
                    }
                    update = self.updates.next() => return Ok(Some(update)),
                    result = worker => {
                        self.worker.take();
                        self.finished = Some(result.unwrap_or(Err(Error::Realtime("subscription worker stopped"))));
                    }
                }
            }
        }
    }
}

impl Drop for Subscription {
    fn drop(&mut self) {
        self.cancel()
    }
}

impl Session {
    pub async fn subscribe(&self, channel: Channel) -> Result<Subscription, Error> {
        let mut end = self.watch_end();
        let mut failures = 0u32;
        let mut refreshed = false;
        let connected = loop {
            let attempt = tokio::select! {
                biased;
                _ = ended(&mut end) => return Err(Error::SessionExpired),
                result = open(self, &channel) => result,
            };
            let error = match attempt {
                Ok(connected) => break connected,
                Err(error) => error,
            };
            let unauthorized = matches!(&error, Error::Api { status: 401, .. });
            if unauthorized && refreshed {
                return Err(error);
            }
            let mut wait = match wait_before_retry(&error) {
                Some(wait) => wait,
                None => return Err(error),
            };
            if unauthorized {
                refreshed = true;
                wait = Duration::ZERO;
            }
            failures = failures.saturating_add(1);
            if failures >= 7 || wait > Duration::from_secs(60) {
                return Err(error);
            }
            let backoff = Duration::from_secs((1u64 << (failures - 1)).min(30));
            if !unauthorized {
                wait = wait.max(backoff);
            }
            tokio::select! {
                biased;
                _ = ended(&mut end) => return Err(Error::SessionExpired),
                _ = sleep(wait) => (),
            }
        };
        let updates = Arc::new(Mailbox::default());
        updates.push(SubscriptionUpdate::Ready {
            expires_at: connected.expires_at,
            node_name: connected.node_name.clone(),
        });
        let (presence, desired) = watch::channel(None);
        let session = self.clone();
        let target = channel.clone();
        let queue = updates.clone();
        let mut stop = end.clone();
        let worker = tokio::spawn(async move {
            tokio::select! {
                biased;
                _ = ended(&mut stop) => Err(Error::SessionExpired),
                result = run(session, target, connected, desired, queue) => result,
            }
        });
        Ok(Subscription {
            session: self.clone(),
            channel,
            updates,
            end,
            presence,
            worker: Some(worker),
            finished: None,
        })
    }
}

async fn ended(signal: &mut watch::Receiver<bool>) {
    let _ = signal.wait_for(|ended| *ended).await;
}

fn wait_before_retry(error: &Error) -> Option<Duration> {
    match error {
        Error::Api { status: 401, .. } => Some(Duration::ZERO),
        Error::Api {
            status: 408 | 429 | 500..=599,
            retry_after,
            ..
        } => Some(retry_after.unwrap_or_default()),
        Error::Realtime(_) | Error::Transport(_) => Some(Duration::ZERO),
        _ => None,
    }
}

async fn open(session: &Session, channel: &Channel) -> Result<Connected, Error> {
    let ticket = session.issue_ticket(channel).await.map_err(|e| match e {
        Error::Api {
            status,
            retry_after,
            ..
        } => Error::Api {
            status,
            retry_after,
            code: None,
            message: "realtime ticket request rejected".to_owned(),
        },
        Error::Transport(_) => Error::Realtime("realtime ticket request failed"),
        e => e,
    })?;
    authenticate(channel, ticket).await
}

async fn run(
    session: Session,
    channel: Channel,
    mut connected: Connected,
    mut desired: watch::Receiver<Option<bool>>,
    updates: Arc<Mailbox>,
) -> Result<(), Error> {
    let mut failures = 0;
    loop {
        let started = Instant::now();
        let deadline = connected.deadline;
        let result = timeout_at(
            deadline,
            listen(&channel, &mut connected.socket, &mut desired, &updates),
        )
        .await;
        drop(connected);
        match result {
            Err(_) => failures = 0,
            Ok(Err(Error::Realtime(_))) if started.elapsed() >= Duration::from_secs(60) => {
                failures = 0
            }
            Ok(Err(Error::Realtime(_))) => (),
            Ok(other) => return other,
        }
        updates.push(SubscriptionUpdate::Reconnecting);
        let mut floor = Duration::ZERO;
        let mut refreshed = false;
        connected = loop {
            if failures >= 7 {
                return Err(Error::Realtime("reconnection limit reached"));
            }
            let delay = Duration::from_secs((1u64 << failures).min(30)).max(floor);
            sleep(delay).await;
            failures += 1;
            match open(&session, &channel).await {
                Ok(connection) => break connection,
                Err(error) => {
                    let unauthorized = matches!(&error, Error::Api { status: 401, .. });
                    if unauthorized && refreshed {
                        return Err(error);
                    }
                    if unauthorized {
                        refreshed = true;
                    }
                    let retry_after = match &error {
                        Error::Api {
                            status: 401 | 408 | 429 | 500..=599,
                            retry_after,
                            ..
                        } => *retry_after,
                        Error::Realtime(_) => None,
                        _ => return Err(error),
                    };
                    floor = retry_after.unwrap_or_default();
                    if failures >= 7 || floor > Duration::from_secs(60) {
                        return Err(error);
                    }
                }
            }
        };
        updates.push(SubscriptionUpdate::Ready {
            expires_at: connected.expires_at,
            node_name: connected.node_name.clone(),
        });
    }
}

async fn listen(
    channel: &Channel,
    socket: &mut wire::Socket,
    desired: &mut watch::Receiver<Option<bool>>,
    updates: &Mailbox,
) -> Result<(), Error> {
    let period = Duration::from_secs(25);
    let mut heartbeat = interval_at(Instant::now() + period, period);
    heartbeat.set_missed_tick_behavior(MissedTickBehavior::Delay);
    let mut pong_by = Instant::now() + Duration::from_secs(60);
    let initial = *desired.borrow_and_update();
    if let Some(active) = initial {
        send_presence(socket, active).await?;
    }
    loop {
        tokio::select! {
            _ = sleep_until(pong_by) => return Err(Error::Realtime("realtime pong timed out")),
            _ = heartbeat.tick() => send(socket, r#"{"type":"ping"}"#.to_owned()).await?,
            input = frame(socket) => {
                let input = input?;
                match input.kind.as_str() {
                    "pong" if input.empty() => pong_by = Instant::now() + Duration::from_secs(60),
                    "authentication.required" | "ready" | "pong" => return Err(Error::Protocol("unexpected realtime control frame")),
                    kind => if let Some(event) = parse_event(channel, kind, input.data)? {
                        updates.push(SubscriptionUpdate::Event(event));
                    },
                }
            }
            changed = desired.changed(), if matches!(channel, Channel::Chat) => {
                changed.map_err(|_| Error::Realtime("subscription is closed"))?;
                let active = *desired.borrow_and_update();
                if let Some(active) = active { send_presence(socket, active).await?; }
            }
        }
    }
}

async fn send_presence(socket: &mut wire::Socket, active: bool) -> Result<(), Error> {
    send(
        socket,
        format!(r#"{{"type":"chat.presence","active":{active}}}"#),
    )
    .await
}
