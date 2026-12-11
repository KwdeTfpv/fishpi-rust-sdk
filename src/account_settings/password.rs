use super::{AccountSettings, ReauthenticationRequired, change};
use crate::{Error, security::CurrentProof};
use serde::Serialize;
use crate::validation::{has_control, utf16_within};

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct PasswordChange<'a> {
    #[serde(flatten)]
    current: &'a CurrentProof,
    new_password: String,
}

impl AccountSettings<'_> {
    pub async fn change_password(
        &self,
        current: &CurrentProof,
        new_password: &str,
    ) -> Result<ReauthenticationRequired, Error> {
        if !utf16_within(new_password, 6..=128)
            || has_control(new_password)
        {
            return Err(Error::InvalidInput(
                "new password must have 6–128 UTF-16 code units and no control characters",
            ));
        }
        change(
            self.0,
            "password",
            &PasswordChange {
                current,
                new_password: format!("{:x}", md5::compute(new_password.as_bytes())),
            },
        )
        .await
    }
}
