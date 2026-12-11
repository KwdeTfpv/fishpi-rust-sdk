use std::time::Duration;

#[derive(Debug, thiserror::Error)]
pub enum Error {
    #[error("session expired")]
    SessionExpired,
    #[error("protected credential store: {0}")]
    CredentialStore(&'static str),
    #[error("invalid server response: {0}")]
    Protocol(&'static str),
    #[error("real-time connection: {0}")]
    Realtime(&'static str),
    #[error("session lacks required scope: {0}")]
    MissingScope(&'static str),
    #[error("invalid input: {0}")]
    InvalidInput(&'static str),
    #[error("failed to write export staging data")]
    ExportSink(#[source] std::io::Error),
    #[error("network request failed")]
    Transport(#[source] reqwest::Error),
    #[error("API request failed (HTTP {status}): {message}")]
    Api {
        status: u16,
        code: Option<String>,
        message: String,
        retry_after: Option<Duration>,
    },
}

impl Error {
    pub fn status(&self) -> Option<u16> {
        match self {
            Self::Api { status, .. } => Some(*status),
            Self::SessionExpired => Some(401),
            Self::Transport(error) => error.status().map(|status| status.as_u16()),
            _ => None,
        }
    }

    pub fn code(&self) -> Option<&str> {
        match self {
            Self::Api { code, .. } => code.as_deref(),
            _ => None,
        }
    }
}
