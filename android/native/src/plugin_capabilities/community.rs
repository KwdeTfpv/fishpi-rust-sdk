use std::sync::atomic::{AtomicU64, Ordering};
use std::time::{SystemTime, UNIX_EPOCH};

use fishpi_sdk::{
    IdempotencyKey, Session,
    authored_articles::{ChapterNumber, ListVisibility, NewArticle, PublishKind},
    breezemoons::Breezemoon,
    commenting::{CommentTarget, PublishOptions},
    community::{ArticleSummary, PageRequest, PublicAuthor, TopicFeed, TopicKind, TopicOrder},
    content_actions::{CurrentInteraction, Vote, VoteTarget},
    drafts::{DraftBody, DraftForm, DraftHeading, DraftSummary},
    notifications::{
        Notification, NotificationCategory, NotificationComment, NotificationQuery, ReadStatus,
    },
    reading::{ArticleDetail, ArticleInteractions, ArticleThanks, FollowState, Statement},
};
use serde_json::{Map, Value, json};

use crate::accounts::{NativeError, NativeResult};

static KEY_SEQUENCE: AtomicU64 = AtomicU64::new(1);

pub(crate) async fn call(
    s: &Session,
    method: &str,
    args: &serde_json::Value,
) -> Option<NativeResult<Value>> {
    Some(match method {
        "getArticles" => get_articles(s, args).await,
        "getArticleDetail" => get_article_detail(s, args).await,
        "getArticleHeat" => get_article_heat(s, args).await,
        "getArticleDrafts" => get_article_drafts(s, args).await,
        "getArticleDraftDetail" => get_article_draft_detail(s, args).await,
        "getBreezemoons" => get_breezemoons(s, args).await,
        "getNotices" => get_notices(s, args).await,
        "getNoticeUnreadCount" => get_notice_unread_count(s, args).await,
        "sendArticleComment" => send_article_comment(s, args).await,
        "followUser" => follow_user(s, args).await,
        "unfollowUser" => unfollow_user(s, args).await,
        "followArticle" => follow_article(s, args).await,
        "unfollowArticle" => unfollow_article(s, args).await,
        "voteArticle" => vote_article(s, args).await,
        "voteComment" => vote_comment(s, args).await,
        "thankArticle" => thank_article(s, args).await,
        "thankComment" => thank_comment(s, args).await,
        "rewardArticle" => reward_article(s, args).await,
        "watchArticle" => watch_article(s, args).await,
        "sendBreezemoon" => send_breezemoon(s, args).await,
        "publishArticle" => publish_article(s, args).await,
        "saveArticleDraft" => save_article_draft(s, args).await,
        "deleteArticleDraft" => delete_article_draft(s, args).await,
        _ => return None,
    })
}

async fn get_articles(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(
        &args,
        &["page", "size", "tag", "filter", "sort", "order", "type", "kind"],
    )?;
    let page = page_request(&args, 20)?;
    let tag = pick_text(&args, &["tag"])?;
    if tag.as_ref().is_some_and(|tag| {
        tag.chars().count() > 64
            || tag
                .chars()
                .any(|c| c.is_control() || c.is_whitespace() || matches!(c, '/' | '\\' | '?' | '#'))
    }) {
        return Err(NativeError::invalid("文章标签包含非法字符"));
    }
    let sort = topic_order(&args)?;
    let kind = topic_kind(&args)?;
    let data = match tag {
        Some(tag) => {
            s.community()
                .tag_articles(&tag, TopicFeed { sort, kind, page })
                .await?
        }
        None => {
            s.community()
                .articles(fishpi_sdk::community::ArticleFeed { sort: article_order(sort), kind: article_kind(kind), page })
                .await?
        }
    };
    let items = data.list.iter().map(article_json).collect();
    Ok(list_json(items, data.pagination))
}

async fn get_article_detail(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &["id", "articleId"])?;
    let id = required_id(&args, &["id", "articleId"])?;
    let detail = s.reading().article(&id, true).await?;
    Ok(article_detail_json(&detail))
}

async fn get_article_heat(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &["id", "articleId"])?;
    let id = required_id(&args, &["id", "articleId"])?;
    let heat = s.reading().heat(&id).await?;
    Ok(json!({
        "articleId": heat.article_id,
        "id": heat.article_id,
        "heat": heat.local_connections
    }))
}

async fn get_article_drafts(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &["page", "size"])?;
    let page = page_request(&args, 20)?;
    let data = s.drafts().list(page).await?;
    let items = data.list.iter().map(draft_summary_json).collect();
    Ok(list_json(items, data.pagination))
}

async fn get_article_draft_detail(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &["id", "draftId"])?;
    let id = required_id(&args, &["id", "draftId"])?;
    let draft = s.drafts().detail(&id).await?;
    Ok(draft_detail_json(&draft))
}

async fn get_breezemoons(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &["page", "size"])?;
    let page = page_request(&args, 20)?;
    let data = s.breezemoons().list(page).await?;
    let items = data.list.iter().map(breezemoon_json).collect();
    Ok(list_json(items, data.pagination))
}

async fn get_notices(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &["page", "size", "type", "category", "status", "read"])?;
    let page = number_arg(&args, "page")?.unwrap_or(1);
    let size = number_arg(&args, "size")?.unwrap_or(20);
    if !(1..=42_949_672).contains(&page) || !(1..=50).contains(&size) {
        return Err(NativeError::invalid("通知分页参数超出允许范围"));
    }
    let mut query = NotificationQuery::default();
    query.category = notification_category(&args)?;
    query.status = read_status(&args)?;
    query = query.with_page(page as u32, size as u8)?;
    let data = s.notifications().list(query).await?;
    let items = data.list.iter().map(notification_json).collect();
    Ok(list_json(items, data.pagination))
}

