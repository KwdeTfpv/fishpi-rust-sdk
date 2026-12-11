use super::{
    GameDirectory, GameDirectoryActions, Listing, PageRequest, PublicAuthor, validate_text,
};
use crate::{Error, IdempotencyKey};
use reqwest::Method;
use serde::{Deserialize, Serialize};

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct GameComment {
    pub id: String,
    pub game_id: String,
    content: String,
    pub content_available: bool,
    pub author: PublicAuthor,
    pub created_at: i64,
}
impl GameComment {
    pub fn content(&self) -> Option<&str> {
        self.content_available.then_some(self.content.as_str())
    }
}
impl GameDirectory<'_> {
    pub async fn comments(
        &self,
        game_id: &str,
        page: PageRequest,
    ) -> Result<Listing<GameComment>, Error> {
        self.0
            .get(&["fish-games", game_id, "comments"], &page.query())
            .await
    }
}
impl GameDirectoryActions<'_> {
    pub async fn post_comment(
        &self,
        game_id: &str,
        content: &str,
        key: &IdempotencyKey,
    ) -> Result<GameComment, Error> {
        #[derive(Serialize)]
        struct Body<'a> {
            content: &'a str,
        }
        validate_text(
            content,
            500,
            "expected a comment of 1–500 characters after cleaning",
        )?;
        self.0
            .api_write(
                Method::POST,
                &["fish-games", game_id, "comments"],
                key,
                &Body { content },
            )
            .await
    }
}
