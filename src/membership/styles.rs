use super::{DisplayConfig, Membership, permit_cached_read};
use crate::{Error, Session};
use serde::{Deserialize, Deserializer};
use std::{
    collections::BTreeMap,
    time::{Duration, Instant},
};

#[derive(Debug, Eq, PartialEq)]
pub enum MemberStyle {
    Unknown,
    Known(DisplayConfig),
}

pub struct StyleSnapshot {
    version: String,
    validated_at: Instant,
    max_age: Duration,
    members: BTreeMap<String, MemberStyle>,
}
impl StyleSnapshot {
    pub fn version(&self) -> &str {
        &self.version
    }
    pub fn max_age(&self) -> Duration {
        self.max_age
    }
    pub fn is_fresh(&self) -> bool {
        self.validated_at.elapsed() < self.max_age
    }
    pub fn members(&self) -> &BTreeMap<String, MemberStyle> {
        &self.members
    }
}

pub struct StyleCache<'a> {
    session: &'a Session,
    snapshot: Option<StyleSnapshot>,
}
impl<'a> Membership<'a> {
    pub fn style_cache(&self) -> StyleCache<'a> {
        StyleCache {
            session: self.0,
            snapshot: None,
        }
    }
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct Reply {
    version: String,
    unchanged: bool,
    max_age_ms: u64,
    #[serde(default, deserialize_with = "present_list")]
    list: Option<Vec<Row>>,
}
fn present_list<'de, D: Deserializer<'de>>(d: D) -> Result<Option<Vec<Row>>, D::Error> {
    Vec::deserialize(d).map(Some)
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct Row {
    user_id: String,
    #[serde(deserialize_with = "nullable_config")]
    config_json: Option<String>,
}
fn nullable_config<'de, D: Deserializer<'de>>(d: D) -> Result<Option<String>, D::Error> {
    Option::<String>::deserialize(d)
}

impl StyleCache<'_> {
    pub fn cached(&self) -> Result<Option<&StyleSnapshot>, Error> {
        permit_cached_read(self.session, "profile.read")?;
        Ok(self.snapshot.as_ref())
    }
    pub async fn get(&mut self) -> Result<&StyleSnapshot, Error> {
        if !self.cached()?.is_some_and(StyleSnapshot::is_fresh) {
            return self.refresh().await;
        }
        self.snapshot
            .as_ref()
            .ok_or(Error::Protocol("missing membership snapshot"))
    }
    pub async fn refresh(&mut self) -> Result<&StyleSnapshot, Error> {
        let query: Vec<_> = self
            .cached()?
            .into_iter()
            .map(|s| ("version", s.version.clone()))
            .collect();
        let validated_at = Instant::now();
        let response: Reply = self
            .session
            .api_get(&["membership", "styles"], &query)
            .await?;
        permit_cached_read(self.session, "profile.read")?;
        if response.version.len() != 64
            || !response
                .version
                .bytes()
                .all(|b| b.is_ascii_digit() || (b'a'..=b'f').contains(&b))
            || response.max_age_ms > 30_000
        {
            return Err(Error::Protocol("invalid membership snapshot metadata"));
        }
        let max_age = Duration::from_millis(response.max_age_ms);
        if response.unchanged {
            let snapshot = self
                .snapshot
                .as_mut()
                .filter(|s| s.version == response.version && response.list.is_none())
                .ok_or(Error::Protocol("unexpected unchanged membership snapshot"))?;
            snapshot.validated_at = validated_at;
            snapshot.max_age = max_age;
        } else {
            if self
                .snapshot
                .as_ref()
                .is_some_and(|s| s.version == response.version)
            {
                return Err(Error::Protocol(
                    "changed membership snapshot repeated its version",
                ));
            }
            let list = response
                .list
                .ok_or(Error::Protocol("missing full membership snapshot"))?;
            let mut members = BTreeMap::new();
            for Row {
                user_id,
                config_json,
            } in list
            {
                if user_id.is_empty()
                    || members
                        .last_key_value()
                        .is_some_and(|(last, _)| last >= &user_id)
                {
                    return Err(Error::Protocol(
                        "unordered or duplicate membership snapshot IDs",
                    ));
                }
                let style = match config_json {
                    None => MemberStyle::Unknown,
                    Some(json) => {
                        if !json.trim_start().starts_with('{') {
                            return Err(Error::Protocol("invalid member display object"));
                        }
                        let config = serde_json::from_str(&json)
                            .map_err(|_| Error::Protocol("invalid member display object"))?;
                        MemberStyle::Known(config)
                    }
                };
                members.insert(user_id, style);
            }
            self.snapshot = Some(StyleSnapshot {
                version: response.version,
                validated_at,
                max_age,
                members,
            });
        }
        self.snapshot
            .as_ref()
            .ok_or(Error::Protocol("missing membership snapshot"))
    }
}