async fn get_notice_unread_count(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &[])?;
    let unread = s.notifications().unread_count().await?;
    Ok(json!({
        "total": unread.total,
        "unread": unread.total,
        "reply": unread.categories.reply,
        "point": unread.categories.point,
        "at": unread.categories.at,
        "broadcast": unread.categories.broadcast,
        "system": unread.categories.sys_announce,
        "sysAnnounce": unread.categories.sys_announce,
        "following": unread.categories.following,
        "commented": unread.categories.commented,
        "other": unread.categories.other,
        "categories": {
            "commented": unread.categories.commented,
            "reply": unread.categories.reply,
            "at": unread.categories.at,
            "following": unread.categories.following,
            "point": unread.categories.point,
            "broadcast": unread.categories.broadcast,
            "sysAnnounce": unread.categories.sys_announce,
            "other": unread.categories.other
        }
    }))
}

async fn send_article_comment(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(
        &args,
        &[
            "id",
            "articleId",
            "content",
            "replyId",
            "parentId",
            "anonymous",
            "onlyArticleAuthor",
        ],
    )?;
    let article_id = required_id(&args, &["id", "articleId"])?;
    let content = required_text(&args, &["content"])?;
    if content.chars().count() > 5_000 {
        return Err(NativeError::invalid("评论正文长度超过限制"));
    }
    let parent = pick_text(&args, &["replyId", "parentId"])?;
    let target = match parent.as_deref() {
        Some(parent_id) => CommentTarget::Reply { parent_id },
        None => CommentTarget::Article,
    };
    let options = PublishOptions {
        target,
        anonymous: pick_bool(&args, &["anonymous"])?.unwrap_or(false),
        only_article_author: pick_bool(&args, &["onlyArticleAuthor"])?.unwrap_or(false),
    };
    let receipt = s
        .commenting()
        .prepare_publish(&article_id, idempotency_key()?, &content, options)?
        .submit()
        .await?;
    Ok(json!({
        "id": receipt.id,
        "commentId": receipt.id,
        "articleId": article_id,
        "permalink": receipt.permalink,
        "created": true
    }))
}

async fn follow_user(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &["username", "userName", "userId", "follow"])?;
    let id = resolve_user_id(s, &args).await?;
    let follow = pick_bool(&args, &["follow"])?.unwrap_or(true);
    let key = idempotency_key()?;
    let receipt = if follow {
        s.relationships().follow_user(&id, &key).await?
    } else {
        s.relationships().unfollow_user(&id, &key).await?
    };
    Ok(json!({
        "userId": id,
        "following": receipt.following,
        "changed": receipt.changed,
        "action": if follow { "follow" } else { "unfollow" }
    }))
}

async fn unfollow_user(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &["username", "userName", "userId"])?;
    let id = resolve_user_id(s, &args).await?;
    if id.is_empty() {
        return Err(NativeError::invalid("需要指定要取消关注的用户"));
    }
    let receipt = s
        .relationships()
        .unfollow_user(&id, &idempotency_key()?)
        .await?;
    Ok(json!({
        "userId": id,
        "following": receipt.following,
        "changed": receipt.changed,
        "action": "unfollow"
    }))
}

async fn follow_article(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &["id", "articleId", "follow"])?;
    let id = required_id(&args, &["id", "articleId"])?;
    let follow = pick_bool(&args, &["follow"])?.unwrap_or(true);
    let key = idempotency_key()?;
    let receipt = if follow {
        s.relationships().collect_article(&id, &key).await?
    } else {
        s.relationships().remove_collection(&id, &key).await?
    };
    Ok(json!({
        "articleId": id,
        "following": receipt.following,
        "changed": receipt.changed,
        "action": if follow { "collect" } else { "uncollect" },
        "interaction": interaction_json(&receipt.interaction, relation_json)
    }))
}

async fn unfollow_article(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &["id", "articleId"])?;
    let id = required_id(&args, &["id", "articleId"])?;
    let receipt = s
        .relationships()
        .remove_collection(&id, &idempotency_key()?)
        .await?;
    Ok(json!({
        "articleId": id,
        "following": receipt.following,
        "changed": receipt.changed,
        "action": "uncollect",
        "interaction": interaction_json(&receipt.interaction, relation_json)
    }))
}

async fn watch_article(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &["id", "articleId", "watch"])?;
    let id = required_id(&args, &["id", "articleId"])?;
    let watch = pick_bool(&args, &["watch"])?.unwrap_or(true);
    let key = idempotency_key()?;
    let receipt = if watch {
        s.relationships().subscribe_article(&id, &key).await?
    } else {
        let receipt = s.relationships().unsubscribe_article(&id, &key).await?;
        return Ok(json!({
            "articleId": id,
            "watching": receipt.following,
            "following": receipt.following,
            "changed": receipt.changed,
            "action": "unwatch"
        }));
    };
    Ok(json!({
        "articleId": id,
        "watching": receipt.following,
        "following": receipt.following,
        "changed": receipt.changed,
        "action": "watch",
        "interaction": interaction_json(&receipt.interaction, relation_json)
    }))
}

async fn vote_article(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &["id", "articleId", "type", "vote", "like"])?;
    let id = required_id(&args, &["id", "articleId"])?;
    let direction = vote_direction(&args)?;
    let target = VoteTarget::Article(&id);
    let receipt = match direction {
        VoteDirection::Clear => {
            s.content_actions()
                .clear_vote(target, &idempotency_key()?)
                .await?
        }
        VoteDirection::Vote(vote) => {
            s.content_actions()
                .set_vote(target, vote, &idempotency_key()?)
                .await?
        }
    };
    Ok(vote_receipt_json("articleId", &id, &receipt))
}

