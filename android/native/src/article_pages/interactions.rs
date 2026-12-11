use super::*;
use fishpi_sdk::{
    commenting::{CommentTarget, PublishOptions},
    content_actions::{Vote, VoteTarget},
    reading::CommentKind,
};
pub(super) async fn vote(
    s: Session,
    id: String,
    comment: bool,
    direction: i32,
    k: String,
) -> NativeResult<Value> {
    target(&id)?;
    let dest = if comment {
        VoteTarget::Comment(&id)
    } else {
        VoteTarget::Article(&id)
    };
    let k = key(&k)?;
    let a = s.content_actions();
    let r = match direction {
        0 => a.clear_vote(dest, &k).await?,
        1 => a.set_vote(dest, Vote::Up, &k).await?,
        -1 => a.set_vote(dest, Vote::Down, &k).await?,
        _ => return Err(NativeError::invalid("投票方向无效")),
    };
    same(&id, &r.result.id)?;
    Ok(json!({"id":id}))
}
pub(super) async fn collection(
    s: Session,
    id: String,
    wanted: bool,
    k: String,
) -> NativeResult<Value> {
    let k = key(&k)?;
    let a = s.relationships();
    let r = if wanted {
        a.collect_article(&id, &k).await?
    } else {
        a.remove_collection(&id, &k).await?
    };
    if r.following != wanted {
        return Err(NativeError::protocol("收藏回执状态不符"));
    }
    Ok(json!({"following":r.following}))
}
pub(super) async fn subscription(
    s: Session,
    id: String,
    wanted: bool,
    k: String,
) -> NativeResult<Value> {
    let k = key(&k)?;
    let a = s.relationships();
    let selected = if wanted {
        a.subscribe_article(&id, &k).await?.following
    } else {
        a.unsubscribe_article(&id, &k).await?.following
    };
    if selected != wanted {
        return Err(NativeError::protocol("订阅回执状态不符"));
    }
    Ok(json!({"following":selected}))
}
pub(super) async fn thanks_quote(s: Session, id: String, comment: bool) -> NativeResult<Value> {
    target(&id)?;
    let a = s.content_actions();
    if comment {
        let q = a.comment_thanks(&id).await?;
        same(&id, &q.id)?;
        Ok(json!({"available":q.can_thank&&!q.thanked,"cost":q.thank_point}))
    } else {
        let q = a.article_thanks(&id).await?;
        same(&id, &q.id)?;
        Ok(json!({"available":!q.thanked,"cost":q.thank_point}))
    }
}
pub(super) async fn thanks(
    s: Session,
    id: String,
    comment: bool,
    k: String,
) -> NativeResult<Value> {
    target(&id)?;
    let k = key(&k)?;
    let a = s.content_actions();
    let (rid, selected) = if comment {
        let r = a.prepare_comment_thanks(&id, &k).confirm().await?;
        (r.id, r.thanked)
    } else {
        let r = a.prepare_article_thanks(&id, &k).confirm().await?;
        (r.id, r.thanked)
    };
    same(&id, &rid)?;
    if !selected {
        return Err(NativeError::protocol("感谢回执状态不符"));
    }
    Ok(json!({"id":rid}))
}
pub(super) async fn reward(s: Session, id: String, k: String) -> NativeResult<Value> {
    target(&id)?;
    let k = key(&k)?;
    let r = s
        .content_actions()
        .prepare_article_reward(&id, &k)
        .confirm()
        .await?;
    same(&id, &r.id)?;
    if !r.rewarded {
        return Err(NativeError::protocol("打赏回执状态不符"));
    }
    Ok(json!({"id":r.id}))
}
pub(super) async fn post_comment(
    s: Session,
    id: String,
    parent: String,
    anchor: String,
    anonymous: bool,
    private: bool,
    body: String,
    k: String,
) -> NativeResult<Value> {
    target(&id)?;
    let k = key(&k)?;
    let detail;
    let paragraph;
    let dest = if parent.is_empty() {
        if anchor.is_empty() {
            CommentTarget::Article
        } else {
            paragraph = fishpi_sdk::commenting::ParagraphAnchor::new(&anchor)?;
            CommentTarget::Paragraph(&paragraph)
        }
    } else {
        target(&parent)?;
        detail = s.reading().comment(&parent).await?;
        same(&parent, &detail.comment.id)?;
        same(&id, &detail.comment.article_id)?;
        if detail.comment.content.is_none() {
            return Err(NativeError::invalid("不能回复不可见的评论"));
        }
        if detail.kind == CommentKind::Paragraph {
            CommentTarget::ParagraphReply { parent: &detail }
        } else {
            CommentTarget::Reply { parent_id: &parent }
        }
    };
    let r = s
        .commenting()
        .prepare_publish(
            &id,
            k,
            &body,
            PublishOptions {
                target: dest,
                anonymous,
                only_article_author: private,
            },
        )?
        .submit()
        .await?;
    Ok(json!({"id":r.id}))
}
