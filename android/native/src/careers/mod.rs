mod changes;
mod public;

use crate::accounts::{NativeError, NativeResult};
use fishpi_sdk::{
    Pagination,
    professions::{PrimaryState, PrivacyPreset, ProfessionDefinition, ProfessionPage},
};
use jni::sys::jint;
use serde_json::{Value, json};

fn page(p: jint) -> NativeResult<ProfessionPage> {
    Ok(ProfessionPage::new(
        p.try_into().map_err(|_| NativeError::invalid("页码无效"))?,
        30,
    )?)
}
fn listing(rows: Vec<Value>, p: Pagination, requested: jint) -> NativeResult<Value> {
    if p.p != requested as u64 || (rows.is_empty() && p.p < p.page_count) {
        return Err(NativeError::protocol("职业列表分页不一致"));
    }
    Ok(json!({"rows": rows, "page": p.p, "more": p.p < p.page_count}))
}
fn definition(d: &ProfessionDefinition) -> Value {
    json!({"id":d.profession_id,"name":d.display_name,"shortName":d.short_name,"description":d.description,"icon":d.icon_url.as_deref().unwrap_or_default()})
}
fn primary_state(s: PrimaryState) -> &'static str {
    match s {
        PrimaryState::None => "NONE",
        PrimaryState::Active => "ACTIVE",
        PrimaryState::Retired => "RETIRED",
        PrimaryState::Deleted => "DELETED",
    }
}
fn preset(p: PrivacyPreset) -> &'static str {
    match p {
        PrivacyPreset::AllPublic => "ALL_PUBLIC",
        PrivacyPreset::LevelOnly => "LEVEL_ONLY",
        PrivacyPreset::PrimaryOnly => "PRIMARY_ONLY",
        PrivacyPreset::SelfOnly => "SELF_ONLY",
        PrivacyPreset::FullyHidden => "FULLY_HIDDEN",
        PrivacyPreset::Custom => "CUSTOM",
    }
}

call_session!(Java_dev_fishpi_mobile_data_CareerNative_catalog, _e, owner, s, p: int => {
    let r = s.profession_catalog().list(page(p)?).await?;
    listing(r.list.iter().map(definition).collect(), r.pagination, p)
});
call_session!(Java_dev_fishpi_mobile_data_CareerNative_overview, _e, owner, s, p: int => {
    let r = s.professions().overview(page(p)?).await?;
    let rows=r.list.iter().map(|v| {let d=&v.progress;json!({"id":d.definition.profession_id,"name":d.definition.display_name,"shortName":d.definition.short_name,"description":d.definition.description,"icon":d.definition.icon_url.as_deref().unwrap_or_default(),"level":d.level_name,"xp":d.total_experience,"state":format!("{:?}",d.state)})}).collect();
    let mut out = listing(rows, r.pagination, p)?;
    out["primary"] = json!(r.state.primary_profession_id);
    out["primaryState"] = json!(primary_state(r.state.primary_profession_state));
    out["onboarding"] = json!(r.state.onboarding_state);
    out["preset"] = json!(preset(r.state.privacy.privacy_preset));
    out["visibility"] = json!(r.state.privacy.module_visibility);
    Ok(out)
});
call_session!(Java_dev_fishpi_mobile_data_CareerNative_detail, e, owner, s, id: str => {
    let r = s.professions().detail(&id).await?;
    let d = r.profession;
    if d.definition.profession_id != id {
        return Err(NativeError::protocol("职业编号不一致"));
    }
    Ok(
        json!({"name":d.definition.display_name,"level":d.level_name,"xp":d.total_experience,"levels":r.levels.into_iter().map(|v|json!({"code":v.level_code,"label":v.display_name,"required":v.required_experience,"description":v.description,"achievement":v.achievement_description,"top":v.top_level})).collect::<Vec<_>>(),"contributions":r.contributions.into_iter().map(|v|json!({"action":v.action_code,"xp":v.experience_sum,"count":v.event_count})).collect::<Vec<_>>() }),
    )
});
call_session!(Java_dev_fishpi_mobile_data_CareerNative_records, e, owner, s, id: str, p: int => {
    let r = s.professions().recent_records(&id, page(p)?).await?;
    listing(r.list.into_iter().map(|v|json!({"action":v.action_code,"delta":v.experience_delta,"at":v.occurred_at,"before":v.before_level_code,"after":v.after_level_code,"beforeXp":v.before_experience,"afterXp":v.after_experience})).collect(),r.pagination,p)
});
call_session!(Java_dev_fishpi_mobile_data_CareerNative_ranking, e, owner, s, id: str, p: int => {
    let r = s.professions().ranking(&id, page(p)?).await?;
    listing(r.list.into_iter().map(|v|json!({"rank":v.rank,"username":v.user_name,"nickname":v.user_nickname,"avatar":v.user_avatar_url,"profession":v.profession_name,"professionCode":v.profession_code,"level":v.level_name,"xp":v.total_experience})).collect(),r.pagination,p)
});
call_session!(Java_dev_fishpi_mobile_data_CareerNative_guide, e, owner, s, id: str => {
    let g = s.professions().growth_guide(&id).await?;
    if g.profession_id != id {
        return Err(NativeError::protocol("职业编号不一致"));
    }
    Ok(
        json!({"triggers":g.triggers.into_iter().map(|t|t.trigger_type).collect::<Vec<_>>(),"rewards":g.rewards.into_iter().map(|r| match r{fishpi_sdk::professions::LevelReward::Point{amount}=>json!({"points":amount}),fishpi_sdk::professions::LevelReward::Medal=>json!({"medal":true})}).collect::<Vec<_>>() }),
    )
});