async fn vote_comment(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &["id", "commentId", "type", "vote", "like"])?;
    let id = required_id(&args, &["id", "commentId"])?;
    let direction = vote_direction(&args)?;
    let target = VoteTarget::Comment(&id);
    let receipt = match direction {
        VoteDirection::Clear => {
            s.content_actions()
                .clear_vote(target, &idempotency_key()?)
                .await?
        }
        VoteDirection::Vote(vote) => {
            s.content_actions()
                .set_vote(target, vote, &idempotency_key()?)
                .await?
        }
    };
    Ok(vote_receipt_json("commentId", &id, &receipt))
}

async fn thank_article(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &["id", "articleId"])?;
    let id = required_id(&args, &["id", "articleId"])?;
    let receipt = s
        .content_actions()
        .prepare_article_thanks(&id, &idempotency_key()?)
        .confirm()
        .await?;
    Ok(json!({
        "id": receipt.id,
        "articleId": receipt.id,
        "thanked": receipt.thanked,
        "interaction": interaction_json(&receipt.interaction, article_thanks_json)
    }))
}

async fn thank_comment(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &["id", "commentId"])?;
    let id = required_id(&args, &["id", "commentId"])?;
    let receipt = s
        .content_actions()
        .prepare_comment_thanks(&id, &idempotency_key()?)
        .confirm()
        .await?;
    Ok(json!({
        "id": receipt.id,
        "commentId": receipt.id,
        "thanked": receipt.thanked,
        "interaction": interaction_json(&receipt.interaction, comment_thanks_json)
    }))
}

async fn reward_article(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &["id", "articleId", "points", "amount"])?;
    let id = required_id(&args, &["id", "articleId"])?;
    let points = pick_number(&args, &["points", "amount"])?;
    let current = s.content_actions().article_reward(&id).await?;
    if current.rewarded {
        return Ok(json!({
            "id": current.id,
            "articleId": current.id,
            "rewarded": true,
            "alreadyRewarded": true,
            "rewardPoint": current.reward_point,
            "action": "reward"
        }));
    }
    if points.is_some_and(|points| points != current.reward_point as u64) {
        return Err(NativeError::invalid("打赏积分与文章设置不一致"));
    }
    if current.reward_point <= 0 {
        return Err(NativeError::invalid("文章打赏积分设置无效"));
    }
    let receipt = s
        .content_actions()
        .prepare_article_reward(&id, &idempotency_key()?)
        .confirm()
        .await?;
    Ok(json!({
        "id": receipt.id,
        "articleId": receipt.id,
        "rewarded": receipt.rewarded,
        "rewardPoint": current.reward_point,
        "action": "reward"
    }))
}

async fn send_breezemoon(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &["content"])?;
    let content = required_text(&args, &["content"])?;
    if content.chars().count() > 512 {
        return Err(NativeError::invalid("清风内容长度超过限制"));
    }
    let breezemoon = s
        .my_breezemoons()
        .prepare_publish(idempotency_key()?, &content)?
        .submit()
        .await?;
    Ok(breezemoon_json(&breezemoon))
}

async fn publish_article(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(
        &args,
        &[
            "title",
            "content",
            "tag",
            "tags",
            "type",
            "kind",
            "articleType",
            "anonymous",
            "rewardPoint",
            "rewardContent",
            "qnaOfferPoint",
            "commentable",
            "notifyFollowers",
            "showInList",
            "statement",
            "columnId",
            "columnTitle",
            "chapterNo",
            "draftId",
        ],
    )?;
    let title = required_text(&args, &["title"])?;
    if title.chars().count() > 255 {
        return Err(NativeError::invalid("文章标题长度超过限制"));
    }
    let content = required_text(&args, &["content"])?;
    if !(4..=20_000).contains(&content.chars().count()) {
        return Err(NativeError::invalid("文章正文长度超出允许范围"));
    }
    let tags = pick_text(&args, &["tags", "tag"])?;
    if tags
        .as_ref()
        .is_some_and(|tags| tags.chars().count() > 255)
    {
        return Err(NativeError::invalid("文章标签长度超过限制"));
    }
    let mut article = NewArticle::new(title, content);
    article.kind = publish_kind(&args)?;
    article.anonymous = pick_bool(&args, &["anonymous"])?;
    article.draft_id = pick_text(&args, &["draftId"])?;
    article.options.tags = tags;
    article.options.reward_point = number_arg(&args, "rewardPoint")?;
    article.options.reward_content = pick_text(&args, &["rewardContent"])?;
    article.options.qna_offer_point = number_arg(&args, "qnaOfferPoint")?;
    article.options.commentable = pick_bool(&args, &["commentable"])?;
    article.options.notify_followers = pick_bool(&args, &["notifyFollowers"])?;
    article.options.show_in_list = show_in_list(&args)?;
    article.options.statement = statement(&args)?;
    article.options.column_id = pick_text(&args, &["columnId"])?;
    article.options.column_title = pick_text(&args, &["columnTitle"])?;
    article.options.chapter_no = chapter_number(&args)?;
    let receipt = s
        .authored_articles()
        .prepare_publish(idempotency_key()?, article)?
        .submit()
        .await?;
    Ok(json!({
        "id": receipt.id,
        "articleId": receipt.id,
        "permalink": receipt.permalink,
        "published": true
    }))
}

async fn save_article_draft(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(
        &args,
        &[
            "id",
            "draftId",
            "form",
            "title",
            "content",
            "tags",
            "tag",
            "thoughtContent",
            "rewardContent",
            "rewardPoint",
            "qnaOfferPoint",
            "commentable",
            "anonymous",
            "notifyFollowers",
            "showInList",
            "type",
            "articleType",
            "columnId",
            "columnTitle",
            "chapterNo",
            "statement",
        ],
    )?;
    let id = pick_text(&args, &["id", "draftId"])?;
    let form = draft_form(&args)?;
    let saved = match id {
        Some(id) => s
            .drafts()
            .prepare_full_replacement(&id, idempotency_key()?, form)?
            .save()
            .await?,
        None => s
            .drafts()
            .prepare_create(idempotency_key()?, form)?
            .save()
            .await?,
    };
    Ok(json!({
        "draftId": saved.id,
        "id": saved.id,
        "saved": true,
        "draft": draft_summary_json(&saved)
    }))
}

