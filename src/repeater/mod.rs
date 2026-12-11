mod actions;
use crate::{Error, FishPi, Session, community::size_param, resource::Reader};
use crate::validation::is_ascii_digits;
pub use actions::{LikeReceipt, LikeSelection, Submission, SubmissionReceipt};
use serde::{Deserialize, Serialize};

pub struct Repeater<'a>(Reader<'a>);
pub struct RepeaterActions<'a>(&'a Session);
scoped!(FishPi, Repeater, repeater, guest);
scoped!(Session, RepeaterActions, repeater_actions, self);
impl Session {
    pub fn repeater(&self) -> Repeater<'_> {
        Repeater(Reader::Account(self))
    }
}
#[derive(Clone, Copy, Debug, PartialEq, Eq, Deserialize, Serialize)]
#[serde(rename_all = "lowercase")]
pub enum Genre {
    Joke,
    Kfc,
    Fish,
}
impl Genre {
    fn wire(self) -> &'static str {
        match self {
            Self::Joke => "joke",
            Self::Kfc => "kfc",
            Self::Fish => "fish",
        }
    }
}
#[derive(Clone, Debug, Deserialize, PartialEq, Eq)]
#[serde(try_from = "String")]
pub struct ItemId(String);
impl TryFrom<String> for ItemId {
    type Error = Error;
    fn try_from(id: String) -> Result<Self, Error> {
        if !(1..=32).contains(&id.len()) || !is_ascii_digits(&id) {
            return Err(Error::InvalidInput(
                "expected 1 to 32 decimal digits in repeater ID",
            ));
        }
        Ok(Self(id))
    }
}
impl ItemId {
    pub fn as_str(&self) -> &str {
        &self.0
    }
}
#[derive(Clone, Debug, Deserialize)]
pub struct Author {
    pub id: String,
    pub name: String,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Item {
    pub id: ItemId,
    #[serde(rename = "type")]
    pub genre: Genre,
    pub content: String,
    pub like_count: u64,
    pub created_time: u64,
    pub liked: bool,
    pub author: Option<Author>,
}
impl Repeater<'_> {
    pub async fn top(&self, genre: Option<Genre>, size: Option<u8>) -> Result<Vec<Item>, Error> {
        #[derive(Deserialize)]
        struct Items {
            items: Vec<Item>,
        }
        let size = size.unwrap_or(12);
        if !(1..=50).contains(&size) {
            return Err(Error::InvalidInput("expected 1 to 50 repeater items"));
        }
        let mut q = vec![size_param(size)];
        if let Some(g) = genre {
            q.push(("type", g.wire().into()));
        }
        let data: Items = self.0.get(&["repeater", "items"], &q).await?;
        if data.items.len() > size as usize
            || data
                .items
                .iter()
                .any(|i| genre.is_some_and(|g| g != i.genre))
        {
            return Err(Error::Protocol("unexpected repeater list"));
        }
        Ok(data.items)
    }
    pub async fn random(
        &self,
        genre: Option<Genre>,
        exclude: Option<&ItemId>,
    ) -> Result<Option<Item>, Error> {
        #[derive(Deserialize)]
        struct Next {
            item: Option<Item>,
        }
        let mut q = vec![];
        if let Some(g) = genre {
            q.push(("type", g.wire().into()));
        }
        if let Some(id) = exclude {
            q.push(("excludeId", id.as_str().into()));
        }
        let data: Next = self.0.get(&["repeater", "next"], &q).await?;
        if data
            .item
            .as_ref()
            .is_some_and(|i| exclude == Some(&i.id) || genre.is_some_and(|g| g != i.genre))
        {
            return Err(Error::Protocol("unexpected random repeater item"));
        }
        Ok(data.item)
    }
}
