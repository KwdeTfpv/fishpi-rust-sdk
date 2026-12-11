use crate::{Error, IdempotencyKey, Session, security::CurrentProof};
use reqwest::Method;
use ring::digest::{Context, SHA256};
use serde::Deserialize;
use tokio::io::{AsyncWrite, AsyncWriteExt};

pub struct PostExports<'a>(&'a Session);
pub struct ExportOrder<'a> {
    session: &'a Session,
    key: IdempotencyKey,
}
pub struct ReadyExport<'a> {
    session: &'a Session,
    manifest: ExportManifest,
}
pub enum ExportOutcome<'a> {
    Ready(ReadyExport<'a>),
    Expired { job_id: String, paid_points: u32 },
}
#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ExportManifest {
    pub job_id: String,
    pub paid_points: u32,
    pub created_at: u64,
    pub captured_at: u64,
    pub expires_at: u64,
    pub article_count: u64,
    pub comment_count: u64,
    pub byte_length: u64,
    pub sha256: String,
}
#[derive(Deserialize)]
#[serde(tag = "status", rename_all = "lowercase")]
enum Job {
    Ready(ExportManifest),
    Expired {
        #[serde(rename = "jobId")]
        job_id: String,
        #[serde(rename = "paidPoints")]
        paid_points: u32,
    },
}
scoped!(Session, PostExports, post_exports, self);
fn require(session: &Session, write: bool) -> Result<(), Error> {
    let scopes = session.scopes();
    if !session.is_first_party()
        || !scopes.split_ascii_whitespace().any(|s| s == "profile.read")
        || write
            && !scopes
                .split_ascii_whitespace()
                .any(|s| s == "settings.write")
    {
        return Err(Error::InvalidInput(
            "first-party export authorization required",
        ));
    }
    Ok(())
}
impl<'a> PostExports<'a> {
    pub fn prepare_export(&self, key: IdempotencyKey) -> ExportOrder<'a> {
        ExportOrder {
            session: self.0,
            key,
        }
    }
    pub async fn status(&self, id: &str) -> Result<ReadyExport<'a>, Error> {
        require(self.0, false)?;
        let data: Job = self.0.api_get(&["me", "exports", "posts", id], &[]).await?;
        match data {
            Job::Ready(m) if m.job_id == id => ReadyExport::new(self.0, m),
            _ => Err(Error::Protocol("unexpected export status")),
        }
    }
}
impl<'a> ExportOrder<'a> {
    pub const COST_POINTS: u32 = 100;
    pub async fn confirm_paid_export(
        &self,
        current: &CurrentProof,
    ) -> Result<ExportOutcome<'a>, Error> {
        require(self.session, true)?;
        let data = self
            .session
            .api_write::<Job>(
                Method::POST,
                &["me", "exports", "posts"],
                &self.key,
                current,
            )
            .await?;
        match data {
            Job::Ready(m) => Ok(ExportOutcome::Ready(ReadyExport::new(self.session, m)?)),
            Job::Expired {
                job_id,
                paid_points,
            } if !job_id.is_empty() && paid_points == Self::COST_POINTS => {
                Ok(ExportOutcome::Expired {
                    job_id,
                    paid_points,
                })
            }
            _ => Err(Error::Protocol("invalid expired export receipt")),
        }
    }
}
impl<'a> ReadyExport<'a> {
    fn new(session: &'a Session, manifest: ExportManifest) -> Result<Self, Error> {
        if manifest.job_id.is_empty()
            || manifest.paid_points != ExportOrder::COST_POINTS
            || manifest.byte_length == 0
            || manifest.expires_at <= manifest.created_at
            || manifest.sha256.len() != 64
            || !manifest
                .sha256
                .bytes()
                .all(|b| b.is_ascii_digit() || (b'a'..=b'f').contains(&b))
        {
            return Err(Error::Protocol("invalid export manifest"));
        }
        Ok(Self { session, manifest })
    }
    pub fn manifest(&self) -> &ExportManifest {
        &self.manifest
    }
    pub async fn download_into_staging<W: AsyncWrite + Unpin>(
        &self,
        staging: &mut W,
    ) -> Result<VerifiedExport, Error> {
        require(self.session, false)?;
        let m = &self.manifest;
        let mut end = self.session.watch_end();
        let path = ["me", "exports", "posts", m.job_id.as_str(), "download"];
        let mut response = tokio::select! {
            biased;
            _ = end.wait_for(|b| *b) => return Err(Error::SessionExpired),
            r = self.session.binary_read(&path, &[], "application/zip") => r?,
        };
        if response
            .content_length()
            .is_some_and(|len| len != m.byte_length)
        {
            return Err(Error::Protocol("export length mismatch"));
        }
        let mut hash = Context::new(&SHA256);
        let mut remaining = m.byte_length;
        loop {
            let chunk = tokio::select! {biased;_=end.wait_for(|b|*b)=>return Err(Error::SessionExpired),r=response.chunk()=>r.map_err(|e|Error::Transport(e.without_url()))?};
            let Some(chunk) = chunk else { break };
            remaining = remaining
                .checked_sub(chunk.len() as u64)
                .ok_or(Error::Protocol("export exceeds advertised length"))?;
            hash.update(&chunk);
            tokio::select! {biased;_=end.wait_for(|b|*b)=>return Err(Error::SessionExpired),r=staging.write_all(&chunk)=>r.map_err(Error::ExportSink)?};
        }
        if remaining != 0
            || !hash.finish().as_ref().iter().enumerate().all(|(i, b)| {
                let hex = b"0123456789abcdef";
                let want = m.sha256.as_bytes();
                hex[(b >> 4) as usize] == want[2 * i] && hex[(b & 15) as usize] == want[2 * i + 1]
            })
        {
            return Err(Error::Protocol(
                "export failed SHA-256 or length verification",
            ));
        }
        staging.flush().await.map_err(Error::ExportSink)?;
        Ok(VerifiedExport {
            byte_length: m.byte_length,
            sha256: m.sha256.clone(),
        })
    }
}
pub struct VerifiedExport {
    pub byte_length: u64,
    pub sha256: String,
}
