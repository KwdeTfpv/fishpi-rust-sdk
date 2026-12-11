use super::{RelationReceipt, RelationState, RelationshipPage, Relationships, target_id};
use crate::{
    Error, IdempotencyKey,
    community::{Listing, PublicAuthor, Tag},
};
use reqwest::Method;

impl Relationships<'_> {
    pub async fn followed_users(
        &self,
        page: RelationshipPage,
    ) -> Result<Listing<PublicAuthor>, Error> {
        self.list(&["me", "follows", "users"], page).await
    }

    pub async fn user_follow_state(&self, user_id: &str) -> Result<RelationState, Error> {
        self.state(&["me", "follows", "users", target_id(user_id)?])
            .await
    }

    pub async fn follow_user(
        &self,
        user_id: &str,
        key: &IdempotencyKey,
    ) -> Result<RelationReceipt, Error> {
        self.change(
            Method::PUT,
            &["me", "follows", "users", target_id(user_id)?],
            key,
        )
        .await
    }

    pub async fn unfollow_user(
        &self,
        user_id: &str,
        key: &IdempotencyKey,
    ) -> Result<RelationReceipt, Error> {
        self.change(
            Method::DELETE,
            &["me", "follows", "users", target_id(user_id)?],
            key,
        )
        .await
    }

    pub async fn followed_tags(&self, page: RelationshipPage) -> Result<Listing<Tag>, Error> {
        self.list(&["me", "follows", "tags"], page).await
    }

    pub async fn tag_follow_state(&self, tag_id: &str) -> Result<RelationState, Error> {
        self.state(&["me", "follows", "tags", target_id(tag_id)?])
            .await
    }

    pub async fn follow_tag(
        &self,
        tag_id: &str,
        key: &IdempotencyKey,
    ) -> Result<RelationReceipt, Error> {
        self.change(
            Method::PUT,
            &["me", "follows", "tags", target_id(tag_id)?],
            key,
        )
        .await
    }

    pub async fn unfollow_tag(
        &self,
        tag_id: &str,
        key: &IdempotencyKey,
    ) -> Result<RelationReceipt, Error> {
        self.change(
            Method::DELETE,
            &["me", "follows", "tags", target_id(tag_id)?],
            key,
        )
        .await
    }
}
