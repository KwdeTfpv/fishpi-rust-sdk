use fishpi_sdk::member_pages::{ProfessionState, RewardKind, RewardStatus, VisibleProfession};
use serde_json::{Value, json};

fn visible(v: VisibleProfession) -> Value {
    let mut out = json!({"id":v.definition.profession_id,"name":v.definition.display_name,"shortName":v.definition.short_name,"description":v.definition.description,"icon":v.definition.icon_url.as_deref().unwrap_or_default()});
    match v.state {
        ProfessionState::Selected => (),
        ProfessionState::Active(l) | ProfessionState::Retired(l) => {
            out["level"] = json!(l.level_name);
            out["levelCode"] = json!(l.level_code);
            out["xp"] = json!(l.total_experience);
            if let Some(r) = l.rarity {
                out["rank"] = json!(r.rank);
            }
        }
    };
    out
}

call_session!(Java_dev_fishpi_mobile_data_CareerNative_publicProfile, e, owner, s, name: str => {
    let p = s.member_pages().professions(&name).await?;
    Ok(
        json!({"primary":p.primary_profession.map(visible),"professions":p.professions.map(|v|v.into_iter().map(visible).collect::<Vec<_>>()),
    "contributions":p.major_contributions.map(|v|v.into_iter().map(|c|json!({"id":c.stats.profession_id,"action":c.action_code,"xp":c.stats.experience_sum,"count":c.stats.event_count})).collect::<Vec<_>>()),
    "stats":p.contribution_stats.map(|v|v.into_iter().map(|c|json!({"id":c.profession_id,"xp":c.experience_sum,"count":c.event_count})).collect::<Vec<_>>()),
    "activity":p.activity_feed.map(|v|v.into_iter().map(|a|json!({"id":a.profession_id,"action":a.action_code,"source":a.source_description,"at":a.occurred_at,"delta":a.experience_delta})).collect::<Vec<_>>()),
    "history":p.level_history.map(|v|v.into_iter().map(|a|json!({"id":a.profession_id,"before":a.before_level_code,"after":a.after_level_code,"at":a.occurred_at})).collect::<Vec<_>>()),
    "rewards":p.rewards.map(|v|v.into_iter().map(|r|json!({"id":r.profession_id,"code":r.reward_code,"level":r.level_code,"type":match r.reward_type{RewardKind::Point=>"积分",RewardKind::Medal=>"勋章"},"status":match r.status{RewardStatus::Pending=>"待发放",RewardStatus::Granted=>"已发放",RewardStatus::Revoked=>"已撤销"},"at":r.granted_at})).collect::<Vec<_>>()),
    "ranking":p.ranking.map(|v|v.into_iter().map(|r|json!({"id":r.profession_id,"rank":r.ranking.rank,"total":r.ranking.total_users})).collect::<Vec<_>>())}),
    )
});
