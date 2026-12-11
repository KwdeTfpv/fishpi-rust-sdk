use crate::{Error, Session};
use reqwest::Method;
use serde::{Deserialize, Serialize};
use crate::validation::utf16_within;

pub struct Editor<'a>(&'a Session);
scoped!(Session, Editor, editor, self);

impl Editor<'_> {
    pub async fn preview(&self, content: &str) -> Result<String, Error> {
        if !utf16_within(content, 0..=1_024_000)
            || content
                .chars()
                .any(|c| c.is_control() && !matches!(c, '\n' | '\r' | '\t'))
        {
            return Err(Error::InvalidInput("invalid Markdown preview content"));
        }
        #[derive(Serialize)]
        struct Source<'a> {
            content: &'a str,
        }
        #[derive(Deserialize)]
        struct Preview {
            html: String,
        }
        let preview: Preview = self
            .0
            .api_command(
                Method::POST,
                &["markdown", "preview"],
                &[],
                None,
                Some(&Source { content }),
            )
            .await?;
        Ok(preview.html)
    }
}
