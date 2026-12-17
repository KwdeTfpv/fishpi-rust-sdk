use fishpi_sdk::{
    community::{ArticleFeed, ArticleKind, ArticleOrder, PageRequest},
    reading::{CommentOrder, CommentPage, CommentQuery},
};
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

call_session!(Java_dev_fishpi_mobile_data_HomeFeedNative_hotComment, _e, handle, s => {
    let hot = s
        .community()
        .articles(ArticleFeed {
            page: PageRequest::new(1, 8)?,
            kind: ArticleKind::Recent,
            sort: ArticleOrder::Hot,
        })
        .await?;
    let mut threads: Vec<Vec<Value>> = Vec::new();
    for article in hot
        .list
        .into_iter()
        .filter(|a| !a.stick.as_ref().is_some_and(|stick| stick.active))
        .take(4)
    {
        let comments = match s
            .reading()
            .comments(
                &article.id,
                CommentQuery::Flat {
                    page: PageRequest::new(1, 10)?,
                    sort: CommentOrder::Hot,
                },
            )
            .await
        {
            Ok(CommentPage::Flat(page)) => page,
            _ => continue,
        };
        let mut picks: Vec<Value> = Vec::new();
        for comment in comments.list {
            if comment.anonymous {
                continue;
            }
            let Some(content) = comment.content.as_ref() else {
                continue;
            };
            let text = plain(&content.markdown);
            if text.is_empty() {
                continue;
            }
            picks.push(json!({
                "articleId": article.id,
                "articleTitle": article.title.trim(),
                "commentId": comment.id,
                "author": comment.author.user_name,
                "nickname": comment.author.user_nickname,
                "avatar": comment.author.user_avatar_url,
                "content": text,
                "createdAt": comment.created_at,
                "upCount": comment.interactions.as_ref().map(|i| i.vote.up_count).unwrap_or(0),
            }));
            if picks.len() >= 3 {
                break;
            }
        }
        if !picks.is_empty() {
            threads.push(picks);
        }
    }
    let mut rows: Vec<Value> = Vec::new();
    for round in 0..3 {
        for picks in &threads {
            if let Some(row) = picks.get(round) {
                rows.push(row.clone());
            }
        }
    }
    Ok(json!({"rows": rows}))
});
