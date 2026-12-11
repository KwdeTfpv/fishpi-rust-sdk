use super::{Community, PageRequest, PublicAuthor};
use crate::{Error, Pagination};
use serde::{Deserialize, de::DeserializeOwned};
use std::num::NonZeroU64;

#[derive(Clone, Copy, Debug)]
pub enum Board {
    Links,
    Balance,
    Consumption,
    Checkin,
    Online,
    Adr,
    Mofish,
    SmallMofish,
    LifeRestart,
    Evolve(Evolution),
    Emoji,
    Xiaoice(CultivationScore),
    Invitations,
    Donations,
    PerfectArticles,
    Pets,
}
#[derive(Clone, Copy, Debug, Default)]
pub enum Evolution {
    #[default]
    Achievement,
    Knowledge,
    Resets,
    Days,
}
#[derive(Clone, Copy, Debug, Default)]
pub enum CultivationScore {
    #[default]
    Experience,
    Deaths,
    Expeditions,
    Breaths,
}
impl Board {
    fn name(self) -> (&'static str, &'static str) {
        match self {
            Self::Links => ("links", ""),
            Self::Balance => ("balance", ""),
            Self::Consumption => ("consumption", ""),
            Self::Checkin => ("checkin", ""),
            Self::Online => ("online", ""),
            Self::Adr => ("adr", ""),
            Self::Mofish => ("mofish", ""),
            Self::SmallMofish => ("smallmofish", ""),
            Self::LifeRestart => ("lifeRestart", ""),
            Self::Evolve(k) => (
                "evolve",
                match k {
                    Evolution::Achievement => "achievement",
                    Evolution::Knowledge => "know",
                    Evolution::Resets => "reset",
                    Evolution::Days => "days",
                },
            ),
            Self::Emoji => ("emoji", ""),
            Self::Xiaoice(k) => (
                "xiaoice",
                match k {
                    CultivationScore::Experience => "0",
                    CultivationScore::Deaths => "1",
                    CultivationScore::Expeditions => "2",
                    CultivationScore::Breaths => "3",
                },
            ),
            Self::Invitations => ("invite", ""),
            Self::Donations => ("donate", ""),
            Self::PerfectArticles => ("perfect", ""),
            Self::Pets => ("pets", ""),
        }
    }
}
#[derive(Clone, Debug, Deserialize)]
pub struct RankedLink {
    pub id: String,
    pub title: String,
    pub url: String,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RankedPet {
    pub id: String,
    pub name: String,
    pub species_id: String,
    pub level: u64,
    pub experience: u64,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EvolveMetrics {
    pub achievement: i64,
    pub know: i64,
    pub reset: i64,
    pub days: i64,
    pub current_know: i64,
    pub current_days: i64,
}
#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Patronage {
    pub amount: f64,
    pub supported_days: f64,
}
#[derive(Clone, Debug)]
pub enum MemberScore {
    Points(i64),
    CheckinDays(u64),
    OnlineMinutes(u64),
    Restarts {
        times: u64,
        achievement: u64,
    },
    Evolve(EvolveMetrics),
    Experience {
        exp: i64,
        ancestry: String,
        gongfa: String,
    },
    Deaths(u64),
    Expeditions(u64),
    Breaths(u64),
    Invites(u64),
    Donations {
        amount: f64,
        count: u64,
    },
    PerfectArticles(u64),
}
#[derive(Clone, Debug)]
pub enum RankedEntry {
    Link {
        link: RankedLink,
        click_count: u64,
    },
    Member {
        user: PublicAuthor,
        metrics: MemberScore,
    },
    Pet {
        owner: PublicAuthor,
        pet: RankedPet,
        level: u64,
        experience: u64,
    },
}
#[derive(Clone, Debug)]
pub struct Standing {
    pub rank: NonZeroU64,
    pub score: serde_json::Number,
    pub entry: RankedEntry,
}
#[derive(Clone, Debug)]
pub struct Standings {
    pub board: Board,
    pub list: Vec<Standing>,
    pub pagination: Pagination,
    pub donation_summary: Option<Patronage>,
}
#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct Page {
    #[serde(rename = "type")]
    kind: String,
    sub_type: String,
    list: Vec<Row>,
    pagination: Pagination,
    summary: Option<Patronage>,
}
#[derive(Deserialize)]
struct Row {
    rank: NonZeroU64,
    score: serde_json::Number,
    user: Option<PublicAuthor>,
    link: Option<RankedLink>,
    pet: Option<RankedPet>,
    metrics: serde_json::Value,
}
fn metrics<T: DeserializeOwned>(v: serde_json::Value) -> Result<T, Error> {
    serde_json::from_value(v).map_err(|_| Error::Protocol("invalid ranking metrics for this board"))
}
fn field<T: DeserializeOwned>(v: &serde_json::Value, key: &str) -> Result<T, Error> {
    v.get(key)
        .cloned()
        .map(metrics)
        .transpose()?
        .ok_or(Error::Protocol("missing ranking metric"))
}
impl Row {
    fn decode(self, board: Board) -> Result<Standing, Error> {
        let invalid = || Error::Protocol("invalid ranking participant");
        let v = self.metrics;
        let entry = match board {
            Board::Links if self.user.is_none() && self.pet.is_none() => RankedEntry::Link {
                link: self.link.ok_or_else(invalid)?,
                click_count: field(&v, "clickCount")?,
            },
            Board::Pets if self.link.is_none() => RankedEntry::Pet {
                owner: self.user.ok_or_else(invalid)?,
                pet: self.pet.ok_or_else(invalid)?,
                level: field(&v, "level")?,
                experience: field(&v, "experience")?,
            },
            b if self.link.is_none() && self.pet.is_none() => RankedEntry::Member {
                user: self.user.ok_or_else(invalid)?,
                metrics: match b {
                    Board::Balance
                    | Board::Consumption
                    | Board::Adr
                    | Board::Mofish
                    | Board::SmallMofish
                    | Board::Emoji => MemberScore::Points(field(&v, "points")?),
                    Board::Checkin => MemberScore::CheckinDays(field(&v, "streak")?),
                    Board::Online => MemberScore::OnlineMinutes(field(&v, "minutes")?),
                    Board::LifeRestart => MemberScore::Restarts {
                        times: field(&v, "times")?,
                        achievement: field(&v, "achievement")?,
                    },
                    Board::Evolve(_) => MemberScore::Evolve(metrics(v)?),
                    Board::Xiaoice(k) => match k {
                        CultivationScore::Experience => MemberScore::Experience {
                            exp: field(&v, "exp")?,
                            ancestry: field(&v, "ancestry")?,
                            gongfa: field(&v, "gongfa")?,
                        },
                        CultivationScore::Deaths => MemberScore::Deaths(field(&v, "dieTimes")?),
                        CultivationScore::Expeditions => {
                            MemberScore::Expeditions(field(&v, "allExTimes")?)
                        }
                        CultivationScore::Breaths => MemberScore::Breaths(field(&v, "allBsTimes")?),
                    },
                    Board::Invitations => MemberScore::Invites(field(&v, "count")?),
                    Board::Donations => MemberScore::Donations {
                        amount: field(&v, "amount")?,
                        count: field(&v, "count")?,
                    },
                    Board::PerfectArticles => MemberScore::PerfectArticles(field(&v, "count")?),
                    _ => return Err(invalid()),
                },
            },
            _ => return Err(invalid()),
        };
        Ok(Standing {
            entry,
            rank: self.rank,
            score: self.score,
        })
    }
}
impl Community<'_> {
    pub async fn rankings(&self, board: Board, page: PageRequest) -> Result<Standings, Error> {
        let (kind, sub) = board.name();
        let mut q = page.query();
        if !sub.is_empty() {
            q.push(("subType", sub.into()));
        }
        let data: Page = self.0.get(&["rankings", kind], &q).await?;
        if data.kind != kind
            || data.sub_type != sub
            || matches!(board, Board::Donations) != data.summary.is_some()
            || matches!(board, Board::Donations) && data.pagination.total > 10
        {
            return Err(Error::Protocol("invalid leaderboard snapshot"));
        }
        Ok(Standings {
            board,
            list: data
                .list
                .into_iter()
                .map(|row| row.decode(board))
                .collect::<Result<_, _>>()?,
            pagination: data.pagination,
            donation_summary: data.summary,
        })
    }
}