async fn delete_article_draft(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &["id", "draftId"])?;
    let id = required_id(&args, &["id", "draftId"])?;
    s.drafts()
        .prepare_deletion(&id, idempotency_key()?)
        .confirm()
        .await?;
    Ok(json!({
        "draftId": id,
        "id": id,
        "deleted": true
    }))
}

fn object(args: &Value) -> NativeResult<Map<String, Value>> {
    args.as_object()
        .cloned()
        .ok_or_else(|| NativeError::invalid("插件调用参数必须是对象"))
}

fn check_keys(args: &Map<String, Value>, allowed: &[&str]) -> NativeResult<()> {
    if args.keys().any(|key| !allowed.contains(&key.as_str())) {
        return Err(NativeError::invalid("插件调用参数包含未知字段"));
    }
    Ok(())
}

fn pick_text(args: &Map<String, Value>, keys: &[&str]) -> NativeResult<Option<String>> {
    let mut found: Option<(String, String)> = None;
    for key in keys {
        let Some(value) = args.get(*key) else {
            continue;
        };
        if value.is_null() {
            continue;
        }
        let Value::String(text) = value else {
            return Err(NativeError::invalid("插件调用参数类型应为字符串"));
        };
        let text = text.trim();
        if text.is_empty() {
            return Err(NativeError::invalid("插件调用字符串参数不能为空"));
        }
        if let Some((previous, _)) = &found {
            if previous != text {
                return Err(NativeError::invalid("插件调用参数相互冲突"));
            }
        } else {
            found = Some((text.to_owned(), key.to_string()));
        }
    }
    Ok(found.map(|(text, _)| text))
}

fn required_text(args: &Map<String, Value>, keys: &[&str]) -> NativeResult<String> {
    pick_text(args, keys)?.ok_or_else(|| NativeError::invalid("插件调用缺少必填字符串参数"))
}

fn required_id(args: &Map<String, Value>, keys: &[&str]) -> NativeResult<String> {
    let id = required_text(args, keys)?;
    if id.chars().count() > 128 {
        return Err(NativeError::invalid("资源标识长度超过限制"));
    }
    if id
        .chars()
        .any(|c| c.is_control() || c.is_whitespace() || matches!(c, '/' | '\\' | '?' | '#'))
    {
        return Err(NativeError::invalid("资源标识包含非法字符"));
    }
    Ok(id)
}

fn pick_bool(args: &Map<String, Value>, keys: &[&str]) -> NativeResult<Option<bool>> {
    let mut found = None;
    for key in keys {
        let Some(value) = args.get(*key) else {
            continue;
        };
        if value.is_null() {
            continue;
        }
        let Value::Bool(value) = value else {
            return Err(NativeError::invalid("插件调用参数类型应为布尔值"));
        };
        if let Some(previous) = found {
            if previous != *value {
                return Err(NativeError::invalid("插件调用参数相互冲突"));
            }
        } else {
            found = Some(*value);
        }
    }
    Ok(found)
}

fn pick_number(args: &Map<String, Value>, keys: &[&str]) -> NativeResult<Option<u64>> {
    let mut found = None;
    for key in keys {
        let Some(value) = args.get(*key) else {
            continue;
        };
        if value.is_null() {
            continue;
        }
        let number = value
            .as_u64()
            .or_else(|| {
                value.as_f64().and_then(|number| {
                    (number.is_finite()
                        && number >= 0.0
                        && number.fract() == 0.0
                        && number <= u64::MAX as f64)
                        .then_some(number as u64)
                })
            })
            .ok_or_else(|| NativeError::invalid("插件调用参数类型应为非负整数"))?;
        if let Some(previous) = found {
            if previous != number {
                return Err(NativeError::invalid("插件调用参数相互冲突"));
            }
        } else {
            found = Some(number);
        }
    }
    Ok(found)
}

fn number_arg(args: &Map<String, Value>, key: &str) -> NativeResult<Option<u64>> {
    pick_number(args, &[key])
}

fn page_request(args: &Map<String, Value>, size: u8) -> NativeResult<PageRequest> {
    let number = number_arg(args, "page")?.unwrap_or(1);
    let size = number_arg(args, "size")?.unwrap_or(size as u64);
    if !(1..=42_949_672).contains(&number) || !(1..=50).contains(&size) {
        return Err(NativeError::invalid("分页参数超出允许范围"));
    }
    Ok(PageRequest::new(number as u32, size as u8)?)
}

async fn resolve_user_id(s: &Session, args: &Map<String, Value>) -> NativeResult<String> {
    let raw = required_text(args, &["userId", "username", "userName"])?;
    if args.get("userId").is_some_and(|value| !value.is_null()) {
        if !(1..=19).contains(&raw.len())
            || raw.starts_with('0')
            || !raw.bytes().all(|byte| byte.is_ascii_digit())
        {
            return Err(NativeError::invalid("用户标识必须是数字 ID"));
        }
        return Ok(raw);
    }
    if raw.chars().count() > 80 {
        return Err(NativeError::invalid("用户名长度超过限制"));
    }
    let profile = s.member_pages().profile(&raw, false).await?;
    Ok(profile.id)
}

