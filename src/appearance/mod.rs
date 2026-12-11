mod chat;
mod settings;
mod shop;

pub use chat::*;
pub use settings::*;
pub use shop::*;

use crate::{Error, Session};

pub struct MyAppearance<'a>(&'a Session);

scoped!(Session, MyAppearance, appearance, self);

impl MyAppearance<'_> {
    fn website(&self) -> Result<(), Error> {
        if !self.0.is_website() {
            return Err(Error::InvalidInput(
                "website session required for this chat setting",
            ));
        }
        Ok(())
    }
}
