use super::MyAppearance;
use crate::{
    Error, IdempotencyKey,
    chatroom::{CurrentPetStatus, GameDisplay},
};
use reqwest::Method;
use serde::{Deserialize, Serialize};
use unicode_segmentation::UnicodeSegmentation;
use crate::validation::utf16_within;

#[derive(Clone, Debug, Serialize, Deserialize)]
pub struct ChatTail {
    pub enabled: bool,
    pub text: String,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(transparent)]
pub struct ChatTailReceipt(pub ChatTail);

impl ChatTail {
    fn validate(&self) -> Result<(), Error> {
        let text = &self.text;
        let forbidden = |c: char| {
            c.is_control()
                || matches!(c, '\u{061c}' | '\u{200e}' | '\u{200f}' | '\u{2028}'..='\u{202e}' | '\u{2066}'..='\u{2069}')
        };
        if !utf16_within(text, 0..=512)
            || text.chars().any(forbidden)
            || text.trim().graphemes(true).count() > 24
            || (self.enabled && text.trim().is_empty())
        {
            return Err(Error::InvalidInput("invalid chat tail text"));
        }
        Ok(())
    }
}
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ChatGamePreference {
    pub game_display: Option<GameDisplay>,
    pub pet_status: Option<CurrentPetStatus>,
}
#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct GameDisplayReceipt {
    pub game_display: GameDisplay,
}

impl MyAppearance<'_> {
    pub async fn chat_tail(&self) -> Result<ChatTail, Error> {
        self.website()?;
        self.0.api_get(&["me", "settings", "chat-tail"], &[]).await
    }
    pub async fn set_chat_tail(
        &self,
        key: &IdempotencyKey,
        tail: &ChatTail,
    ) -> Result<ChatTailReceipt, Error> {
        self.website()?;
        tail.validate()?;
        self.0
            .api_write(Method::PUT, &["me", "settings", "chat-tail"], key, tail)
            .await
    }
    pub async fn game_preference(&self) -> Result<ChatGamePreference, Error> {
        self.website()?;
        self.0
            .api_get(&["me", "settings", "chat-game-display"], &[])
            .await
    }
    pub async fn set_game_display(
        &self,
        key: &IdempotencyKey,
        choice: GameDisplay,
    ) -> Result<GameDisplayReceipt, Error> {
        self.website()?;
        let value = match choice {
            GameDisplay::Pet => "pet",
            GameDisplay::Cultivation => "cultivation",
            GameDisplay::Parking => "parking",
            GameDisplay::Partner => "partner",
        };
        self.0
            .api_write(
                Method::PUT,
                &["me", "settings", "chat-game-display"],
                key,
                &serde_json::json!({"gameDisplay":value}),
            )
            .await
    }
}
