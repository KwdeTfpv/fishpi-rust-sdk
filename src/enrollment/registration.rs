use super::{CaptchaProof, Enrollment, SmsAcceptance, digits, password_digest};
use crate::{Error, resource::Reader};
use serde::{Deserialize, Serialize};
use crate::validation::chars_within;

#[derive(Clone, Copy, Debug, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum RegistrationMode {
    Open,
    Invitation,
    Closed,
}
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct UsernameLimits {
    pub min_length: usize,
    pub max_length: usize,
}
#[derive(Debug, Clone, Deserialize)]
pub struct RoleOption {
    pub value: u8,
    pub label: String,
}
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RegistrationOptions {
    pub mode: RegistrationMode,
    pub enabled: bool,
    pub invite_code_required: bool,
    pub referral_accepted: bool,
    pub username: UsernameLimits,
    pub app_roles: Vec<RoleOption>,
}
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RegistrationReceipt {
    pub user_id: String,
    pub registered: bool,
}

#[derive(Debug, Clone, Copy)]
pub enum AppRole {
    Programmer,
    Designer,
}
impl AppRole {
    fn wire(self) -> u8 {
        match self {
            Self::Programmer => 0,
            Self::Designer => 1,
        }
    }
}

pub struct RegistrationRequest<'a> {
    pub username: &'a str,
    pub phone: &'a str,
    pub invite_code: Option<&'a str>,
    pub referral: Option<&'a str>,
    pub captcha: CaptchaProof<'a>,
}
pub struct RegistrationForm<'a> {
    pub phone: &'a str,
    pub sms_code: &'a str,
    pub password: &'a str,
    pub role: Option<AppRole>,
    pub mbti: Option<&'a str>,
    pub referral: Option<&'a str>,
}

fn username(name: &str) -> bool {
    (1..=64).contains(&name.len()) && name.bytes().all(|b| b.is_ascii_alphanumeric() || b == b'-')
}
fn referral(name: Option<&str>) -> Result<Option<&str>, Error> {
    let value = name.map(str::trim).filter(|s| !s.is_empty());
    if value.is_some_and(|s| !username(s)) {
        return Err(Error::InvalidInput("invalid referral username"));
    }
    Ok(value)
}
impl Enrollment<'_> {
    pub async fn registration_options(
        &self,
        inviter: Option<&str>,
    ) -> Result<RegistrationOptions, Error> {
        let query: Vec<_> = referral(inviter)?
            .map(|s| ("referral", s.to_owned()))
            .into_iter()
            .collect();
        Reader::Guest(self.0)
            .get(&["auth", "registration-options"], &query)
            .await
    }
    pub async fn request_registration_sms(
        &self,
        request: RegistrationRequest<'_>,
    ) -> Result<SmsAcceptance, Error> {
        if !username(request.username)
            || !digits(request.phone, 11)
            || !request.phone.starts_with('1')
        {
            return Err(Error::InvalidInput("invalid registration name or phone"));
        }
        if request
            .invite_code
            .is_some_and(|s| s.len() != 16 || !s.bytes().all(|b| b.is_ascii_alphanumeric()))
        {
            return Err(Error::InvalidInput("invalid invitation code"));
        }
        #[derive(Serialize)]
        #[serde(rename_all = "camelCase")]
        struct Body<'a> {
            user_name: &'a str,
            user_phone: &'a str,
            captcha: String,
            #[serde(skip_serializing_if = "Option::is_none")]
            invitecode: Option<&'a str>,
            #[serde(skip_serializing_if = "Option::is_none")]
            referral: Option<&'a str>,
        }
        self.submit(
            &["auth", "registration", "request"],
            &Body {
                user_name: request.username,
                user_phone: request.phone,
                captcha: request.captcha.encode()?,
                invitecode: request.invite_code,
                referral: referral(request.referral)?,
            },
            8192,
        )
        .await
    }
    pub async fn complete_registration(
        &self,
        form: RegistrationForm<'_>,
    ) -> Result<RegistrationReceipt, Error> {
        if !digits(form.phone, 11) || form.mbti.is_some_and(|s| !chars_within(s, 0..=32)) {
            return Err(Error::InvalidInput(
                "invalid registration phone or MBTI length",
            ));
        }
        #[derive(Serialize)]
        #[serde(rename_all = "camelCase")]
        struct Body<'a> {
            user_phone: &'a str,
            code: &'a str,
            user_password: String,
            #[serde(skip_serializing_if = "Option::is_none")]
            user_app_role: Option<u8>,
            #[serde(skip_serializing_if = "Option::is_none")]
            mbti: Option<&'a str>,
            #[serde(skip_serializing_if = "Option::is_none")]
            referral: Option<&'a str>,
        }
        self.submit(
            &["auth", "registration", "complete"],
            &Body {
                user_phone: form.phone,
                code: form.sms_code,
                user_password: password_digest(form.sms_code, form.password)?,
                user_app_role: form.role.map(AppRole::wire),
                mbti: form.mbti,
                referral: referral(form.referral)?,
            },
            4096,
        )
        .await
    }
}
