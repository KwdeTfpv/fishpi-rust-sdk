mod article;
mod comment;
mod payment;
mod vote;

pub use article::*;
pub use comment::*;
pub use payment::PendingPayment;
pub use vote::*;

use crate::Session;
use serde::{Deserialize, Deserializer};

pub struct ContentActions<'a>(&'a Session);

scoped!(Session, ContentActions, content_actions, self);

#[derive(Debug, Clone)]
pub enum CurrentInteraction<T> {
    NotReported,
    NotVisible,
    Visible(T),
}

impl<T> Default for CurrentInteraction<T> {
    fn default() -> Self {
        Self::NotReported
    }
}

impl<'de, T: Deserialize<'de>> Deserialize<'de> for CurrentInteraction<T> {
    fn deserialize<D: Deserializer<'de>>(d: D) -> Result<Self, D::Error> {
        Ok(match Option::<T>::deserialize(d)? {
            Some(state) => Self::Visible(state),
            None => Self::NotVisible,
        })
    }
}
