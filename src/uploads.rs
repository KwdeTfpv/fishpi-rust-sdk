use crate::{Error, Session, transport::Transport};
use reqwest::{
    Body, Method, Url,
    header::{AUTHORIZATION, HeaderValue},
    multipart::{Form, Part},
};
use serde::Deserialize;
use crate::validation::has_control;
use std::{
    collections::{BTreeMap, HashSet},
    time::{Duration, Instant},
};
use tokio::sync::watch;

pub struct UploadFile {
    name: String,
    part: Part,
}
impl UploadFile {
    pub fn bytes(name: &str, media_type: &str, content: Vec<u8>) -> Result<Self, Error> {
        Self::new(name, media_type, Part::bytes(content))
    }
    pub fn stream(
        name: &str,
        media_type: &str,
        content: Body,
        length: Option<u64>,
    ) -> Result<Self, Error> {
        let part = match length {
            Some(n) => Part::stream_with_length(content, n),
            None => Part::stream(content),
        };
        Self::new(name, media_type, part)
    }
    fn new(name: &str, media_type: &str, part: Part) -> Result<Self, Error> {
        if matches!(name, "" | "." | "..")
            || name.contains(['/', '\\'])
            || has_control(name)
        {
            return Err(Error::InvalidInput(
                "expected a file name without path components",
            ));
        }
        let part = part
            .mime_str(media_type)
            .map_err(|_| Error::InvalidInput("invalid file media type"))?
            .file_name(name.to_owned());
        Ok(Self {
            name: name.into(),
            part,
        })
    }
}

pub struct UploadTicket {
    http: Transport,
    endpoint: Url,
    authorization: HeaderValue,
    field: String,
    expires_at: Instant,
    end: watch::Receiver<bool>,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct Ticket {
    ticket: String,
    token_type: String,
    #[serde(rename = "uploadURL")]
    url: String,
    field_name: String,
    expires_in: u64,
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct UploadReceipt {
    #[serde(rename = "succMap")]
    pub uploaded: BTreeMap<String, String>,
    #[serde(rename = "errFiles")]
    pub failed: Vec<String>,
}

impl Session {
    pub async fn upload_ticket(&self) -> Result<UploadTicket, Error> {
        let start = Instant::now();
        let ticket: Ticket = self
            .api_command(
                Method::POST,
                &["uploads", "tickets"],
                &[],
                None,
                None::<&()>,
            )
            .await?;
        let endpoint =
            Url::parse(&ticket.url).map_err(|_| Error::Protocol("invalid upload URL"))?;
        if endpoint.scheme() != "https"
            || !endpoint.has_host()
            || !endpoint.username().is_empty()
            || endpoint.password().is_some()
            || endpoint.fragment().is_some()
        {
            return Err(Error::Protocol("expected an HTTPS upload destination"));
        }
        if !ticket.token_type.eq_ignore_ascii_case("Bearer")
            || ticket.ticket.is_empty()
            || !ticket.ticket.bytes().all(|b| b.is_ascii_graphic())
            || ticket.expires_in == 0
            || ticket.field_name.is_empty()
            || has_control(&ticket.field_name)
        {
            return Err(Error::Protocol("invalid upload ticket"));
        }
        let mut authorization = HeaderValue::from_str(&format!("Bearer {}", ticket.ticket))
            .map_err(|_| Error::Protocol("invalid upload ticket"))?;
        authorization.set_sensitive(true);
        Ok(UploadTicket {
            http: self.transport().clone(),
            endpoint,
            authorization,
            field: ticket.field_name,
            expires_at: start
                .checked_add(Duration::from_secs(ticket.expires_in))
                .ok_or(Error::Protocol("invalid upload ticket lifetime"))?,
            end: self.watch_end(),
        })
    }
}
impl UploadTicket {
    pub fn expires_at(&self) -> Instant {
        self.expires_at
    }
    pub fn destination(&self) -> &Url {
        &self.endpoint
    }
    pub async fn upload(mut self, files: Vec<UploadFile>) -> Result<UploadReceipt, Error> {
        if Instant::now() >= self.expires_at {
            return Err(Error::InvalidInput(
                "upload ticket expired; request a new one",
            ));
        }
        if files.is_empty() {
            return Err(Error::InvalidInput("expected at least one upload file"));
        }
        let mut form = Form::new();
        let mut names = HashSet::new();
        for file in files {
            if !names.insert(file.name) {
                return Err(Error::InvalidInput("duplicate upload file name"));
            }
            form = form.part(self.field.clone(), file.part);
        }
        let req = self
            .http
            .upload(self.endpoint)
            .header(AUTHORIZATION, self.authorization)
            .multipart(form);
        let (receipt, _) = tokio::select! {biased; _=self.end.wait_for(|ended|*ended)=>return Err(Error::SessionExpired),r=self.http.send::<UploadReceipt>(req)=>r?};
        for name in receipt.uploaded.keys().chain(receipt.failed.iter()) {
            if !names.remove(name) {
                return Err(Error::Protocol("unexpected file in upload result"));
            }
        }
        if !names.is_empty() {
            return Err(Error::Protocol("missing file in upload result"));
        }
        Ok(receipt)
    }
}