fn topic_order(args: &Map<String, Value>) -> NativeResult<TopicOrder> {
    let value = pick_text(args, &["sort", "order", "filter"])?;
    Ok(match value.as_deref() {
        None | Some("latest") | Some("new") | Some("all") => TopicOrder::Latest,
        Some("active") => TopicOrder::Active,
        Some("hot") => TopicOrder::Hot,
        Some("comments") => TopicOrder::Comments,
        Some(_) => return Err(NativeError::invalid("文章排序方式不受支持")),
    })
}

fn topic_kind(args: &Map<String, Value>) -> NativeResult<TopicKind> {
    let value = pick_text(args, &["type", "kind"])?;
    Ok(match value.as_deref() {
        None | Some("all") => TopicKind::All,
        Some("recent") => TopicKind::Recent,
        Some("long") | Some("longform") => TopicKind::Long,
        Some(_) => return Err(NativeError::invalid("文章类型不受支持")),
    })
}

fn article_order(sort: TopicOrder) -> fishpi_sdk::community::ArticleOrder {
    match sort {
        TopicOrder::Latest => fishpi_sdk::community::ArticleOrder::Latest,
        TopicOrder::Active => fishpi_sdk::community::ArticleOrder::Active,
        TopicOrder::Hot => fishpi_sdk::community::ArticleOrder::Hot,
        TopicOrder::Comments => fishpi_sdk::community::ArticleOrder::Comments,
    }
}

fn article_kind(kind: TopicKind) -> fishpi_sdk::community::ArticleKind {
    match kind {
        TopicKind::All => fishpi_sdk::community::ArticleKind::Recent,
        TopicKind::Recent => fishpi_sdk::community::ArticleKind::Recent,
        TopicKind::Long => fishpi_sdk::community::ArticleKind::Long,
    }
}

fn notification_category(args: &Map<String, Value>) -> NativeResult<Option<NotificationCategory>> {
    let mut found: Option<NotificationCategory> = None;
    for key in ["type", "category"] {
        let Some(value) = args.get(key) else {
            continue;
        };
        if value.is_null() {
            continue;
        }
        let category = match value {
            Value::Number(number) => {
                let number = number
                    .as_u64()
                    .ok_or_else(|| NativeError::invalid("通知类型不受支持"))?;
                match number {
                    0 => NotificationCategory::Commented,
                    1 => NotificationCategory::Reply,
                    2 => NotificationCategory::At,
                    3 => NotificationCategory::Following,
                    4 => NotificationCategory::Point,
                    5 => NotificationCategory::Broadcast,
                    6 => NotificationCategory::SysAnnounce,
                    _ => return Err(NativeError::invalid("通知类型不受支持")),
                }
            }
            Value::String(text) => {
                let text = text.trim();
                if let Ok(number) = text.parse::<u64>() {
                    match number {
                        0 => NotificationCategory::Commented,
                        1 => NotificationCategory::Reply,
                        2 => NotificationCategory::At,
                        3 => NotificationCategory::Following,
                        4 => NotificationCategory::Point,
                        5 => NotificationCategory::Broadcast,
                        6 => NotificationCategory::SysAnnounce,
                        _ => return Err(NativeError::invalid("通知类型不受支持")),
                    }
                } else {
                    match text {
                        "all" => return Ok(None),
                        "other" => NotificationCategory::Other,
                        "commented" | "comment" => NotificationCategory::Commented,
                        "reply" => NotificationCategory::Reply,
                        "at" => NotificationCategory::At,
                        "following" | "follow" => NotificationCategory::Following,
                        "point" => NotificationCategory::Point,
                        "broadcast" => NotificationCategory::Broadcast,
                        "sys-announce" | "sysAnnounce" | "system" => {
                            NotificationCategory::SysAnnounce
                        }
                        _ => return Err(NativeError::invalid("通知类型不受支持")),
                    }
                }
            }
            _ => return Err(NativeError::invalid("通知类型不受支持")),
        };
        if found.is_some_and(|previous| previous != category) {
            return Err(NativeError::invalid("通知类型参数相互冲突"));
        }
        found = Some(category);
    }
    Ok(found)
}

fn read_status(args: &Map<String, Value>) -> NativeResult<ReadStatus> {
    let value = pick_text(args, &["status", "read"])?;
    Ok(match value.as_deref() {
        None | Some("all") => ReadStatus::All,
        Some("read") | Some("true") => ReadStatus::Read,
        Some("unread") | Some("false") => ReadStatus::Unread,
        Some(_) => return Err(NativeError::invalid("通知已读状态不受支持")),
    })
}

enum VoteDirection {
    Clear,
    Vote(Vote),
}

fn vote_direction(args: &Map<String, Value>) -> NativeResult<VoteDirection> {
    let text = pick_text(args, &["type", "vote"])?;
    let like = pick_bool(args, &["like"])?;
    let from_text = match text.as_deref() {
        None => None,
        Some("up") | Some("like") => Some(VoteDirection::Vote(Vote::Up)),
        Some("down") | Some("dislike") => Some(VoteDirection::Vote(Vote::Down)),
        Some("clear") | Some("none") | Some("cancel") => Some(VoteDirection::Clear),
        Some(_) => return Err(NativeError::invalid("投票方向不受支持")),
    };
    let from_like = like.map(|like| {
        if like {
            VoteDirection::Vote(Vote::Up)
        } else {
            VoteDirection::Vote(Vote::Down)
        }
    });
    match (from_text, from_like) {
        (Some(VoteDirection::Clear), Some(_)) => Err(NativeError::invalid("投票参数相互冲突")),
        (Some(from_text), Some(from_like)) => {
            let same = match (&from_text, &from_like) {
                (VoteDirection::Vote(a), VoteDirection::Vote(b)) => {
                    matches!((a, b), (&Vote::Up, &Vote::Up) | (&Vote::Down, &Vote::Down))
                }
                _ => false,
            };
            if same {
                Ok(from_text)
            } else {
                Err(NativeError::invalid("投票参数相互冲突"))
            }
        }
        (Some(direction), None) => Ok(direction),
        (None, Some(direction)) => Ok(direction),
        (None, None) => Ok(VoteDirection::Vote(Vote::Up)),
    }
}

