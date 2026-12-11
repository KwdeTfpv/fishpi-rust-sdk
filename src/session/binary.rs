use super::Session;
use crate::{
    Error, IdempotencyKey,
    transport::{binary_response, limited_body},
};
use reqwest::{
    Method,
    header::{AUTHORIZATION, CONTENT_TYPE},
};
use serde::de::DeserializeOwned;

impl Session {
    pub(crate) async fn api_binary_upload<T: DeserializeOwned>(
        &self,
        path: &[&str],
        key: &IdempotencyKey,
        mime: &'static str,
        bytes: reqwest::Body,
    ) -> Result<T, Error> {
        let access = self.access(None).await?;
        let req = self
            .http
            .resource(Method::POST, path, &[])?
            .header(AUTHORIZATION, access.authorization.clone())
            .header("Idempotency-Key", key.header().clone())
            .header(CONTENT_TYPE, mime)
            .body(bytes);
        let result = self.http.send(req).await.map(|(data, _)| data);
        if let Err(e) = &result
            && e.status() == Some(401)
        {
            self.mark_rejected(&access).await;
        }
        result
    }
    pub(crate) async fn open_private_image(
        &self,
        path: &[&str],
    ) -> Result<(&'static str, Vec<u8>), Error> {
        let access = self.access(None).await?;
        let req = self
            .http
            .resource(Method::POST, path, &[])?
            .header(AUTHORIZATION, access.authorization.clone());
        let (ty, response) = match binary_response(req, &["image/png", "image/jpeg"]).await {
            Err(e) if e.status() == Some(401) => {
                self.mark_rejected(&access).await;
                return Err(e);
            }
            r => r?,
        };
        let bytes = limited_body(response, 5 * 1024 * 1024).await?;
        if !match ty {
            "image/png" => bytes.starts_with(b"\x89PNG\r\n\x1a\n"),
            "image/jpeg" => bytes.starts_with(b"\xff\xd8\xff"),
            _ => false,
        } {
            return Err(Error::Protocol(
                "invalid private image payload; material may already be consumed",
            ));
        }
        Ok((ty, bytes))
    }
    pub(crate) async fn binary_read(
        &self,
        path: &[&str],
        query: &[(&str, String)],
        mime: &'static str,
    ) -> Result<reqwest::Response, Error> {
        let mut access = self.access(None).await?;
        for attempt in 0..2 {
            let req = self
                .http
                .resource(Method::GET, path, query)?
                .header(AUTHORIZATION, access.authorization.clone());
            match binary_response(req, &[mime]).await {
                Ok((_, resp)) => return Ok(resp),
                Err(e) if e.status() == Some(401) && attempt == 0 => {
                    access = self.access(Some(&access)).await?
                }
                Err(e) => {
                    if e.status() == Some(401) {
                        self.mark_rejected(&access).await;
                    }
                    return Err(e);
                }
            }
        }
        unreachable!()
    }
}
