use super::{GameDirectory, Listing, PageRequest, PublicAuthor, ViewerVote};
use crate::Error;
use serde::Deserialize;

#[derive(Clone, Copy, Default, Debug, PartialEq, Eq)]
pub enum GameOrder {
    #[default]
    Votes,
    Likes,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Game {
    pub id: String,
    pub name: String,
    pub description: String,
    pub url: String,
    #[serde(rename = "iconURL")]
    pub icon_url: String,
    pub author: PublicAuthor,
    pub up_count: u64,
    pub down_count: u64,
    pub user_vote: ViewerVote,
    pub created_at: i64,
    pub updated_at: i64,
}

impl GameDirectory<'_> {
    pub async fn list(&self, order: GameOrder, page: PageRequest) -> Result<Listing<Game>, Error> {
        let mut query = page.query();
        query.push((
            "sort",
            match order {
                GameOrder::Votes => "votes",
                GameOrder::Likes => "likes",
            }
            .into(),
        ));
        self.0.get(&["fish-games"], &query).await
    }
    pub async fn detail(&self, game_id: &str) -> Result<Game, Error> {
        self.0.get(&["fish-games", game_id], &[]).await
    }
}
