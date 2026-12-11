use super::*;
use fishpi_sdk::{
    authored_articles::{
        ArticleEdit, ArticleOptions, ChapterNumber, EditKind, ListVisibility, NewArticle,
        PublishKind,
    },
    drafts::{DraftBody, DraftForm, DraftHeading, DraftSummary},
    reading::Statement,
};
fn invalid() -> NativeError {
    NativeError::invalid("文章表单字段无效")
}
fn form(raw: &str) -> NativeResult<Value> {
    let v: Value = serde_json::from_str(raw).map_err(|_| invalid())?;
    if !v.is_object() {
        return Err(invalid());
    }
    Ok(v)
}
fn kind(n: u64) -> NativeResult<PublishKind> {
    Ok(match n {
        0 => PublishKind::Ordinary,
        1 => PublishKind::Discussion,
        2 => PublishKind::CityBroadcast,
        5 => PublishKind::Question,
        6 => PublishKind::LongForm,
        _ => return Err(NativeError::invalid("不支持新建该类型的帖子")),
    })
}
fn num(v: &Value, k: &str) -> NativeResult<Option<u64>> {
    v.get(k).map(|x| x.as_u64().ok_or_else(invalid)).transpose()
}
fn string(v: &Value, k: &str) -> NativeResult<Option<String>> {
    v.get(k)
        .map(|x| x.as_str().map(str::to_owned).ok_or_else(invalid))
        .transpose()
}
fn boolean(v: &Value, k: &str) -> NativeResult<Option<bool>> {
    v.get(k)
        .map(|x| x.as_bool().ok_or_else(invalid))
        .transpose()
}
fn options(v: &Value) -> NativeResult<ArticleOptions> {
    Ok(ArticleOptions {
        tags: string(v, "tags")?,
        reward_point: num(v, "rewardPoint")?,
        reward_content: string(v, "rewardContent")?,
        qna_offer_point: num(v, "qnaOfferPoint")?,
        commentable: boolean(v, "commentable")?,
        show_in_list: num(v, "showInList")?
            .map(|n| {
                u8::try_from(n)
                    .ok()
                    .and_then(|v| ListVisibility::try_from(v).ok())
                    .ok_or_else(invalid)
            })
            .transpose()?,
        statement: num(v, "statement")?
            .map(|n| {
                u8::try_from(n)
                    .ok()
                    .and_then(|v| Statement::try_from(v).ok())
                    .ok_or_else(invalid)
            })
            .transpose()?,
        notify_followers: boolean(v, "notifyFollowers")?,
        column_id: string(v, "columnId")?,
        column_title: string(v, "columnTitle")?,
        column_cover_url: string(v, "columnCoverURL")?,
        chapter_no: string(v, "chapterNo")?
            .filter(|s| !s.is_empty())
            .map(|s| Ok::<_, NativeError>(ChapterNumber::new(s.parse().map_err(|_| invalid())?)?))
            .transpose()?,
    })
}
fn draft_row(d: DraftSummary) -> Value {
    json!({"id":d.id,"title":d.heading.title,"tags":d.heading.tags,"summary":d.summary,"updatedAt":d.updated_at})
}
pub(super) async fn drafts(s: Session, n: i32) -> NativeResult<Value> {
    let d = s.drafts().list(page(n)?).await?;
    listing(n, d.pagination, d.list.into_iter().map(draft_row).collect())
}
pub(super) async fn open_draft(s: Session, id: String) -> NativeResult<Value> {
    target(&id)?;
    let d = s.drafts().detail(&id).await?;
    Ok(json!({"id":id,"form":d.into_form()}))
}
pub(super) async fn save_draft(
    s: Session,
    id: String,
    raw: String,
    k: String,
) -> NativeResult<Value> {
    let v = form(&raw)?;
    let form = DraftForm {
        heading: serde_json::from_value::<DraftHeading>(v.clone()).map_err(|_| invalid())?,
        body: serde_json::from_value::<DraftBody>(v).map_err(|_| invalid())?,
    };
    let k = key(&k)?;
    let d = s.drafts();
    let r = if id.is_empty() {
        d.prepare_create(k, form)?
    } else {
        target(&id)?;
        d.prepare_full_replacement(&id, k, form)?
    }
    .save()
    .await?;
    Ok(draft_row(r))
}
pub(super) async fn delete_draft(s: Session, id: String, k: String) -> NativeResult<Value> {
    target(&id)?;
    s.drafts().prepare_deletion(&id, key(&k)?).confirm().await?;
    Ok(json!({"id":id}))
}
pub(super) async fn source(s: Session, id: String) -> NativeResult<Value> {
    target(&id)?;
    let d = s.authored_articles().source(&id).await?;
    Ok(
        json!({"id":d.id,"updatedAt":d.updated_at,"editable":matches!(d.status,fishpi_sdk::authored_articles::ArticleStatus::Normal),"form":{"title":d.title,"tags":d.tags,"content":d.content,"type":d.article_type,"rewardContent":d.reward_content,"rewardPoint":d.reward_point,"qnaOfferPoint":d.qna_offer_point,"commentable":d.commentable,"anonymous":d.anonymous,"showInList":u8::from(d.show_in_list),"statement":u8::from(d.statement),"columnId":d.column_id,"columnTitle":d.column_title,"chapterNo":d.chapter_no,"columnCoverURL":d.column_cover_url}}),
    )
}
pub(super) async fn publish(
    s: Session,
    draft: String,
    raw: String,
    good: bool,
    k: String,
) -> NativeResult<Value> {
    let v = form(&raw)?;
    let mut article = NewArticle::new(
        string(&v, "title")?.ok_or_else(invalid)?,
        string(&v, "content")?.ok_or_else(invalid)?,
    );
    article.kind = num(&v, "type")?.map(kind).transpose()?;
    article.anonymous = boolean(&v, "anonymous")?;
    article.options = options(&v)?;
    article.good_post = Some(good);
    if !draft.is_empty() {
        target(&draft)?;
        article.draft_id = Some(draft)
    }
    let r = s
        .authored_articles()
        .prepare_publish(key(&k)?, article)?
        .submit()
        .await?;
    if r.id.is_empty() || r.permalink.is_empty() {
        return Err(NativeError::protocol("发布回执缺少帖子编号或链接"));
    }
    Ok(json!({"id":r.id}))
}
pub(super) async fn edit(s: Session, id: String, raw: String, k: String) -> NativeResult<Value> {
    target(&id)?;
    let v = form(&raw)?;
    let a = ArticleEdit {
        title: string(&v, "title")?,
        content: string(&v, "content")?,
        kind: num(&v, "type")?
            .map(|n| {
                if n == 3 {
                    Ok(EditKind::ExistingThought)
                } else {
                    kind(n).map(EditKind::Publishable)
                }
            })
            .transpose()?,
        options: options(&v)?,
    };
    let r = s
        .authored_articles()
        .prepare_edit(&id, key(&k)?, a)?
        .submit()
        .await?;
    Ok(json!({"id":r.id}))
}
