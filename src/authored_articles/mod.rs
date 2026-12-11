mod changes;
mod options;
mod source;

use crate::{Error, IdempotencyKey, Session};
use crate::session::checked;
pub use changes::{ArticleEdit, NewArticle};
pub use options::{ArticleOptions, ChapterNumber, EditKind, ListVisibility, PublishKind};
use reqwest::Method;
use serde::Deserialize;
pub use source::{ArticleSource, ArticleStatus};

pub struct AuthoredArticles<'a>(&'a Session);
scoped!(Session, AuthoredArticles, authored_articles, self);

#[derive(Clone, Debug, Deserialize)]
pub struct ArticleReceipt {
    pub id: String,
    pub permalink: String,
}
#[derive(Clone, Debug, Deserialize)]
pub struct DeletedArticle {
    pub id: String,
}

enum WriteArticle {
    Publish(NewArticle),
    Edit { id: String, changes: ArticleEdit },
}
pub struct PreparedArticleWrite {
    session: Session,
    key: IdempotencyKey,
    write: WriteArticle,
}
pub struct PreparedArticleDeletion {
    session: Session,
    key: IdempotencyKey,
    id: String,
}

impl AuthoredArticles<'_> {
    pub fn prepare_publish(
        &self,
        key: IdempotencyKey,
        article: NewArticle,
    ) -> Result<PreparedArticleWrite, Error> {
        article.validate()?;
        Ok(PreparedArticleWrite {
            session: self.0.clone(),
            key,
            write: WriteArticle::Publish(article),
        })
    }
    pub fn prepare_edit(
        &self,
        id: &str,
        key: IdempotencyKey,
        changes: ArticleEdit,
    ) -> Result<PreparedArticleWrite, Error> {
        changes.validate()?;
        Ok(PreparedArticleWrite {
            session: self.0.clone(),
            key,
            write: WriteArticle::Edit {
                id: id.to_owned(),
                changes,
            },
        })
    }
    pub fn prepare_delete(&self, id: &str, key: IdempotencyKey) -> PreparedArticleDeletion {
        PreparedArticleDeletion {
            session: self.0.clone(),
            key,
            id: id.to_owned(),
        }
    }
}
impl PreparedArticleWrite {
    pub async fn submit(&self) -> Result<ArticleReceipt, Error> {
        match &self.write {
            WriteArticle::Publish(article) => {
                self.session
                    .api_write(Method::POST, &["articles"], &self.key, article)
                    .await
            }
            WriteArticle::Edit { id, changes } => {
                let receipt: ArticleReceipt = self
                    .session
                    .api_write(Method::PUT, &["articles", id], &self.key, changes)
                    .await?;
                checked(receipt, |r| r.id == *id, "edited article ID does not match request")
            }
        }
    }
}
impl PreparedArticleDeletion {
    pub async fn submit(&self) -> Result<DeletedArticle, Error> {
        let receipt: DeletedArticle = self
            .session
            .api_write_bodyless(Method::DELETE, &["articles", &self.id], &self.key)
            .await?;
        checked(receipt, |r| r.id == self.id, "deleted article ID does not match request")
    }
}
