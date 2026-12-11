use super::{Preferences, web_url};
use crate::{Error, IdempotencyKey};
use serde::{Deserialize, Serialize};
use crate::validation::utf16_within;

#[derive(Deserialize, Serialize)]
pub struct AvatarSetting {
    #[serde(rename = "avatarURL")]
    pub avatar_url: String,
}
#[derive(Deserialize, Serialize)]
pub struct CardBackground {
    #[serde(rename = "cardBg")]
    pub card_bg: String,
}

fn validate_image(url: &str, limit: usize) -> Result<(), Error> {
    let parsed = web_url(url)?;
    let authority = url
        .split_once("://")
        .and_then(|(_, rest)| rest.split(['/', '?', '#']).next());
    if parsed.scheme() != "https"
        || authority.is_some_and(|a| a.contains('@'))
        || !utf16_within(url, 0..=limit)
    {
        return Err(Error::InvalidInput(
            "invalid image URL length, scheme or credentials",
        ));
    }
    Ok(())
}
impl Preferences<'_> {
    pub async fn avatar(&self) -> Result<AvatarSetting, Error> {
        self.read("avatar").await
    }
    pub async fn set_avatar(
        &self,
        url: &str,
        key: &IdempotencyKey,
    ) -> Result<AvatarSetting, Error> {
        let url = url.trim();
        validate_image(url, 255)?;
        self.save(
            "avatar",
            &AvatarSetting {
                avatar_url: url.to_owned(),
            },
            key,
        )
        .await
    }
    pub async fn card_background(&self) -> Result<CardBackground, Error> {
        self.read("card-background").await
    }
    pub async fn set_card_background(
        &self,
        url: &str,
        key: &IdempotencyKey,
    ) -> Result<CardBackground, Error> {
        if !url.is_empty() {
            validate_image(url, 2048)?;
        }
        self.save(
            "card-background",
            &CardBackground {
                card_bg: url.into(),
            },
            key,
        )
        .await
    }
}
