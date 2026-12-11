use super::{Chatroom, SendOutcome, send::PreparedSend};
use crate::{Error, IdempotencyKey};
use reqwest::Url;
use serde::Serialize;
use crate::validation::{
    chars_within, has_control, has_control_or_whitespace, is_ascii_digits, utf16_within,
};

#[derive(Clone, Debug, Serialize)]
pub struct MusicDraft {
    pub title: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub from: Option<String>,
    pub source: String,
    #[serde(rename = "coverURL", skip_serializing_if = "Option::is_none")]
    pub cover_url: Option<String>,
}

#[derive(Clone, Copy, Debug, Serialize, PartialEq, Eq)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum WeatherCode {
    ClearDay,
    ClearNight,
    PartlyCloudyDay,
    PartlyCloudyNight,
    Cloudy,
    LightHaze,
    ModerateHaze,
    HeavyHaze,
    LightRain,
    ModerateRain,
    HeavyRain,
    StormRain,
    Fog,
    LightSnow,
    ModerateSnow,
    HeavySnow,
    StormSnow,
    Dust,
    Sand,
    Wind,
}

#[derive(Clone, Debug, Serialize)]
pub struct ForecastDay {
    pub date: String,
    pub code: WeatherCode,
    pub min: i8,
    pub max: i8,
}

#[derive(Clone, Debug, Serialize)]
pub struct WeatherDraft {
    pub city: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub description: Option<String>,
    pub days: [ForecastDay; 5],
}

fn normalize_text(value: &mut String, min: usize, max: usize) -> Result<(), Error> {
    let text = value.trim();
    let html = text.match_indices('<').any(|(i, _)| {
        let tail = &text[i + 1..];
        let name = tail.strip_prefix('/').unwrap_or(tail);
        (name.starts_with(|c: char| c.is_ascii_alphabetic())
            || tail.starts_with('!')
            || tail.starts_with('?'))
            && tail.contains('>')
    });
    if has_control(value)
        || html
        || !utf16_within(text, min..=max)
    {
        return Err(Error::InvalidInput(
            "invalid card plain text or UTF-16 length",
        ));
    }
    if text.len() != value.len() {
        *value = text.to_owned();
    }
    Ok(())
}

fn https_address(value: &str) -> bool {
    let Some((scheme, rest)) = value.split_once("://") else {
        return false;
    };
    let authority = rest.split(['/', '?', '#']).next().unwrap_or("");
    scheme.eq_ignore_ascii_case("https")
        && !authority.is_empty()
        && !authority.contains('@')
        && !authority.ends_with(':')
        && chars_within(value, 0..=2048)
        && !value.contains(['\\', '#'])
        && !has_control_or_whitespace(value)
        && Url::parse(value).is_ok_and(|u| u.host().is_some())
}

fn day_number(date: &str) -> Option<i32> {
    let bytes = date.as_bytes();
    if bytes.len() != 10
        || !bytes.iter().enumerate().all(|(i, b)| {
            if i == 4 || i == 7 {
                *b == b'-'
            } else {
                b.is_ascii_digit()
            }
        })
    {
        return None;
    }
    let year = date[..4].parse::<i32>().ok()?;
    let month = date[5..7].parse::<usize>().ok()?;
    let day = date[8..].parse::<i32>().ok()?;
    let leap = year % 4 == 0 && (year % 100 != 0 || year % 400 == 0);
    let lengths = [
        31,
        if leap { 29 } else { 28 },
        31,
        30,
        31,
        30,
        31,
        31,
        30,
        31,
        30,
        31,
    ];
    if year == 0 || !(1..=12).contains(&month) || !(1..=lengths[month - 1]).contains(&day) {
        return None;
    }
    let y = year - 1;
    Some(365 * y + y / 4 - y / 100 + y / 400 + lengths[..month - 1].iter().sum::<i32>() + day)
}

#[derive(Serialize)]
#[serde(untagged)]
enum CardDraft {
    Music(MusicDraft),
    Weather(WeatherDraft),
}

pub struct PreparedCard(PreparedSend<CardDraft>);

impl Chatroom<'_> {
    pub fn prepare_music(
        &self,
        key: IdempotencyKey,
        mut music: MusicDraft,
    ) -> Result<PreparedCard, Error> {
        music.validate()?;
        Ok(PreparedCard(PreparedSend::new(
            self.session.clone(),
            &["chat", "music"],
            key,
            CardDraft::Music(music),
        )))
    }

    pub fn prepare_weather(
        &self,
        key: IdempotencyKey,
        mut weather: WeatherDraft,
    ) -> Result<PreparedCard, Error> {
        weather.validate()?;
        Ok(PreparedCard(PreparedSend::new(
            self.session.clone(),
            &["chat", "weather"],
            key,
            CardDraft::Weather(weather),
        )))
    }
}

impl PreparedCard {
    pub async fn send(&mut self) -> Result<SendOutcome, Error> {
        self.0.send().await
    }
    pub async fn confirm(&mut self) -> Result<SendOutcome, Error> {
        self.0.confirm().await
    }
}

impl MusicDraft {
    fn validate(&mut self) -> Result<(), Error> {
        normalize_text(&mut self.title, 1, 128)?;
        if let Some(from) = &mut self.from {
            normalize_text(from, 0, 64)?;
        }
        if !((1..=32).contains(&self.source.len())
            && is_ascii_digits(&self.source))
            && !https_address(&self.source)
        {
            return Err(Error::InvalidInput(
                "music source must be a song ID or HTTPS address",
            ));
        }
        if self
            .cover_url
            .as_deref()
            .is_some_and(|url| !url.is_empty() && !https_address(url))
        {
            return Err(Error::InvalidInput("invalid music cover HTTPS address"));
        }
        Ok(())
    }
}

impl WeatherDraft {
    fn validate(&mut self) -> Result<(), Error> {
        normalize_text(&mut self.city, 1, 64)?;
        if let Some(description) = &mut self.description {
            normalize_text(description, 0, 128)?;
        }
        let mut previous = None;
        for day in &self.days {
            let ordinal = day_number(&day.date)
                .ok_or(Error::InvalidInput("invalid yyyy-MM-dd forecast date"))?;
            if previous.is_some_and(|n| ordinal != n + 1) {
                return Err(Error::InvalidInput("forecast dates must be consecutive"));
            }
            if day.min < -100 || day.max > 100 || day.min > day.max {
                return Err(Error::InvalidInput("invalid forecast temperature range"));
            }
            previous = Some(ordinal);
        }
        Ok(())
    }
}
