use super::{
    EmojiGroup, EmojiId, EmojiLibrary, GroupId, GroupKind, ItemId, LibraryListing, LibraryPage,
    validate_name,
};
use crate::{Error, IdempotencyKey};
use reqwest::{Method, Url};
use serde::{Deserialize, Serialize};
use crate::validation::{has_control_or_whitespace, utf16_within};

#[derive(Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EmojiItem {
    pub id: ItemId,
    pub emoji_id: EmojiId,
    pub name: String,
    pub sort: i32,
    pub url: String,
}

#[derive(Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AddedItem {
    pub group_id: GroupId,
    #[serde(flatten)]
    pub item: EmojiItem,
}

#[derive(Clone, Default, Serialize)]
pub struct ItemSettings {
    #[serde(skip_serializing_if = "Option::is_none")]
    pub name: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub sort: Option<i32>,
}
impl ItemSettings {
    fn validate(&self) -> Result<(), Error> {
        validate_name(self.name.as_deref().unwrap_or(""), true)
    }
}

#[derive(Serialize)]
#[serde(untagged)]
pub enum ImageSource<'a> {
    Url {
        url: &'a str,
    },
    Existing {
        #[serde(rename = "emojiId")]
        emoji_id: &'a EmojiId,
    },
}

#[derive(Serialize)]
struct Addition<'a> {
    #[serde(flatten)]
    source: ImageSource<'a>,
    #[serde(flatten)]
    settings: &'a ItemSettings,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum RemoveItemConfirmation {
    FromCustomGroupOnly,
    FromAllMyGroups,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DeletedItem {
    pub id: ItemId,
    pub group_id: GroupId,
    pub deleted: bool,
}

fn validate_url(raw: &str) -> Result<(), Error> {
    let invalid = || {
        Error::InvalidInput(
            "expected an HTTPS emoji URL without credentials or fragment (max 512 UTF-16 units)",
        )
    };
    let authority = raw
        .split_once("://")
        .filter(|(scheme, _)| scheme.eq_ignore_ascii_case("https"))
        .map(|(_, rest)| rest.split(['/', '?', '#']).next().unwrap_or_default())
        .ok_or_else(invalid)?;
    if !utf16_within(raw, 0..=512)
        || has_control_or_whitespace(raw)
        || raw.contains('\\')
        || authority.is_empty()
        || authority.contains('@')
    {
        return Err(invalid());
    }
    let url = Url::parse(raw).map_err(|_| invalid())?;
    if url.scheme() != "https" || url.host().is_none() || url.fragment().is_some() {
        return Err(invalid());
    }
    Ok(())
}

impl EmojiLibrary<'_> {
    pub async fn items(
        &self,
        group: &GroupId,
        page: LibraryPage,
    ) -> Result<LibraryListing<EmojiItem>, Error> {
        self.read(
            &["me", "settings", "emoji-groups", group.as_str(), "emojis"],
            &page.query(),
        )
        .await
    }
    pub async fn register_image(
        &self,
        url: &str,
        settings: &ItemSettings,
        key: &IdempotencyKey,
    ) -> Result<AddedItem, Error> {
        validate_url(url)?;
        settings.validate()?;
        self.change(
            Method::POST,
            &["me", "settings", "emojis"],
            key,
            Some(&Addition {
                source: ImageSource::Url { url },
                settings,
            }),
        )
        .await
    }
    pub async fn add_to_group(
        &self,
        group: &GroupId,
        source: ImageSource<'_>,
        settings: &ItemSettings,
        key: &IdempotencyKey,
    ) -> Result<AddedItem, Error> {
        if let ImageSource::Url { url } = &source {
            validate_url(url)?;
        }
        settings.validate()?;
        let receipt: AddedItem = self
            .change(
                Method::POST,
                &["me", "settings", "emoji-groups", group.as_str(), "emojis"],
                key,
                Some(&Addition { source, settings }),
            )
            .await?;
        if receipt.group_id != *group {
            return Err(Error::Protocol("unexpected emoji membership group"));
        }
        Ok(receipt)
    }
    pub async fn update_item(
        &self,
        group: &GroupId,
        item: &ItemId,
        settings: &ItemSettings,
        key: &IdempotencyKey,
    ) -> Result<AddedItem, Error> {
        settings.validate()?;
        let receipt: AddedItem = self
            .change(
                Method::PUT,
                &[
                    "me",
                    "settings",
                    "emoji-groups",
                    group.as_str(),
                    "emojis",
                    item.as_str(),
                ],
                key,
                Some(settings),
            )
            .await?;
        if receipt.group_id != *group || receipt.item.id != *item {
            return Err(Error::Protocol("unexpected updated emoji membership"));
        }
        Ok(receipt)
    }
    pub async fn remove_item(
        &self,
        group: &EmojiGroup,
        item: &ItemId,
        confirmation: RemoveItemConfirmation,
        key: &IdempotencyKey,
    ) -> Result<DeletedItem, Error> {
        if !matches!(
            (group.kind, confirmation),
            (
                GroupKind::Custom,
                RemoveItemConfirmation::FromCustomGroupOnly
            ) | (GroupKind::All, RemoveItemConfirmation::FromAllMyGroups)
        ) {
            return Err(Error::InvalidInput(
                "emoji removal confirmation does not match group type",
            ));
        }
        let receipt: DeletedItem = self
            .change(
                Method::DELETE,
                &[
                    "me",
                    "settings",
                    "emoji-groups",
                    group.id.as_str(),
                    "emojis",
                    item.as_str(),
                ],
                key,
                None::<&()>,
            )
            .await?;
        if receipt.group_id != group.id || receipt.id != *item || !receipt.deleted {
            return Err(Error::Protocol("emoji membership removal not confirmed"));
        }
        Ok(receipt)
    }
}
