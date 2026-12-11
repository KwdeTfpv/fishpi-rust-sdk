use super::{IdentityReview, require_write};
use crate::{Error, Session};

pub struct PrivateImage {
    mime: &'static str,
    bytes: Vec<u8>,
}
impl PrivateImage {
    pub fn mime(&self) -> &'static str {
        self.mime
    }
    pub fn bytes(&self) -> &[u8] {
        &self.bytes
    }
}

#[must_use = "the server deletes this image before delivery; a lost response cannot be recovered"]
pub struct MaterialOpen<'a> {
    session: &'a Session,
    id: &'a str,
}
impl<'s> IdentityReview<'s> {
    pub fn prepare_material_open<'a>(&self, id: &'a str) -> MaterialOpen<'a>
    where
        's: 'a,
    {
        MaterialOpen {
            session: self.0,
            id,
        }
    }
}
impl MaterialOpen<'_> {
    pub async fn confirm_delete_before_delivery(self) -> Result<PrivateImage, Error> {
        require_write(self.session)?;
        let (mime, bytes) = self
            .session
            .open_private_image(&[
                "review",
                "identity-applications",
                self.id,
                "material",
                "open",
            ])
            .await?;
        Ok(PrivateImage { mime, bytes })
    }
}
