use super::Preferences;
use crate::{Error, IdempotencyKey};
use serde::{Deserialize, Serialize};

#[derive(Deserialize, Serialize)]
pub struct Personality {
    pub mbti: String,
}
#[derive(Deserialize)]
pub struct PersonalityOptions {
    pub types: Vec<String>,
    pub variants: Vec<String>,
}

impl Preferences<'_> {
    pub async fn personality(&self) -> Result<Personality, Error> {
        self.read("personality").await
    }
    pub async fn personality_options(&self) -> Result<PersonalityOptions, Error> {
        self.read("personality-options").await
    }
    pub async fn set_personality(
        &self,
        mbti: &str,
        key: &IdempotencyKey,
    ) -> Result<Personality, Error> {
        let mbti = mbti.trim().to_ascii_uppercase();
        let base = mbti
            .strip_suffix("-A")
            .or_else(|| mbti.strip_suffix("-T"))
            .unwrap_or(&mbti);
        if !mbti.is_empty()
            && !matches!(
                base.as_bytes(),
                [b'E' | b'I', b'S' | b'N', b'T' | b'F', b'J' | b'P']
            )
        {
            return Err(Error::InvalidInput(
                "expected an MBTI type with optional -A or -T",
            ));
        }
        self.save("personality", &Personality { mbti }, key).await
    }
}
