use super::EmojiLibrary;
use crate::{Error, IdempotencyKey};
use reqwest::Method;
use serde::{Deserialize, Serialize};
use std::collections::HashSet;

#[derive(Clone, Debug, Deserialize)]
pub struct FrequentEmotions {
    pub emotions: Vec<String>,
}

#[derive(Clone, Debug, Deserialize)]
pub struct EmotionOptions {
    pub groups: Vec<Vec<String>>,
    pub defaults: Vec<String>,
}

impl EmojiLibrary<'_> {
    pub async fn frequent_emotions(&self) -> Result<FrequentEmotions, Error> {
        self.read(&["me", "settings", "emotions"], &[]).await
    }
    pub async fn emotion_options(&self) -> Result<EmotionOptions, Error> {
        self.read(&["me", "settings", "emotion-options"], &[]).await
    }
    pub async fn replace_frequent_emotions(
        &self,
        ordered_aliases: &[String],
        key: &IdempotencyKey,
    ) -> Result<FrequentEmotions, Error> {
        #[derive(Serialize)]
        struct Selection<'a> {
            emotions: &'a [String],
        }
        let mut seen = HashSet::new();
        if ordered_aliases
            .iter()
            .any(|alias| alias.trim().is_empty() || !seen.insert(alias.as_str()))
        {
            return Err(Error::InvalidInput(
                "expected distinct nonblank emotion aliases",
            ));
        }
        self.change(
            Method::PUT,
            &["me", "settings", "emotions"],
            key,
            Some(&Selection {
                emotions: ordered_aliases,
            }),
        )
        .await
    }
}
