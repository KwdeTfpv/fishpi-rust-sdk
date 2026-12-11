use crate::accounts::{NativeError, text};
use fishpi_sdk::{IdempotencyKey, points::PlatformDate};
use serde_json::json;

call_session!(Java_dev_fishpi_mobile_data_HomeFeedNative_checkin, _e, handle, s => {
    let c = s.points().checkin_status().await?;
    Ok(json!({"checkedIn": c.checked_in, "liveness": c.liveness, "threshold": c.threshold, "streak": c.streak}))
});

call_session!(Java_dev_fishpi_mobile_data_HomeFeedNative_yesterdayReward, _e, handle, s => {
    let r = s.points().yesterday_reward().await?;
    Ok(json!({"date": r.date.yyyymmdd(), "amount": r.amount, "claimed": r.claimed, "claimable": r.claimable}))
});

call_session!(Java_dev_fishpi_mobile_data_HomeFeedNative_claimReward, env, handle, s, date: int, key: jstr => {
    let key = IdempotencyKey::new(&text(env, &key)?)?;
    let date = PlatformDate::new(u32::try_from(date).map_err(|_| NativeError::invalid("奖励日期无效"))?)?;
    let receipt = s.points().prepare_reward_claim(Some(date), key).claim().await?;
    if receipt.date != date || !receipt.claimed { return Err(NativeError::protocol("无法确认奖励领取回执")); }
    Ok(json!({"date": receipt.date.yyyymmdd(), "amount": receipt.amount, "claimed": receipt.claimed}))
});
