use super::AccountPoints;
use crate::Error;
use serde::Deserialize;

impl AccountPoints<'_> {
    pub async fn donation_page(&self) -> Result<reqwest::Url, Error> {
        #[derive(Deserialize)]
        struct Page {
            url: String,
        }
        let page: Page = self.0.api_get(&["payments", "donation-page"], &[]).await?;
        let url =
            reqwest::Url::parse(&page.url).map_err(|_| Error::Protocol("invalid donation URL"))?;
        if url.origin() != self.0.transport().url("/").origin()
            || !url.username().is_empty()
            || url.password().is_some()
        {
            return Err(Error::Protocol(
                "donation page is not on the account origin",
            ));
        }
        Ok(url)
    }
}
