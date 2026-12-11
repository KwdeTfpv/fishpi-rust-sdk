use super::{MessageId, PetSnapshot};
use crate::reactions::ReactionState;
use serde::Deserialize;

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ChatMessage {
    pub id: MessageId,
    pub created_at: Option<i64>,
    #[serde(flatten)]
    pub body: MessageBody,
    pub content: Option<String>,
    pub content_html: Option<String>,
    pub author: Option<MessageAuthor>,
    pub client: Option<String>,
    pub pet_status: Option<PetSnapshot>,
    pub tail: Option<MessageTail>,
    pub appearance: Option<MessageAppearance>,
    pub medals: Option<Vec<MessageMedal>>,
    pub reactions: Option<ReactionState>,
    pub reactions_unavailable: Option<bool>,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(tag = "type", rename_all = "camelCase")]
pub enum MessageBody {
    Text,
    Music { card: MusicCard },
    Weather { card: WeatherCard },
    RedPacket { card: RedPacketCard },
    Unavailable,
}

#[derive(Clone, Debug, Deserialize)]
pub struct MusicCard {
    pub title: String,
    pub source: String,
    #[serde(rename = "coverURL")]
    pub cover_url: String,
    pub from: String,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct WeatherCard {
    pub date: String,
    pub weather_code: String,
    pub max: String,
    pub min: String,
    pub t: String,
    pub st: String,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RedPacketCard {
    #[serde(rename = "type")]
    pub kind: String,
    pub message: String,
    pub red_packet_skin_id: Option<String>,
    pub money: i64,
    pub count: u64,
    pub got: u64,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MessageAuthor {
    pub id: Option<String>,
    pub user_name: Option<String>,
    pub user_nickname: Option<String>,
    #[serde(rename = "userAvatarURL")]
    pub user_avatar_url: Option<String>,
}

#[derive(Clone, Debug, Deserialize)]
pub struct MessageTail {
    pub text: String,
}

#[derive(Clone, Debug, Deserialize)]
pub struct MessageMedal {
    pub id: Option<String>,
    pub name: String,
    #[serde(rename = "type")]
    pub kind: String,
    pub description: String,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MessageAppearance {
    pub bubble_id: Option<String>,
    pub frame_id: Option<String>,
    pub version: Option<i64>,
    pub bubble_revision: Option<i64>,
    pub bubble_style: Option<BubbleStyle>,
}

#[derive(Clone, Debug, Default, Deserialize, serde::Serialize)]
#[serde(rename_all = "camelCase")]
pub struct BubbleStyle {
    #[serde(skip_serializing_if = "Option::is_none")]
    pub light: Option<BubblePalette>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub dark: Option<BubblePalette>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub radius: Option<i64>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub border_width: Option<i64>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub shadow: Option<bool>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub motif: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub image: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub shape: Option<String>,
}

#[derive(Clone, Debug, Default, Deserialize, serde::Serialize)]
#[serde(rename_all = "camelCase")]
pub struct BubblePalette {
    #[serde(skip_serializing_if = "Option::is_none")]
    pub background: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub own_background: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub border: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub ink: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub text: Option<String>,
}
