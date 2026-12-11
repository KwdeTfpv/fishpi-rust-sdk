use crate::{Error, IdempotencyKey, Session};
use reqwest::Method;
use serde::{Serialize, de::DeserializeOwned};
use std::marker::PhantomData;

#[derive(Serialize)]
struct EmptyObject {}

#[must_use = "no points are spent until confirm is called"]
pub struct PendingPayment<'a, R> {
    session: &'a Session,
    path: [&'a str; 3],
    key: &'a IdempotencyKey,
    receipt: PhantomData<R>,
}

impl<'a, R: DeserializeOwned> PendingPayment<'a, R> {
    pub(super) fn new(session: &'a Session, path: [&'a str; 3], key: &'a IdempotencyKey) -> Self {
        Self {
            session,
            path,
            key,
            receipt: PhantomData,
        }
    }

    pub async fn confirm(self) -> Result<R, Error> {
        self.session
            .api_write(Method::POST, &self.path, self.key, &EmptyObject {})
            .await
    }
}
