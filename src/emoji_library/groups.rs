use super::{EmojiLibrary, GroupId, LibraryListing, LibraryPage, validate_name};
use crate::{Error, IdempotencyKey};
use reqwest::Method;
use serde::{Deserialize, Serialize};

#[derive(Clone, Copy, Debug, PartialEq, Eq, Deserialize)]
#[serde(try_from = "i32")]
pub enum GroupKind {
    Custom,
    All,
}
impl TryFrom<i32> for GroupKind {
    type Error = &'static str;
    fn try_from(value: i32) -> Result<Self, Self::Error> {
        match value {
            0 => Ok(Self::Custom),
            1 => Ok(Self::All),
            _ => Err("unknown emoji group type"),
        }
    }
}

#[derive(Clone, Debug, Deserialize)]
pub struct EmojiGroup {
    pub id: GroupId,
    pub name: String,
    pub sort: i32,
    #[serde(rename = "type")]
    pub kind: GroupKind,
}

#[derive(Clone, Serialize)]
pub struct GroupSettings {
    pub name: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub sort: Option<i32>,
}

#[derive(Clone, Copy, Debug)]
pub enum DeleteGroupConfirmation {
    DeleteGroupAndMemberships,
}

#[derive(Clone, Debug, Deserialize)]
pub struct DeletedGroup {
    pub id: GroupId,
    pub deleted: bool,
}

impl EmojiLibrary<'_> {
    pub async fn groups(&self, page: LibraryPage) -> Result<LibraryListing<EmojiGroup>, Error> {
        self.read(&["me", "settings", "emoji-groups"], &page.query())
            .await
    }
    pub async fn create_group(
        &self,
        settings: &GroupSettings,
        key: &IdempotencyKey,
    ) -> Result<EmojiGroup, Error> {
        validate_name(&settings.name, false)?;
        let group: EmojiGroup = self
            .change(
                Method::POST,
                &["me", "settings", "emoji-groups"],
                key,
                Some(settings),
            )
            .await?;
        if group.kind != GroupKind::Custom {
            return Err(Error::Protocol("expected created custom emoji group"));
        }
        Ok(group)
    }
    pub async fn update_group(
        &self,
        id: &GroupId,
        settings: &GroupSettings,
        key: &IdempotencyKey,
    ) -> Result<EmojiGroup, Error> {
        validate_name(&settings.name, false)?;
        let group: EmojiGroup = self
            .change(
                Method::PUT,
                &["me", "settings", "emoji-groups", id.as_str()],
                key,
                Some(settings),
            )
            .await?;
        if group.id != *id || group.kind != GroupKind::Custom {
            return Err(Error::Protocol("invalid updated emoji group"));
        }
        Ok(group)
    }
    pub async fn delete_group(
        &self,
        id: &GroupId,
        _: DeleteGroupConfirmation,
        key: &IdempotencyKey,
    ) -> Result<DeletedGroup, Error> {
        let receipt: DeletedGroup = self
            .change(
                Method::DELETE,
                &["me", "settings", "emoji-groups", id.as_str()],
                key,
                None::<&()>,
            )
            .await?;
        if receipt.id != *id || !receipt.deleted {
            return Err(Error::Protocol("emoji group deletion not confirmed"));
        }
        Ok(receipt)
    }
}
