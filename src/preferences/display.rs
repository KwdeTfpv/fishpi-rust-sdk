use super::{Preferences, partial_settings};
use crate::{Error, IdempotencyKey};
use serde::Deserialize;
use crate::validation::chars_within;

macro_rules! view_mode {
    ($name:ident, $zero:ident, $one:ident) => {
        #[derive(Debug, Copy, Clone, PartialEq, Eq, serde::Serialize, serde::Deserialize)]
        #[serde(try_from = "u8", into = "u8")]
        pub enum $name {
            $zero,
            $one,
        }
        impl TryFrom<u8> for $name {
            type Error = &'static str;
            fn try_from(n: u8) -> Result<Self, Self::Error> {
                match n {
                    0 => Ok(Self::$zero),
                    1 => Ok(Self::$one),
                    _ => Err("invalid view mode"),
                }
            }
        }
        impl From<$name> for u8 {
            fn from(value: $name) -> Self {
                match value {
                    $name::$zero => 0,
                    $name::$one => 1,
                }
            }
        }
    };
}
pub(super) use view_mode;
view_mode!(CommentViewMode, Traditional, Realtime);
view_mode!(AvatarViewMode, Original, Static);
partial_settings!(
    DisplaySettings,
    DisplayChanges {
        comment_view_mode: CommentViewMode,
        avatar_view_mode: AvatarViewMode,
        skin: String,
        mobile_skin: String
    }
);

#[derive(Debug, PartialEq, Eq, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum SkinDevice {
    Pc,
    Mobile,
}
#[derive(Deserialize)]
pub struct Skin {
    pub id: String,
    pub device: SkinDevice,
    pub name: String,
    pub description: String,
    #[serde(rename = "previewURL")]
    pub preview_url: String,
    pub order: i64,
}
#[derive(Deserialize)]
pub struct SkinCatalog {
    pub list: Vec<Skin>,
}

impl Preferences<'_> {
    pub async fn display(&self) -> Result<DisplaySettings, Error> {
        self.read("display").await
    }
    pub async fn skins(&self) -> Result<SkinCatalog, Error> {
        self.read("skins").await
    }
    pub async fn update_display(
        &self,
        changes: &DisplayChanges,
        key: &IdempotencyKey,
    ) -> Result<DisplaySettings, Error> {
        changes.require_field()?;
        if [changes.skin.as_deref(), changes.mobile_skin.as_deref()]
            .into_iter()
            .flatten()
            .any(|s| s.is_empty() || !chars_within(s, 0..=32))
        {
            return Err(Error::InvalidInput(
                "expected a skin ID of at most 32 characters",
            ));
        }
        self.save("display", changes, key).await
    }
}