fn publish_kind(args: &Map<String, Value>) -> NativeResult<Option<PublishKind>> {
    let Some(kind) = pick_number(args, &["type", "kind", "articleType"])? else {
        return Ok(None);
    };
    Ok(Some(match kind {
        0 => PublishKind::Ordinary,
        1 => PublishKind::Discussion,
        2 => PublishKind::CityBroadcast,
        5 => PublishKind::Question,
        6 => PublishKind::LongForm,
        _ => return Err(NativeError::invalid("文章类型不受支持")),
    }))
}

fn show_in_list(args: &Map<String, Value>) -> NativeResult<Option<ListVisibility>> {
    let Some(value) = number_arg(args, "showInList")? else {
        return Ok(None);
    };
    Ok(Some(match value {
        0 => ListVisibility::Hidden,
        1 => ListVisibility::Listed,
        _ => return Err(NativeError::invalid("列表可见性仅支持 0 或 1")),
    }))
}

fn statement(args: &Map<String, Value>) -> NativeResult<Option<Statement>> {
    let Some(value) = args.get("statement") else {
        return Ok(None);
    };
    if value.is_null() {
        return Ok(None);
    }
    let number = match value {
        Value::Number(number) => number
            .as_u64()
            .ok_or_else(|| NativeError::invalid("声明类型不受支持"))?,
        Value::String(text) => match text.trim() {
            "none" | "" => 0,
            "ai" => 1,
            "spoiler" => 2,
            "fiction" => 3,
            _ => return Err(NativeError::invalid("声明类型不受支持")),
        },
        _ => return Err(NativeError::invalid("声明类型不受支持")),
    };
    if number > 3 {
        return Err(NativeError::invalid("声明类型不受支持"));
    }
    let statement =
        Statement::try_from(number as u8).map_err(|_| NativeError::invalid("声明类型不受支持"))?;
    Ok(Some(statement))
}

fn chapter_number(args: &Map<String, Value>) -> NativeResult<Option<ChapterNumber>> {
    let Some(value) = number_arg(args, "chapterNo")? else {
        return Ok(None);
    };
    let value = u32::try_from(value).map_err(|_| NativeError::invalid("章节号超出允许范围"))?;
    Ok(Some(ChapterNumber::new(value)?))
}

fn draft_form(args: &Map<String, Value>) -> NativeResult<DraftForm> {
    let merged = draft_values(args)?;
    let title = required_text(&merged, &["title"])?;
    if title.chars().count() > 255 {
        return Err(NativeError::invalid("草稿标题长度超过限制"));
    }
    let content = opt_text(&merged, &["content"])?.unwrap_or_default();
    if content.chars().count() > 20_000 {
        return Err(NativeError::invalid("草稿正文长度超过限制"));
    }
    let thought = opt_text(&merged, &["thoughtContent"])?.unwrap_or_default();
    if thought.chars().count() > 1_024_000 {
        return Err(NativeError::invalid("草稿想法正文长度超过限制"));
    }
    let reward_content = opt_text(&merged, &["rewardContent"])?.unwrap_or_default();
    if reward_content.chars().count() > 102_400 {
        return Err(NativeError::invalid("草稿付费正文长度超过限制"));
    }
    let tags = opt_text(&merged, &["tags", "tag"])?.unwrap_or_default();
    if tags.chars().count() > 255 {
        return Err(NativeError::invalid("草稿标签长度超过限制"));
    }
    let column_id = opt_text(&merged, &["columnId"])?.unwrap_or_default();
    if column_id.len() > 19 || !column_id.bytes().all(|byte| byte.is_ascii_digit()) {
        return Err(NativeError::invalid("草稿专栏标识不合法"));
    }
    let column_title = opt_text(&merged, &["columnTitle"])?.unwrap_or_default();
    if column_title.chars().count() > 64 {
        return Err(NativeError::invalid("草稿专栏标题长度超过限制"));
    }
    let chapter_no = opt_text(&merged, &["chapterNo"])?.unwrap_or_default();
    if chapter_no.chars().count() > 32 {
        return Err(NativeError::invalid("草稿章节号长度超过限制"));
    }
    let article_type = pick_number(&merged, &["type", "articleType"])?.unwrap_or(0);
    if article_type > 6 {
        return Err(NativeError::invalid("草稿文章类型不受支持"));
    }
    let reward_point = number_arg(&merged, "rewardPoint")?.unwrap_or(0);
    let qna_offer_point = number_arg(&merged, "qnaOfferPoint")?.unwrap_or(0);
    if reward_point > i32::MAX as u64 || qna_offer_point > i32::MAX as u64 {
        return Err(NativeError::invalid("草稿积分超出允许范围"));
    }
    let show = number_arg(&merged, "showInList")?.unwrap_or(1);
    if show > 1 {
        return Err(NativeError::invalid("草稿列表可见性仅支持 0 或 1"));
    }
    Ok(DraftForm {
        heading: DraftHeading {
            title,
            tags,
            article_type: article_type as u8,
            column_id,
            column_title,
            chapter_no,
        },
        body: DraftBody {
            content,
            thought_content: thought,
            reward_content,
            reward_point: reward_point as u32,
            qna_offer_point: qna_offer_point as u32,
            commentable: pick_bool(&merged, &["commentable"])?.unwrap_or(true),
            anonymous: pick_bool(&merged, &["anonymous"])?.unwrap_or(false),
            notify_followers: pick_bool(&merged, &["notifyFollowers"])?.unwrap_or(false),
            show_in_list: show as u8,
            statement: statement(&merged)?.unwrap_or(Statement::None),
        },
    })
}

