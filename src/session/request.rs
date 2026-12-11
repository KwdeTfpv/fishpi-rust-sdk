use super::{Access, Session};
use crate::{Error, IdempotencyKey};
use reqwest::{Method, RequestBuilder, header::AUTHORIZATION};
use serde::{Serialize, de::DeserializeOwned};

impl Session {
    pub(crate) async fn api_get<T: DeserializeOwned>(
        &self,
        path: &[&str],
        query: &[(&str, String)],
    ) -> Result<T, Error> {
        let get = |access: &Access| -> Result<RequestBuilder, Error> {
            Ok(self
                .http
                .resource(Method::GET, path, query)?
                .header(AUTHORIZATION, access.authorization.clone()))
        };
        let first = self.access(None).await?;
        match self.http.send(get(&first)?).await {
            Ok((data, _)) => Ok(data),
            Err(e) if e.status() == Some(401) => {
                let next = self.access(Some(&first)).await?;
                match self.http.send(get(&next)?).await {
                    Ok((data, _)) => Ok(data),
                    Err(e) => {
                        if e.status() == Some(401) {
                            self.mark_rejected(&next).await;
                        }
                        Err(e)
                    }
                }
            }
            Err(e) => Err(e),
        }
    }

    pub(crate) async fn security_change<T: DeserializeOwned>(
        &self,
        method: Method,
        path: &[&str],
        key: Option<&IdempotencyKey>,
        body: &impl Serialize,
    ) -> Result<T, Error> {
        let mut req = self.http.resource(method, path, &[])?;
        if let Some(key) = key {
            req = req.header("Idempotency-Key", key.header().clone());
        }
        let bytes = serde_json::to_vec(body)
            .map_err(|_| Error::InvalidInput("invalid security change body"))?;
        let req = req
            .header(reqwest::header::CONTENT_TYPE, "application/json")
            .body(bytes);
        let (mut slot, access) = loop {
            let access = self.access(None).await?;
            let slot = self.state.clone().lock_owned().await;
            let current = slot.as_ref().ok_or(Error::SessionExpired)?;
            if current
                .access
                .as_ref()
                .is_some_and(|a| std::sync::Arc::ptr_eq(a, &access))
            {
                break (slot, access);
            }
        };
        let owner = self.clone();
        let req = req.header(AUTHORIZATION, access.authorization.clone());
        let value = tokio::spawn(async move {
            let result = async {
                let current = owner.withdraw(&mut slot)?;
                match owner.http.send::<serde_json::Value>(req).await {
                    Ok((data, _)) => Ok(data),
                    Err(e)
                        if matches!(
                            e.status(),
                            Some(400 | 403 | 404 | 405 | 409 | 410 | 413 | 415 | 422 | 429)
                        ) =>
                    {
                        super::persistence::Slot::exchange(
                            owner.store.as_ref(),
                            None,
                            current.record.as_deref(),
                        )?;
                        *slot = Some(current);
                        Err(e)
                    }
                    Err(e) => Err(e),
                }
            }
            .await;
            if slot.is_none() {
                owner.ended.send_replace(true);
            }
            result
        })
        .await
        .map_err(|_| Error::Protocol("security change interrupted"))??;
        serde_json::from_value(value)
            .map_err(|_| Error::Protocol("invalid security change receipt"))
    }

    pub(crate) async fn api_command<T: DeserializeOwned>(
        &self,
        method: Method,
        path: &[&str],
        query: &[(&str, String)],
        key: Option<&IdempotencyKey>,
        body: Option<&impl Serialize>,
    ) -> Result<T, Error> {
        let mut request = self.http.resource(method, path, query)?;
        if let Some(key) = key {
            request = request.header("Idempotency-Key", key.header().clone());
        }
        if let Some(body) = body {
            request = request.json(body);
        }
        let access = self.access(None).await?;
        let request = request.header(AUTHORIZATION, access.authorization.clone());
        match self.http.send(request).await {
            Ok((data, _)) => Ok(data),
            Err(e) => {
                if e.status() == Some(401) {
                    self.mark_rejected(&access).await;
                }
                Err(e)
            }
        }
    }

    pub(crate) async fn api_write<T: DeserializeOwned>(
        &self,
        method: Method,
        path: &[&str],
        key: &IdempotencyKey,
        body: &impl Serialize,
    ) -> Result<T, Error> {
        self.api_command(method, path, &[], Some(key), Some(body))
            .await
    }

    pub(crate) async fn api_write_bodyless<T: DeserializeOwned>(
        &self,
        method: Method,
        path: &[&str],
        key: &IdempotencyKey,
    ) -> Result<T, Error> {
        self.api_command(method, path, &[], Some(key), None::<&()>)
            .await
    }
}

pub(crate) fn checked<T>(
    receipt: T,
    matches: impl FnOnce(&T) -> bool,
    what: &'static str,
) -> Result<T, Error> {
    if matches(&receipt) {
        Ok(receipt)
    } else {
        Err(Error::Protocol(what))
    }
}
