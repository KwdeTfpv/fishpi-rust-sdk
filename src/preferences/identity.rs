use super::{Preferences, partial_settings, web_url};
use crate::{Error, IdempotencyKey};
use serde::{Deserialize, Serialize};
use crate::validation::{chars_within, is_ascii_digits, utf16_within};

partial_settings!(
    ProfileSettings,
    ProfileChanges {
        user_nickname: String,
        user_intro: String,
        #[serde(rename = "userURL")]
        user_url: String,
    }
);

#[derive(Deserialize, Serialize)]
pub struct PersonalTags {
    pub tags: String,
}

#[derive(Deserialize, Serialize)]
pub struct PrivateQq {
    pub qq: String,
}

impl Preferences<'_> {
    pub async fn profile(&self) -> Result<ProfileSettings, Error> {
        self.read("profile").await
    }
    pub async fn update_profile(
        &self,
        changes: &ProfileChanges,
        key: &IdempotencyKey,
    ) -> Result<ProfileSettings, Error> {
        changes.require_field()?;
        if changes
            .user_nickname
            .as_ref()
            .is_some_and(|s| !chars_within(s, 0..=20))
            || changes
                .user_intro
                .as_ref()
                .is_some_and(|s| !chars_within(s, 0..=255))
            || changes
                .user_url
                .as_ref()
                .is_some_and(|s| !chars_within(s, 0..=100))
        {
            return Err(Error::InvalidInput("profile field exceeds length limit"));
        }
        if let Some(url) = changes.user_url.as_deref().filter(|s| !s.is_empty()) {
            web_url(url)?;
        }
        self.save("profile", changes, key).await
    }
    pub async fn personal_tags(&self) -> Result<PersonalTags, Error> {
        self.read("tags").await
    }
    pub async fn replace_personal_tags(
        &self,
        tags: &PersonalTags,
        key: &IdempotencyKey,
    ) -> Result<PersonalTags, Error> {
        let mut any = false;
        if !utf16_within(&tags.tags, 0..=128) {
            return Err(Error::InvalidInput("tags exceed 128 UTF-16 units"));
        }
        for c in tags.tags.chars() {
            if c.is_whitespace() || matches!(c, ',' | '，' | '、' | ';' | '；') {
                continue;
            }
            if !(c.is_ascii_alphanumeric()
                || ('\u{4e00}'..='\u{9fa5}').contains(&c)
                || "_&#+-.".contains(c))
            {
                return Err(Error::InvalidInput("invalid personal tag character"));
            }
            any = true;
        }
        if !tags.tags.is_empty() && !any {
            return Err(Error::InvalidInput("expected a tag or an empty string"));
        }
        self.save("tags", tags, key).await
    }
    fn require_private_contact(&self) -> Result<(), Error> {
        if self.0.is_first_party() {
            Ok(())
        } else {
            Err(Error::InvalidInput("first-party access required for QQ"))
        }
    }
    pub async fn private_qq(&self) -> Result<PrivateQq, Error> {
        self.require_private_contact()?;
        self.read("qq").await
    }
    pub async fn replace_private_qq(
        &self,
        qq: &str,
        key: &IdempotencyKey,
    ) -> Result<PrivateQq, Error> {
        self.require_private_contact()?;
        let qq = qq.trim();
        if qq.len() > 12 || !is_ascii_digits(qq) {
            return Err(Error::InvalidInput(
                "expected empty QQ or at most 12 ASCII digits",
            ));
        }
        self.save("qq", &PrivateQq { qq: qq.into() }, key).await
    }
}
