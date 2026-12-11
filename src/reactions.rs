use crate::{Error, IdempotencyKey, Session, community::Community};
use reqwest::Method;
use serde::{Deserialize, Deserializer, Serialize};

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ReactionState {
    pub target_id: String,
    pub target_type: String,
    pub group_type: String,
    pub current_user_reaction: String,
    pub summary: Vec<ReactionSummary>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ReactionSummary {
    pub value: String,
    pub emoji: String,
    pub count: u64,
    pub selected: bool,
    pub users: Option<Vec<String>>,
    pub user_details: Option<Vec<ReactionUser>>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ReactionUser {
    pub user_name: String,
    pub display_name: String,
    #[serde(rename = "avatarURL")]
    pub avatar_url: String,
}

#[derive(Debug, Clone, Default)]
pub enum CurrentInteraction {
    #[default]
    NotReported,
    NotVisible,
    Visible(ReactionState),
}

impl<'de> Deserialize<'de> for CurrentInteraction {
    fn deserialize<D: Deserializer<'de>>(de: D) -> Result<Self, D::Error> {
        Ok(Option::<ReactionState>::deserialize(de)?
            .map(Self::Visible)
            .unwrap_or(Self::NotVisible))
    }
}

#[derive(Debug, Clone, Deserialize)]
pub struct ReactionReceipt {
    #[serde(flatten)]
    pub original: ReactionState,
    pub changed: bool,
    #[serde(default)]
    pub interaction: CurrentInteraction,
}

#[derive(Serialize)]
struct Choice<'a> {
    value: &'a str,
}

#[derive(Debug, Clone, Deserialize)]
pub struct Emoji {
    pub value: String,
    pub emoji: String,
}

#[derive(Debug, Clone, Copy)]
pub enum ContentTarget<'a> {
    Article(&'a str),
    Comment(&'a str),
}
impl<'a> ContentTarget<'a> {
    fn path(self) -> [&'a str; 3] {
        match self {
            Self::Article(id) => ["articles", id, "reactions"],
            Self::Comment(id) => ["comments", id, "reactions"],
        }
    }
}

impl Community<'_> {
    pub async fn reaction_emojis(&self) -> Result<Vec<Emoji>, Error> {
        #[derive(Deserialize)]
        struct Catalog {
            list: Vec<Emoji>,
        }
        Ok(self
            .0
            .get::<Catalog>(&["reactions", "emojis"], &[])
            .await?
            .list)
    }
    pub async fn reactions(&self, target: ContentTarget<'_>) -> Result<ReactionState, Error> {
        self.0.get(&target.path(), &[]).await
    }
}

pub struct MyReaction<'a> {
    session: &'a Session,
    target: ContentTarget<'a>,
}
impl Session {
    pub fn reaction_to<'a>(&'a self, target: ContentTarget<'a>) -> MyReaction<'a> {
        MyReaction {
            session: self,
            target,
        }
    }
}
impl MyReaction<'_> {
    pub async fn set(&self, value: &str, key: &IdempotencyKey) -> Result<ReactionReceipt, Error> {
        set(self.session, &self.target.path(), value, key).await
    }
    pub async fn clear(&self, key: &IdempotencyKey) -> Result<ReactionReceipt, Error> {
        clear(self.session, &self.target.path(), key).await
    }
}
pub(crate) async fn set(
    session: &Session,
    path: &[&str],
    value: &str,
    key: &IdempotencyKey,
) -> Result<ReactionReceipt, Error> {
    if value.is_empty() {
        return Err(Error::InvalidInput("empty reaction value"));
    }
    session
        .api_write(Method::PUT, path, key, &Choice { value })
        .await
}
pub(crate) async fn clear(
    session: &Session,
    path: &[&str],
    key: &IdempotencyKey,
) -> Result<ReactionReceipt, Error> {
    session
        .api_write_bodyless(Method::DELETE, path, key)
        .await
}
