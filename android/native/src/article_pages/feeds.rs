use super::*;
use fishpi_sdk::community::{
    ArticleFeed, ArticleKind, ArticleOrder, ArticleSummary, PublicAuthor, TopicFeed, TopicKind,
    TopicOrder,
};

pub(super) fn author(a: &PublicAuthor, anon: bool) -> Value {
    if anon {
        return json!({"uid":"","name":"","label":"匿名用户","avatar":""});
    }
    json!({"uid":a.id,"name":a.user_name,"label":if a.user_nickname.is_empty(){&a.user_name}else{&a.user_nickname},"avatar":a.user_avatar_url})
}
pub(super) fn summary(a: &ArticleSummary) -> Value {
    json!({"id":a.id,"title":a.title,"preview":a.preview,"tags":a.tags,"author":author(&a.author,a.anonymous),"createdAt":a.created_at,"comments":a.comment_count,"views":a.view_count,"sticky":a.stick.as_ref().map(|s|s.active),"perfect":a.perfect})
}
pub(super) async fn articles(
    s: Session,
    filter: String,
    tag: String,
    n: i32,
) -> NativeResult<Value> {
    let p = page(n)?;
    let x = if tag.is_empty() {
        let (sort, kind) = match filter.as_str() {
            "recent" => (ArticleOrder::Latest, ArticleKind::Recent),
            "hot" => (ArticleOrder::Hot, ArticleKind::Recent),
            "active" => (ArticleOrder::Active, ArticleKind::Recent),
            "reply" => (ArticleOrder::Comments, ArticleKind::Recent),
            "month" => (ArticleOrder::MonthComments, ArticleKind::Recent),
            "long" => (ArticleOrder::Latest, ArticleKind::Long),
            "qna" => (ArticleOrder::Latest, ArticleKind::Qna),
            "perfect" => (ArticleOrder::Latest, ArticleKind::Perfect),
            _ => return Err(NativeError::invalid("帖子筛选无效")),
        };
        s.community()
            .articles(ArticleFeed {
                sort,
                kind,
                page: p,
            })
            .await?
    } else {
        target(&tag)?;
        let sort = match filter.as_str() {
            "recent" | "long" => TopicOrder::Latest,
            "hot" => TopicOrder::Hot,
            "active" => TopicOrder::Active,
            "reply" => TopicOrder::Comments,
            _ => return Err(NativeError::invalid("标签筛选无效")),
        };
        s.community()
            .tag_articles(
                &tag,
                TopicFeed {
                    sort,
                    kind: if filter == "long" {
                        TopicKind::Long
                    } else {
                        TopicKind::All
                    },
                    page: p,
                },
            )
            .await?
    };
    listing(n, x.pagination, x.list.iter().map(summary).collect())
}
pub(super) async fn vote_tally(s: Session, id: String) -> NativeResult<Value> {
    target(&id)?;
    let tally = s.reading().vote_tally(&id).await?;
    let vote = match tally.vote {
        Some(fishpi_sdk::reading::Vote::Up) => 1,
        Some(fishpi_sdk::reading::Vote::Down) => -1,
        None => 0,
    };
    Ok(json!({"vote":vote,"upCount":tally.up_count,"downCount":tally.down_count}))
}
pub(super) async fn tags(s: Session, n: i32) -> NativeResult<Value> {
    let x = s.community().tags(page(n)?).await?;
    listing(
        n,
        x.pagination,
        x.list
            .into_iter()
            .map(|t| json!({"id":t.id,"title":t.title}))
            .collect(),
    )
}
