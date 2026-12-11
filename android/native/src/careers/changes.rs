use crate::accounts::{NativeError, text};
use fishpi_sdk::{
    IdempotencyKey,
    professions::{ModuleVisibility, OnboardingState, PrivacyChoice},
};
use serde_json::json;

call_session!(Java_dev_fishpi_mobile_data_CareerNative_primary, e, owner, s, id: str, key: jstr => {
    let key = IdempotencyKey::new(&text(e, &key)?)?;
    let r = s.professions().select_primary(&id, &key).await?;
    if r.primary_profession_id != id || r.onboarding_state != OnboardingState::Selected {
        return Err(NativeError::protocol("主职业回执不一致"));
    }
    Ok(json!({"primary":r.primary_profession_id}))
});
call_session!(Java_dev_fishpi_mobile_data_CareerNative_skip, e, owner, s, key: jstr => {
    let key = IdempotencyKey::new(&text(e, &key)?)?;
    let r = s.professions().skip_onboarding(&key).await?;
    if r.onboarding_state != OnboardingState::Skipped {
        return Err(NativeError::protocol("暂缓引导回执不一致"));
    }
    Ok(json!({"onboarding":r.onboarding_state}))
});
call_session!(Java_dev_fishpi_mobile_data_CareerNative_privacy, e, owner, s, name: str, modules: jstr, key: jstr => {
    let key = IdempotencyKey::new(&text(e, &key)?)?;
    let v = match name.as_str() {
        "ALL_PUBLIC" => PrivacyChoice::AllPublic,
        "LEVEL_ONLY" => PrivacyChoice::LevelOnly,
        "PRIMARY_ONLY" => PrivacyChoice::PrimaryOnly,
        "SELF_ONLY" => PrivacyChoice::SelfOnly,
        "FULLY_HIDDEN" => PrivacyChoice::FullyHidden,
        "CUSTOM" => PrivacyChoice::Custom(
            serde_json::from_str::<ModuleVisibility>(&text(e, &modules)?)
                .map_err(|_| NativeError::invalid("请为每一项选择可见范围"))?,
        ),
        _ => return Err(NativeError::invalid("未知隐私预设")),
    };
    let r = s.professions().replace_privacy(v, &key).await?;
    if super::preset(r.privacy_preset) != name
        || matches!(v,PrivacyChoice::Custom(m) if m!=r.module_visibility)
    {
        return Err(NativeError::protocol("隐私设置回执不一致"));
    }
    Ok(json!({"preset":name,"visibility":r.module_visibility}))
});
