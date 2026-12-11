use super::{IdentityApplications, require_write};
use crate::{Error, IdempotencyKey, Session};
use serde::Deserialize;

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SubmissionReceipt {
    pub id: String,
    pub created_at: u64,
}

#[must_use]
pub struct EnterpriseApplication<'a> {
    session: &'a Session,
    key: &'a IdempotencyKey,
    image: &'a [u8],
    mime: &'static str,
}

impl<'s> IdentityApplications<'s> {
    pub fn prepare_enterprise<'a>(
        &self,
        key: &'a IdempotencyKey,
        image: &'a [u8],
    ) -> Result<EnterpriseApplication<'a>, Error>
    where
        's: 'a,
    {
        if image.len() > 5 * 1024 * 1024 {
            return Err(Error::InvalidInput("enterprise proof exceeds 5 MiB"));
        }
        let mime = if image.starts_with(b"\x89PNG\r\n\x1a\n") {
            "image/png"
        } else if image.starts_with(&[0xff, 0xd8, 0xff]) {
            "image/jpeg"
        } else {
            return Err(Error::InvalidInput("enterprise proof must be JPEG or PNG"));
        };
        Ok(EnterpriseApplication {
            session: self.0,
            key,
            image,
            mime,
        })
    }
}
impl EnterpriseApplication<'_> {
    pub async fn submit(&self) -> Result<SubmissionReceipt, Error> {
        require_write(self.session)?;
        self.session
            .api_binary_upload(
                &["me", "identity-applications", "enterprise"],
                self.key,
                self.mime,
                self.image.to_vec().into(),
            )
            .await
    }
}