fn draft_values(args: &Map<String, Value>) -> NativeResult<Map<String, Value>> {
    let allowed = [
        "title",
        "content",
        "tags",
        "tag",
        "thoughtContent",
        "rewardContent",
        "rewardPoint",
        "qnaOfferPoint",
        "commentable",
        "anonymous",
        "notifyFollowers",
        "showInList",
        "type",
        "articleType",
        "columnId",
        "columnTitle",
        "chapterNo",
        "statement",
    ];
    let mut merged = Map::new();
    if let Some(form) = args.get("form") {
        let form = form
            .as_object()
            .ok_or_else(|| NativeError::invalid("草稿表单参数必须是对象"))?;
        for (key, value) in form {
            if !allowed.contains(&key.as_str()) {
                return Err(NativeError::invalid("草稿表单包含未知字段"));
            }
            merged.insert(key.clone(), value.clone());
        }
    }
    for (key, value) in args {
        if matches!(key.as_str(), "form" | "id" | "draftId") {
            continue;
        }
        if !allowed.contains(&key.as_str()) {
            return Err(NativeError::invalid("草稿参数包含未知字段"));
        }
        if let Some(previous) = merged.get(key) {
            if previous != value {
                return Err(NativeError::invalid("草稿参数相互冲突"));
            }
        }
        merged.insert(key.clone(), value.clone());
    }
    Ok(merged)
}

fn opt_text(args: &Map<String, Value>, keys: &[&str]) -> NativeResult<Option<String>> {
    let mut found: Option<String> = None;
    for key in keys {
        let Some(value) = args.get(*key) else {
            continue;
        };
        if value.is_null() {
            continue;
        }
        let Value::String(text) = value else {
            return Err(NativeError::invalid("插件调用参数类型应为字符串"));
        };
        if found.as_deref().is_some_and(|previous| previous != text) {
            return Err(NativeError::invalid("插件调用参数相互冲突"));
        }
        found = Some(text.clone());
    }
    Ok(found)
}

fn idempotency_key() -> NativeResult<IdempotencyKey> {
    let stamp = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|duration| duration.as_nanos())
        .unwrap_or_default();
    let sequence = KEY_SEQUENCE.fetch_add(1, Ordering::Relaxed);
    let key = format!("plugin-{stamp:x}-{sequence:x}");
    IdempotencyKey::new(&key).map_err(|_| NativeError::internal())
}

fn list_json(items: Vec<Value>, pagination: fishpi_sdk::Pagination) -> Value {
    json!({
        "list": items,
        "pagination": {
            "page": pagination.p,
            "size": pagination.size,
            "total": pagination.total,
            "pageCount": pagination.page_count
        }
    })
}

fn author_json(author: &PublicAuthor) -> Value {
    json!({
        "id": author.id,
        "userName": author.user_name,
        "userNickname": author.user_nickname,
        "userAvatarURL": author.user_avatar_url,
        "nickname": author.user_nickname,
        "avatar": author.user_avatar_url,
        "name": author.user_nickname
    })
}

fn article_json(article: &ArticleSummary) -> Value {
    let stick = article.stick.as_ref().map(|stick| {
        json!({
            "active": stick.active,
            "permanent": stick.permanent,
            "expiresAt": stick.expires_at
        })
    });
    let sticky = article.stick.as_ref().map(|stick| stick.active);
    json!({
        "id": article.id,
        "articleId": article.id,
        "title": article.title,
        "preview": article.preview,
        "tags": article.tags,
        "type": article.article_type,
        "articleType": article.article_type,
        "anonymous": article.anonymous,
        "author": author_json(&article.author),
        "permalink": article.permalink,
        "createdAt": article.created_at,
        "time": article.created_at,
        "updatedAt": article.updated_at,
        "commentCount": article.comment_count,
        "viewCount": article.view_count,
        "perfect": article.perfect,
        "stick": stick,
        "sticky": sticky
    })
}

fn article_detail_json(detail: &ArticleDetail) -> Value {
    let mut value = article_json(&detail.summary);
    value["content"] = json!(detail.content);
    value["contentHtml"] = json!(detail.content_html);
    value["contentFormat"] = json!(match detail.content_format {
        fishpi_sdk::reading::ContentFormat::Markdown => "markdown",
        fishpi_sdk::reading::ContentFormat::Thought => "thought",
    });
    value["commentable"] = json!(detail.commentable);
    value["statement"] = json!(detail.statement.map(u8::from));
    value["rewardPoint"] = json!(detail.reward_point);
    value["rewarded"] = json!(detail.rewarded);
    value["rewardContent"] = json!(detail.reward_content);
    value["rewardContentHtml"] = json!(detail.reward_content_html);
    value["qna"] = json!(detail.qna.as_ref().map(|qna| json!({
        "offerPoint": qna.offer_point,
        "accepted": qna.accepted
    })));
    value["interactions"] = json!(detail.interactions.as_ref().map(interactions_json));
    value
}

fn interactions_json(interactions: &ArticleInteractions) -> Value {
    json!({
        "vote": interactions.vote.as_ref().map(vote_json),
        "thanks": interactions.thanks.as_ref().map(article_thanks_json),
        "collection": interactions.collection.as_ref().map(follow_state_json),
        "subscription": interactions.subscription.as_ref().map(follow_state_json)
    })
}

fn vote_json(vote: &fishpi_sdk::reading::ArticleVote) -> Value {
    json!({
        "id": vote.id,
        "vote": vote.vote.map(|vote| match vote {
            Vote::Up => "up",
            Vote::Down => "down",
        }),
        "upCount": vote.up_count,
        "downCount": vote.down_count
    })
}

