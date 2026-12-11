use super::{Commenting, ParagraphAnchor, validate_id};
use crate::{
    Error, IdempotencyKey, Session,
    reading::{CommentDetail, CommentKind},
};
use reqwest::Method;
use serde::{Deserialize, Serialize};

use crate::session::checked;
use crate::validation::chars_within;

#[derive(Debug, Clone, Copy, Default)]
pub enum CommentTarget<'a> {
    #[default]
    Article,
    Paragraph(&'a ParagraphAnchor),
    Reply {
        parent_id: &'a str,
    },
    ParagraphReply {
        parent: &'a CommentDetail,
    },
}

#[derive(Debug, Clone, Copy, Default)]
pub struct PublishOptions<'a> {
    pub target: CommentTarget<'a>,
    pub anonymous: bool,
    pub only_article_author: bool,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct NewComment {
    content: String,
    anonymous: bool,
    visible: bool,
    #[serde(skip_serializing_if = "Option::is_none")]
    parent_id: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    paragraph_id: Option<ParagraphAnchor>,
}

#[derive(Serialize)]
struct EditComment {
    content: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    visible: Option<bool>,
}

enum Write {
    Publish {
        article_id: String,
        body: NewComment,
    },
    Edit {
        comment_id: String,
        body: EditComment,
    },
}

pub struct PreparedComment {
    session: Session,
    key: IdempotencyKey,
    write: Write,
}

pub struct PreparedCommentRemoval {
    session: Session,
    key: IdempotencyKey,
    comment_id: String,
}

#[derive(Debug, Clone, Deserialize)]
pub struct CommentReceipt {
    pub id: String,
    pub permalink: String,
}

#[derive(Debug, Clone, Deserialize)]
pub struct RemovedComment {
    pub id: String,
    pub removed: bool,
}

fn validate_content(content: &str) -> Result<String, Error> {
    if content.trim().is_empty() || !chars_within(content, 0..=4096) {
        return Err(Error::InvalidInput(
            "expected nonblank Markdown of at most 4096 characters",
        ));
    }
    Ok(content.to_owned())
}

impl Commenting<'_> {
    pub fn prepare_publish(
        &self,
        article_id: &str,
        key: IdempotencyKey,
        content: &str,
        options: PublishOptions<'_>,
    ) -> Result<PreparedComment, Error> {
        validate_id(article_id)?;
        let (parent_id, paragraph_id) = match options.target {
            CommentTarget::Article => (None, None),
            CommentTarget::Paragraph(id) => (None, Some(id.clone())),
            CommentTarget::Reply { parent_id } => {
                validate_id(parent_id)?;
                (Some(parent_id.to_owned()), None)
            }
            CommentTarget::ParagraphReply { parent } => {
                if parent.comment.article_id != article_id
                    || parent.kind != CommentKind::Paragraph
                    || parent.comment.content.is_none()
                {
                    return Err(Error::InvalidInput(
                        "expected a readable paragraph comment from this article",
                    ));
                }
                validate_id(&parent.comment.id)?;
                let paragraph = parent.paragraph.as_ref().ok_or(Error::InvalidInput(
                    "paragraph reply requires a paragraph association",
                ))?;
                (
                    Some(parent.comment.id.clone()),
                    Some(ParagraphAnchor::new(&paragraph.id)?),
                )
            }
        };
        let body = NewComment {
            content: validate_content(content)?,
            anonymous: options.anonymous,
            visible: options.only_article_author,
            parent_id,
            paragraph_id,
        };
        Ok(PreparedComment {
            session: self.0.clone(),
            key,
            write: Write::Publish {
                article_id: article_id.into(),
                body,
            },
        })
    }

    pub fn prepare_edit(
        &self,
        comment_id: &str,
        key: IdempotencyKey,
        content: &str,
        only_article_author: Option<bool>,
    ) -> Result<PreparedComment, Error> {
        validate_id(comment_id)?;
        let body = EditComment {
            content: validate_content(content)?,
            visible: only_article_author,
        };
        Ok(PreparedComment {
            session: self.0.clone(),
            key,
            write: Write::Edit {
                comment_id: comment_id.into(),
                body,
            },
        })
    }

    pub fn prepare_delete(
        &self,
        comment_id: &str,
        key: IdempotencyKey,
    ) -> Result<PreparedCommentRemoval, Error> {
        validate_id(comment_id)?;
        Ok(PreparedCommentRemoval {
            session: self.0.clone(),
            key,
            comment_id: comment_id.into(),
        })
    }
}

impl PreparedComment {
    pub async fn submit(&self) -> Result<CommentReceipt, Error> {
        let receipt: CommentReceipt = match &self.write {
            Write::Publish { article_id, body } => {
                self.session
                    .api_write(
                        Method::POST,
                        &["articles", article_id, "comments"],
                        &self.key,
                        body,
                    )
                    .await?
            }
            Write::Edit { comment_id, body } => {
                let receipt: CommentReceipt = self
                    .session
                    .api_write(Method::PUT, &["comments", comment_id], &self.key, body)
                    .await?;
                checked(receipt, |r| &r.id == comment_id, "unexpected edited comment ID")?
            }
        };
        if receipt.id.trim().is_empty() || receipt.permalink.trim().is_empty() {
            return Err(Error::Protocol("invalid comment receipt"));
        }
        Ok(receipt)
    }
}

impl PreparedCommentRemoval {
    pub async fn submit(&self) -> Result<RemovedComment, Error> {
        let receipt: RemovedComment = self
            .session
            .api_write_bodyless(Method::DELETE, &["comments", &self.comment_id], &self.key)
            .await?;
        checked(
            receipt,
            |r| r.removed && r.id == self.comment_id,
            "invalid comment deletion receipt",
        )
    }
}
