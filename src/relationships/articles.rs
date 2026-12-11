use super::{RelationReceipt, RelationState, RelationshipPage, Relationships, target_id};
use crate::{
    Error, IdempotencyKey,
    community::{ArticleSummary, Listing},
    content_actions::CurrentInteraction,
};
use reqwest::Method;
use serde::{Deserialize, Deserializer, de::Error as _};

#[derive(Debug, Clone, Deserialize)]
pub struct ArticleRelationReceipt {
    pub following: bool,
    pub changed: bool,
    #[serde(default)]
    pub interaction: CurrentInteraction<RelationState>,
}

#[derive(Debug, Clone)]
pub enum SavedArticle {
    Available(ArticleSummary),
    Unavailable { id: String },
}

impl<'de> Deserialize<'de> for SavedArticle {
    fn deserialize<D: Deserializer<'de>>(deserializer: D) -> Result<Self, D::Error> {
        #[derive(Deserialize)]
        #[serde(deny_unknown_fields)]
        struct Unavailable {
            id: String,
            available: bool,
        }
        #[derive(Deserialize)]
        #[serde(untagged)]
        enum Wire {
            Available {
                available: bool,
                #[serde(flatten)]
                article: ArticleSummary,
            },
            Unavailable(Unavailable),
        }
        match Wire::deserialize(deserializer)? {
            Wire::Available {
                available: true,
                article,
            } => Ok(Self::Available(article)),
            Wire::Unavailable(Unavailable {
                available: false,
                id,
            }) => Ok(Self::Unavailable { id }),
            _ => Err(D::Error::custom("article fields do not match availability")),
        }
    }
}

impl Relationships<'_> {
    pub async fn collected_articles(
        &self,
        page: RelationshipPage,
    ) -> Result<Listing<SavedArticle>, Error> {
        self.list(&["me", "collections"], page).await
    }

    pub async fn collection_state(&self, article_id: &str) -> Result<RelationState, Error> {
        self.state(&["me", "collections", target_id(article_id)?])
            .await
    }

    pub async fn collect_article(
        &self,
        article_id: &str,
        key: &IdempotencyKey,
    ) -> Result<ArticleRelationReceipt, Error> {
        self.change(
            Method::PUT,
            &["me", "collections", target_id(article_id)?],
            key,
        )
        .await
    }

    pub async fn remove_collection(
        &self,
        article_id: &str,
        key: &IdempotencyKey,
    ) -> Result<ArticleRelationReceipt, Error> {
        self.change(
            Method::DELETE,
            &["me", "collections", target_id(article_id)?],
            key,
        )
        .await
    }

    pub async fn subscribed_articles(
        &self,
        page: RelationshipPage,
    ) -> Result<Listing<SavedArticle>, Error> {
        self.list(&["me", "subscriptions"], page).await
    }

    pub async fn subscription_state(&self, article_id: &str) -> Result<RelationState, Error> {
        self.state(&["me", "subscriptions", target_id(article_id)?])
            .await
    }

    pub async fn subscribe_article(
        &self,
        article_id: &str,
        key: &IdempotencyKey,
    ) -> Result<ArticleRelationReceipt, Error> {
        self.change(
            Method::PUT,
            &["me", "subscriptions", target_id(article_id)?],
            key,
        )
        .await
    }

    pub async fn unsubscribe_article(
        &self,
        article_id: &str,
        key: &IdempotencyKey,
    ) -> Result<RelationReceipt, Error> {
        self.change(
            Method::DELETE,
            &["me", "subscriptions", target_id(article_id)?],
            key,
        )
        .await
    }
}