fn article_thanks_json(thanks: &ArticleThanks) -> Value {
    json!({
        "id": thanks.id,
        "thanked": thanks.thanked,
        "thankCount": thanks.thank_count,
        "thankPoint": thanks.thank_point
    })
}

fn comment_thanks_json(thanks: &fishpi_sdk::content_actions::CommentThanksState) -> Value {
    json!({
        "id": thanks.id,
        "thanked": thanks.thanked,
        "canThank": thanks.can_thank,
        "thankCount": thanks.thank_count,
        "thankPoint": thanks.thank_point
    })
}

fn follow_state_json(state: &FollowState) -> Value {
    json!({
        "targetId": state.target_id,
        "following": state.following
    })
}

fn relation_json(state: &FollowState) -> Value {
    follow_state_json(state)
}

fn interaction_json<T>(interaction: &CurrentInteraction<T>, map: fn(&T) -> Value) -> Value {
    match interaction {
        CurrentInteraction::NotReported => json!({"state": "notReported"}),
        CurrentInteraction::NotVisible => json!({"state": "notVisible"}),
        CurrentInteraction::Visible(value) => json!({
            "state": "visible",
            "value": map(value)
        }),
    }
}

fn vote_receipt_json<'a>(
    id_key: &'a str,
    id: &'a str,
    receipt: &fishpi_sdk::content_actions::VoteReceipt,
) -> Value {
    let mut value = json!({
        "id": receipt.result.id,
        "vote": receipt.result.vote.map(|vote| match vote {
            Vote::Up => "up",
            Vote::Down => "down",
        }),
        "upCount": receipt.result.up_count,
        "downCount": receipt.result.down_count,
        "interaction": interaction_json(&receipt.interaction, vote_json)
    });
    value[id_key] = json!(id);
    value
}

fn breezemoon_json(breezemoon: &Breezemoon) -> Value {
    json!({
        "id": breezemoon.id,
        "content": breezemoon.content,
        "contentHtml": breezemoon.content_html,
        "createdAt": breezemoon.created_at,
        "time": breezemoon.created_at,
        "updatedAt": breezemoon.updated_at,
        "author": author_json(&breezemoon.author)
    })
}

fn draft_summary_json(draft: &DraftSummary) -> Value {
    json!({
        "id": draft.id,
        "draftId": draft.id,
        "summary": draft.summary,
        "createdAt": draft.created_at,
        "updatedAt": draft.updated_at,
        "title": draft.heading.title,
        "tags": draft.heading.tags,
        "type": draft.heading.article_type,
        "articleType": draft.heading.article_type,
        "columnId": draft.heading.column_id,
        "columnTitle": draft.heading.column_title,
        "chapterNo": draft.heading.chapter_no
    })
}

fn draft_detail_json(draft: &fishpi_sdk::drafts::DraftDetail) -> Value {
    let heading = &draft.heading;
    let body = &draft.body;
    json!({
        "id": draft.id,
        "draftId": draft.id,
        "summary": draft.summary,
        "createdAt": draft.created_at,
        "updatedAt": draft.updated_at,
        "title": heading.title,
        "tags": heading.tags,
        "type": heading.article_type,
        "articleType": heading.article_type,
        "columnId": heading.column_id,
        "columnTitle": heading.column_title,
        "chapterNo": heading.chapter_no,
        "content": body.content,
        "thoughtContent": body.thought_content,
        "rewardContent": body.reward_content,
        "rewardPoint": body.reward_point,
        "qnaOfferPoint": body.qna_offer_point,
        "commentable": body.commentable,
        "anonymous": body.anonymous,
        "notifyFollowers": body.notify_followers,
        "showInList": body.show_in_list,
        "statement": u8::from(body.statement)
    })
}

fn notification_json(notification: &Notification) -> Value {
    let content = notification.content.as_ref().map(|content| {
        json!({
            "url": content.url,
            "article": content.article.as_ref().map(article_json),
            "comment": content.comment.as_ref().map(notification_comment_json),
            "actor": content.actor.as_ref().map(author_json)
        })
    });
    json!({
        "id": notification.id,
        "type": notification.notification_type,
        "notificationType": notification.notification_type,
        "category": notification_category_wire(notification.category),
        "title": notification.title,
        "hasRead": notification.has_read,
        "read": notification.has_read,
        "createdAt": notification.created_at,
        "time": notification.created_at,
        "description": notification.description,
        "descriptionHtml": notification.description_html,
        "content": content
    })
}

fn notification_comment_json(comment: &NotificationComment) -> Value {
    json!({
        "id": comment.id,
        "articleId": comment.article_id,
        "parentId": comment.parent_id,
        "content": comment.content,
        "contentHtml": comment.content_html,
        "contentVisible": comment.content_visible,
        "createdAt": comment.created_at,
        "time": comment.created_at,
        "anonymous": comment.anonymous,
        "author": comment.author.as_ref().map(author_json),
        "type": comment.comment_type,
        "commentType": comment.comment_type,
        "paragraph": comment.paragraph.as_ref().map(|paragraph| json!({
            "id": paragraph.id,
            "kind": paragraph.kind,
            "index": paragraph.index,
            "snapshot": paragraph.snapshot,
            "state": paragraph.state
        })),
        "permalink": comment.permalink
    })
}

fn notification_category_wire(category: NotificationCategory) -> &'static str {
    match category {
        NotificationCategory::Commented => "commented",
        NotificationCategory::Reply => "reply",
        NotificationCategory::At => "at",
        NotificationCategory::Following => "following",
        NotificationCategory::Point => "point",
        NotificationCategory::Broadcast => "broadcast",
        NotificationCategory::SysAnnounce => "sys-announce",
        NotificationCategory::Other => "other",
    }
}
