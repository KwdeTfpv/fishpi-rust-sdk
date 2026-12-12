macro_rules! scoped {
    ($owner:ident, $name:ident, $acc:ident, self) => {
        impl $owner {
            pub fn $acc(&self) -> $name<'_> {
                $name(self)
            }
        }
    };
    ($owner:ident<'a>, $name:ident, $acc:ident, self) => {
        impl<'a> $owner<'a> {
            pub fn $acc(&self) -> $name<'_> {
                $name(self)
            }
        }
    };
    ($owner:ident<'a>, $name:ident, $acc:ident, self.0) => {
        impl<'a> $owner<'a> {
            pub fn $acc(&self) -> $name<'a> {
                $name(self.0)
            }
        }
    };
    ($owner:ident<'a>, $name:ident, $acc:ident, deref) => {
        impl<'a> $owner<'a> {
            pub fn $acc(&self) -> $name<'a> {
                $name(*self)
            }
        }
    };
    ($owner:ident<'a>, $name:ident, $acc:ident, session) => {
        impl<'a> $owner<'a> {
            pub fn $acc(&self) -> $name<'a> {
                $name(self.session)
            }
        }
    };
    ($owner:ident, $name:ident, $acc:ident, guest) => {
        impl $owner {
            pub fn $acc(&self) -> $name<'_> {
                $name(Reader::Guest(self))
            }
        }
    };
}

pub mod account_settings;
pub mod admin;
pub mod app_login;
pub mod appearance;
mod auth;
pub mod captcha;
pub mod authored_articles;
pub mod breezemoons;
pub mod chatroom;
pub mod client_downloads;
pub mod columns;
pub mod commenting;
pub mod community;
pub mod content_actions;
pub mod conversations;
pub mod drafts;
pub mod editor;
pub mod emoji_library;
pub mod enrollment;
mod error;
pub mod exports;
pub mod game_directory;
mod idempotency;
pub mod identity_review;
pub mod medals;
pub mod member_pages;
pub mod membership;
pub mod milestones;
pub mod notifications;
pub mod oauth;
pub mod points;
pub mod preferences;
pub mod professions;
pub mod profile;
mod proof;
pub mod reactions;
pub mod reading;
pub mod realtime;
pub mod relationships;
pub mod repeater;
pub mod reporting;
mod resource;
pub mod security;
mod session;
mod transport;
pub mod uploads;
mod validation;

pub use auth::{LoginOutcome, PasswordLogin};
pub use captcha::{CaptchaFuture, CaptchaHandler, CaptchaSolution};
pub use error::Error;
pub use idempotency::IdempotencyKey;
pub use resource::Pagination;
pub use session::{DelegatedSessionStore, Session, WebsiteBinding, WebsiteCookie, WebsiteSessionStore};

use std::sync::Arc;
use transport::Transport;

#[derive(Clone)]
pub struct FishPi {
    http: Transport,
}

impl FishPi {
    pub fn new() -> Result<Self, Error> {
        Self::with_origin("https://fishpi.cn")
    }

    pub fn with_origin(origin: &str) -> Result<Self, Error> {
        Ok(Self {
            http: Transport::new(origin)?,
        })
    }

    pub fn set_captcha_handler(&self, handler: Arc<dyn CaptchaHandler>) -> Result<(), Error> {
        self.http.install_captcha(handler)
    }
}
