use super::MyAppearance;
use crate::{Error, IdempotencyKey};
use reqwest::Method;
use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EffectiveChatAppearance {
    pub bubble_id: String,
    pub frame_id: String,
    pub red_packet_skin_id: Option<String>,
    pub version: i64,
}

impl EffectiveChatAppearance {
    pub fn known_bubble<'a>(&self, supported_version: i64, local_ids: &'a [&'a str]) -> &'a str {
        self.known_id(supported_version, local_ids, &self.bubble_id)
            .unwrap_or("classic")
    }
    pub fn known_frame<'a>(&self, supported_version: i64, local_ids: &'a [&'a str]) -> &'a str {
        self.known_id(supported_version, local_ids, &self.frame_id)
            .unwrap_or("none")
    }
    pub fn known_red_packet_skin(&self, supported_version: i64) -> RedPacketSkin {
        if self.version != supported_version {
            return RedPacketSkin::Classic;
        }
        match self.red_packet_skin_id.as_deref() {
            Some("pet-momota") => RedPacketSkin::PetMomota,
            Some("pet-hexiaotun") => RedPacketSkin::PetHexiaotun,
            Some("pet-yubingmiao") => RedPacketSkin::PetYubingmiao,
            Some("sakura-letter") => RedPacketSkin::SakuraLetter,
            Some("sakura-moon") => RedPacketSkin::SakuraMoon,
            _ => RedPacketSkin::Classic,
        }
    }
    fn known_id<'a>(
        &self,
        supported_version: i64,
        local_ids: &'a [&'a str],
        id: &str,
    ) -> Option<&'a str> {
        if self.version != supported_version {
            return None;
        }
        local_ids.iter().copied().find(|&local| local == id)
    }
}

#[derive(Debug, Clone, Deserialize)]
#[serde(transparent)]
pub struct ChatAppearanceReceipt(pub EffectiveChatAppearance);

#[derive(Clone, Copy, Debug, Serialize, PartialEq, Eq)]
#[serde(rename_all = "kebab-case")]
pub enum RedPacketSkin {
    Classic,
    PetMomota,
    PetHexiaotun,
    PetYubingmiao,
    SakuraLetter,
    SakuraMoon,
}

#[derive(Debug, Clone, Serialize)]
#[serde(untagged)]
pub enum ChatAppearanceChange {
    #[serde(rename_all = "camelCase")]
    BubbleAndFrame {
        bubble_id: String,
        frame_id: String,
        #[serde(skip_serializing_if = "Option::is_none")]
        red_packet_skin_id: Option<RedPacketSkin>,
    },
    #[serde(rename_all = "camelCase")]
    RedPacketOnly { red_packet_skin_id: RedPacketSkin },
}

impl MyAppearance<'_> {
    pub async fn effective_chat(&self) -> Result<EffectiveChatAppearance, Error> {
        self.website()?;
        self.0.api_get(&["me", "chat-appearance"], &[]).await
    }
    pub async fn set_chat(
        &self,
        key: &IdempotencyKey,
        change: &ChatAppearanceChange,
    ) -> Result<ChatAppearanceReceipt, Error> {
        self.website()?;
        if let ChatAppearanceChange::BubbleAndFrame {
            bubble_id,
            frame_id,
            ..
        } = change
            && (bubble_id.trim().is_empty() || frame_id.trim().is_empty())
        {
            return Err(Error::InvalidInput("bubble and frame IDs must be nonempty"));
        }
        self.0
            .api_write(Method::PUT, &["me", "chat-appearance"], key, change)
            .await
    }
}
