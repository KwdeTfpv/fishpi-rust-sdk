mod registration;
mod reset;

use crate::{Error, FishPi, resource::Reader};
pub use registration::{
    AppRole, RegistrationForm, RegistrationMode, RegistrationOptions, RegistrationReceipt,
    RegistrationRequest, RoleOption, UsernameLimits,
};
use reqwest::{Method, header::CONTENT_TYPE};
pub use reset::ResetReceipt;
use serde::{Deserialize, Serialize, de::DeserializeOwned};
use crate::validation::is_ascii_digits;

pub struct Enrollment<'a>(&'a FishPi);
scoped!(FishPi, Enrollment, enrollment, self);

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CaptchaOptions {
    pub provider: String,
    pub captcha_id: String,
}

#[derive(Serialize)]
pub struct CaptchaProof<'a> {
    pub lot_number: &'a str,
    pub captcha_output: &'a str,
    pub pass_token: &'a str,
    pub gen_time: &'a str,
}
impl CaptchaProof<'_> {
    pub(crate) fn encode(&self) -> Result<String, Error> {
        if [
            self.lot_number,
            self.captcha_output,
            self.pass_token,
            self.gen_time,
        ]
        .iter()
        .any(|s| s.is_empty())
        {
            return Err(Error::InvalidInput("incomplete captcha proof"));
        }
        let proof = serde_json::to_string(self)
            .map_err(|_| Error::InvalidInput("invalid captcha proof"))?;
        if proof.len() > 4096 {
            return Err(Error::InvalidInput("captcha proof exceeds 4096 bytes"));
        }
        Ok(proof)
    }
}

#[derive(Debug, Clone, Copy, Deserialize)]
pub struct SmsAcceptance {
    pub accepted: bool,
}

fn digits(value: &str, n: usize) -> bool {
    value.len() == n && is_ascii_digits(value)
}
fn password_digest(code: &str, password: &str) -> Result<String, Error> {
    if !digits(code, 6) || password.is_empty() {
        return Err(Error::InvalidInput(
            "expected six SMS code digits and a nonempty password",
        ));
    }
    Ok(format!("{:x}", md5::compute(password.as_bytes())))
}

impl Enrollment<'_> {
    pub async fn captcha_options(&self) -> Result<CaptchaOptions, Error> {
        Reader::Guest(self.0)
            .get(&["auth", "captcha-options"], &[])
            .await
    }
    async fn submit<T: DeserializeOwned>(
        &self,
        path: &[&str],
        body: &impl Serialize,
        max_bytes: usize,
    ) -> Result<T, Error> {
        let bytes =
            serde_json::to_vec(body).map_err(|_| Error::InvalidInput("invalid account request"))?;
        if bytes.len() > max_bytes {
            return Err(Error::InvalidInput(
                "account request exceeds encoded size limit",
            ));
        }
        let request = self
            .0
            .http
            .resource(Method::POST, path, &[])?
            .header(CONTENT_TYPE, "application/json")
            .body(bytes);
        self.0.http.send(request).await.map(|(data, _)| data)
    }
}
