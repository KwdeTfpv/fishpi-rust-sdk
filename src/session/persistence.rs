use super::website::WebsiteSessionStore;
use crate::Error;
use std::sync::Arc;

pub trait DelegatedSessionStore: Send + Sync {
    fn load(&self) -> Result<Option<Vec<u8>>, Error>;
    fn compare_exchange(
        &self,
        expected: Option<&[u8]>,
        replacement: Option<&[u8]>,
    ) -> Result<bool, Error>;
}

#[derive(Clone)]
pub(super) enum Slot {
    Website(Arc<dyn WebsiteSessionStore>),
    Delegated(Arc<dyn DelegatedSessionStore>),
}

impl Slot {
    pub(super) fn exchange(
        slot: Option<&Self>,
        expected: Option<&[u8]>,
        replacement: Option<&[u8]>,
    ) -> Result<(), Error> {
        let ok = match slot {
            None => true,
            Some(Self::Website(s)) => s.compare_exchange(expected, replacement)?,
            Some(Self::Delegated(s)) => s.compare_exchange(expected, replacement)?,
        };
        if ok {
            Ok(())
        } else {
            Err(Error::CredentialStore("session slot changed"))
        }
    }
}
