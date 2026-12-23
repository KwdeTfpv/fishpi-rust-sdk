use super::*;
use fishpi_sdk::{
    commenting::{ParagraphAnchor, ParagraphCommentQuery, ParagraphFilter},
    reactions::ContentTarget,
    reading::{Comment, CommentOrder},
};

pub(super) fn row(id: &str, c: Comment) -> NativeResult<Value> {
    same(id, &c.article_id)?;
    let mut v = json!({"id":c.id,"parent":c.parent_id,"createdAt":c.created_at,"content":c.content.as_ref().map(|x|&x.markdown),"contentHtml":c.content.as_ref().map(|x|&x.html),"author":feeds::author(&c.author,c.anonymous)});
    if let Some(i) = c.interactions {
        v["vote"] = json!({"value":reader::vote(i.vote.vote),"up":i.vote.up_count,"down":i.vote.down_count});
        v["thanks"] = json!({"selected":i.thanks.thanked,"count":i.thanks.thank_count,"cost":i.thanks.thank_point});
    }
    Ok(v)
}
pub(super) async fn paragraphs(s: Session, id: String, n: i32) -> NativeResult<Value> {
    target(&id)?;
    let r = s.reading().paragraphs(&id, page(n)?, false).await?;
    listing(n,r.pagination,r.list.into_iter().map(|a|json!({"id":a.id.as_str(),"index":a.index,"text":a.snapshot,"count":a.comment_count})).collect())
}
pub(super) async fn paragraph_comments(
    s: Session,
    id: String,
    anchor: String,
    n: i32,
    oldest: bool,
) -> NativeResult<Value> {
    target(&id)?;
    let orphaned = anchor == "orphaned";
    let query = ParagraphCommentQuery {
        paragraph: if orphaned {
            None
        } else {
            Some(ParagraphAnchor::new(&anchor)?)
        },
        state: if orphaned {
            ParagraphFilter::Orphaned
        } else {
            ParagraphFilter::Active
        },
        sort: if oldest {
            CommentOrder::Oldest
        } else {
            CommentOrder::Latest
        },
        page: page(n)?,
    };
    let r = s.reading().paragraph_comments(&id, query).await?;
    listing(
        n,
        r.pagination,
        r.list
            .into_iter()
            .map(|x| row(&id, x.comment))
            .collect::<NativeResult<_>>()?,
    )
}
pub(super) async fn edit(s: Session, id: String, body: String, k: String) -> NativeResult<Value> {
    target(&id)?;
    let r = s
        .commenting()
        .prepare_edit(&id, key(&k)?, &body, None)?
        .submit()
        .await?;
    Ok(json!({"id":r.id}))
}
pub(super) async fn delete(s: Session, id: String, k: String) -> NativeResult<Value> {
    target(&id)?;
    let r = s
        .commenting()
        .prepare_delete(&id, key(&k)?)?
        .submit()
        .await?;
    Ok(json!({"id":r.id}))
}
pub(super) async fn acceptance(s: Session, id: String) -> NativeResult<Value> {
    target(&id)?;
    let q = s.content_actions().comment_acceptance(&id).await?;
    same(&id, &q.id)?;
    Ok(json!({"available":q.can_accept && !q.accepted,"cost":q.offer_point}))
}
pub(super) async fn accept(s: Session, id: String, k: String) -> NativeResult<Value> {
    target(&id)?;
    let r = s
        .content_actions()
        .prepare_acceptance(&id, &key(&k)?)
        .confirm()
        .await?;
    same(&id, &r.id)?;
    if !r.accepted {
        return Err(NativeError::protocol("未确认采纳"));
    }
    Ok(json!({"id":r.id}))
}
pub(super) async fn stick(s: Session, id: String, k: String) -> NativeResult<Value> {
    target(&id)?;
    let r = s
        .content_actions()
        .prepare_paid_stick(&id, &key(&k)?)
        .confirm()
        .await?;
    same(&id, &r.id)?;
    Ok(json!({"paid":r.paid_points}))
}
pub(super) async fn choices(s: Session, id: String, comment: bool) -> NativeResult<Value> {
    target(&id)?;
    let c = s.community();
    let t = if comment {
        ContentTarget::Comment(&id)
    } else {
        ContentTarget::Article(&id)
    };
    let r = c.reactions(t).await?;
    same(&id, &r.target_id)?;
    same(if comment { "comment" } else { "article" }, &r.target_type)?;
    same("emoji", &r.group_type)?;
    let catalog = c.reaction_emojis().await?;
    Ok(
        json!({"current":r.current_user_reaction,"rows":catalog.iter().map(|e|json!({"value":e.value,"label":e.emoji,"count":r.summary.iter().find(|x|x.value==e.value).map(|x|x.count).unwrap_or(0)})).collect::<Vec<_>>()}),
    )
}
pub(super) async fn reaction(
    s: Session,
    id: String,
    comment: bool,
    value: String,
    k: String,
) -> NativeResult<Value> {
    target(&id)?;
    let t = if comment {
        ContentTarget::Comment(&id)
    } else {
        ContentTarget::Article(&id)
    };
    let a = s.reaction_to(t);
    let k = key(&k)?;
    let r = if value.is_empty() {
        a.clear(&k).await?
    } else {
        a.set(&value, &k).await?
    };
    same(&id, &r.original.target_id)?;
    same(&value, &r.original.current_user_reaction)?;
    Ok(json!({"id":id}))
}
