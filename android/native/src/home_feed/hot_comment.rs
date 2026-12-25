use super::{NativeError, NativeResult, listing};
use fishpi_sdk::{
    community::{ArticleFeed, ArticleKind, ArticleOrder, PageRequest},
    reading::{CommentOrder, CommentPage, CommentQuery},
};
use futures_util::{StreamExt, stream};
use serde_json::{Value, json};

const EXCERPT_LIMIT: usize = 96;

fn take_bracketed(chars: &mut std::iter::Peekable<std::str::Chars<'_>>) -> String {
    let mut label = String::new();
    let mut depth = 1u32;
    for c in chars.by_ref() {
        match c {
            '[' => {
                depth += 1;
                label.push(c);
            }
            ']' => {
                depth -= 1;
                if depth == 0 {
                    break;
                }
                label.push(c);
            }
            _ => label.push(c),
        }
    }
    label
}

fn skip_bracketed(chars: &mut std::iter::Peekable<std::str::Chars<'_>>) {
    let mut depth = 1u32;
    for c in chars.by_ref() {
        match c {
            '[' => depth += 1,
            ']' => {
                depth -= 1;
                if depth == 0 {
                    break;
                }
            }
            _ => {}
        }
    }
}

fn plain(raw: &str) -> String {
    let mut out = String::new();
    let mut chars = raw.chars().peekable();
    while let Some(ch) = chars.next() {
        match ch {
            '!' if chars.peek() == Some(&'[') => {
                chars.next();
                skip_bracketed(&mut chars);
                if chars.peek() == Some(&'(') {
                    chars.next();
                    for c in chars.by_ref() {
                        if c == ')' {
                            break;
                        }
                    }
                }
            }
            '[' => {
                let label = take_bracketed(&mut chars);
                if chars.peek() == Some(&'(') {
                    chars.next();
                    for c in chars.by_ref() {
                        if c == ')' {
                            break;
                        }
                    }
                    out.push_str(&plain(&label));
                } else {
                    out.push('[');
                    out.push_str(&label);
                    out.push(']');
                }
            }
            '*' | '`' | '~' => {}
            c if c.is_whitespace() => out.push(' '),
            c => out.push(c),
        }
    }
    let collapsed = out.split_whitespace().collect::<Vec<_>>().join(" ");
    let mut chars = collapsed.chars();
    let mut excerpt: String = chars.by_ref().take(EXCERPT_LIMIT).collect();
    if chars.next().is_some() {
        excerpt.push('…');
    }
    excerpt
}

const THREADS_PER_PAGE: u8 = 6;
const PICKS_PER_THREAD: usize = 5;

async fn picks(s: &fishpi_sdk::Session, id: String, title: String) -> NativeResult<Vec<Value>> {
    let query = CommentQuery::Flat {
        page: PageRequest::new(1, 20)?,
        sort: CommentOrder::Hot,
    };
    let comments = match s.reading().comments(&id, query).await {
        Ok(CommentPage::Flat(page)) if page.pagination.p == 1 => page.list,
        Ok(_) => return Err(NativeError::protocol("热评视图或页码不符")),
        Err(fishpi_sdk::Error::Api { status: 404, .. }) => return Ok(Vec::new()),
        Err(e) => return Err(e.into()),
    };
    let mut rows = Vec::new();
    for comment in comments {
        if comment.article_id != id || comment.id.is_empty() {
            return Err(NativeError::protocol("热评所属帖子或编号不符"));
        }
        if comment.anonymous {
            continue;
        }
        let Some(content) = comment.content else {
            continue;
        };
        let text = plain(&content.markdown);
        if text.is_empty() {
            continue;
        }
        rows.push(json!({
            "articleId": id, "articleTitle": title.trim(), "commentId": comment.id,
            "author": comment.author.user_name, "nickname": comment.author.user_nickname,
            "avatar": comment.author.user_avatar_url, "content": text,
            "createdAt": comment.created_at,
            "upCount": comment.interactions.map(|i| i.vote.up_count).unwrap_or(0),
        }));
        if rows.len() == PICKS_PER_THREAD {
            break;
        }
    }
    Ok(rows)
}

call_session!(Java_dev_fishpi_mobile_data_HomeFeedNative_hotComment, _e, handle, s, page: int => {
    let n = u32::try_from(page).map_err(|_| NativeError::invalid("页码无效"))?;
    let hot = s.community().articles(ArticleFeed {
        page: PageRequest::new(n, THREADS_PER_PAGE)?,
        kind: ArticleKind::Recent,
        sort: ArticleOrder::Hot,
    }).await?;
    let articles = hot.list.into_iter().filter(|a| {
        a.comment_count > 0 && !a.stick.as_ref().is_some_and(|stick| stick.active)
    });
    let mut requests = stream::iter(articles.map(|a| picks(&s, a.id, a.title))).buffered(3);
    let mut rows = Vec::new();
    let mut failure = None;
    while let Some(result) = requests.next().await {
        match result {
            Ok(thread) => rows.extend(thread),
            Err(e) => failure = Some(e),
        }
    }
    let partial = failure.is_some();
    if rows.is_empty() && let Some(e) = failure {
        return Err(e);
    }
    let mut result = listing(page, hot.pagination, rows)?;
    result["partial"] = json!(partial);
    Ok(result)
});
