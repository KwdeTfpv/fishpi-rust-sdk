use super::{CaptchaProof, Enrollment, SmsAcceptance, digits, password_digest};
use crate::Error;
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Copy, Deserialize)]
pub struct ResetReceipt {
    pub changed: bool,
}
impl Enrollment<'_> {
    pub async fn request_password_reset_sms(
        &self,
        phone: &str,
        proof: CaptchaProof<'_>,
    ) -> Result<SmsAcceptance, Error> {
        if !digits(phone, 11) {
            return Err(Error::InvalidInput("expected eleven phone digits"));
        }
        #[derive(Serialize)]
        #[serde(rename_all = "camelCase")]
        struct Body<'a> {
            user_phone: &'a str,
            captcha: String,
        }
        self.submit(
            &["auth", "password-reset", "request"],
            &Body {
                user_phone: phone,
                captcha: proof.encode()?,
            },
            8192,
        )
        .await
    }
    pub async fn reset_password(
        &self,
        phone: &str,
        sms_code: &str,
        new_password: &str,
    ) -> Result<ResetReceipt, Error> {
        if !digits(phone, 11) {
            return Err(Error::InvalidInput("expected eleven phone digits"));
        }
        #[derive(Serialize)]
        #[serde(rename_all = "camelCase")]
        struct Body<'a> {
            user_phone: &'a str,
            code: &'a str,
            user_password: String,
        }
        self.submit(
            &["auth", "password-reset", "complete"],
            &Body {
                user_phone: phone,
                code: sms_code,
                user_password: password_digest(sms_code, new_password)?,
            },
            4096,
        )
        .await
    }
}
