use crate::reactions::ReactionState;
use serde::Deserialize;

#[derive(Clone, Copy, Debug, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum Vote {
    Up,
    Down,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ArticleVote {
    pub id: String,
    pub vote: Option<Vote>,
    pub up_count: u64,
    pub down_count: u64,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ArticleThanks {
    pub id: String,
    pub thanked: bool,
    pub thank_count: u64,
    pub thank_point: u64,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct FollowState {
    pub target_id: String,
    pub following: bool,
}

#[derive(Clone, Debug, Deserialize)]
pub struct ArticleInteractions {
    pub vote: Option<ArticleVote>,
    pub thanks: Option<ArticleThanks>,
    pub collection: Option<FollowState>,
    pub subscription: Option<FollowState>,
    pub reactions: Option<ReactionState>,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CommentVote {
    pub vote: Option<Vote>,
    pub up_count: u64,
    pub down_count: u64,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CommentThanks {
    pub thanked: Option<bool>,
    pub thank_count: u64,
    pub thank_point: Option<u64>,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CommentReactions {
    pub current_user_reaction: Option<String>,
    pub summary: Vec<CommentReaction>,
}

#[derive(Clone, Debug, Deserialize)]
pub struct CommentReaction {
    pub value: String,
    pub emoji: String,
    pub count: u64,
    pub selected: Option<bool>,
}

#[derive(Clone, Debug, Deserialize)]
pub struct CommentInteractions {
    pub vote: CommentVote,
    pub thanks: CommentThanks,
    pub reactions: CommentReactions,
}
