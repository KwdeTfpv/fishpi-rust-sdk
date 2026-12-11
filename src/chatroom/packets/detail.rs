use super::{Gesture, RedPackets};
use crate::{Error, chatroom::MessageId, community::PublicAuthor};
use serde::{Deserialize, Deserializer};

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PacketCatalog {
    pub types: Vec<PacketType>,
    pub creation_supported: bool,
    pub claim_supported: bool,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PacketType {
    pub id: String,
    pub name: String,
    pub may_lose_points: bool,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum GameOutcome {
    Win,
    Lose,
    Tie,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ClaimResult {
    pub amount: i64,
    pub claimed_at: i64,
    pub gesture: Option<Gesture>,
    pub outcome: Option<GameOutcome>,
    pub sender_refund_points: Option<u64>,
}
#[derive(Clone, Debug, Deserialize)]
pub struct ClaimEntry {
    pub user: PublicAuthor,
    #[serde(flatten)]
    pub result: ClaimResult,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PacketDetail {
    pub id: MessageId,
    #[serde(rename = "type")]
    pub kind: String,
    pub message: String,
    pub count: u64,
    pub got: u64,
    pub money: u64,
    pub red_packet_skin_id: Option<String>,
    pub principal_points: u64,
    pub pool_points: u64,
    pub tax_points: u64,
    pub created_at: i64,
    pub sender: PublicAuthor,
    pub claims: Vec<ClaimEntry>,
    pub current_user_claim: Option<ClaimResult>,
    pub sender_gesture: Option<Gesture>,
    pub recipient_ids: Option<Vec<String>>,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct HistoricalClaim {
    pub user: PublicAuthor,
    pub amount: i64,
    pub claimed_at: Option<i64>,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct HistoricalPacket {
    pub id: MessageId,
    #[serde(rename = "type")]
    pub kind: String,
    pub message: String,
    pub count: u64,
    pub got: u64,
    pub money: Option<u64>,
    pub sender: PublicAuthor,
    pub created_at: Option<i64>,
    pub claims: Vec<HistoricalClaim>,
    pub red_packet_skin_id: Option<String>,
}
#[derive(Clone, Debug)]
pub enum Packet {
    Current(PacketDetail),
    Historical(HistoricalPacket),
}
impl<'de> Deserialize<'de> for Packet {
    fn deserialize<D: Deserializer<'de>>(d: D) -> Result<Self, D::Error> {
        use serde::de::Error as _;
        let v = serde_json::Value::deserialize(d)?;
        match v.get("legacy") {
            Some(serde_json::Value::Bool(true)) => serde_json::from_value(v)
                .map(Self::Historical)
                .map_err(D::Error::custom),
            None | Some(serde_json::Value::Bool(false)) => serde_json::from_value(v)
                .map(Self::Current)
                .map_err(D::Error::custom),
            _ => Err(D::Error::custom("invalid packet generation")),
        }
    }
}
impl RedPackets<'_> {
    pub async fn types(&self) -> Result<PacketCatalog, Error> {
        self.0.api_get(&["chat", "red-packet-types"], &[]).await
    }
    pub async fn detail(&self, id: &MessageId) -> Result<Packet, Error> {
        self.0
            .api_get(&["chat", "red-packets", id.as_str()], &[])
            .await
    }
}
