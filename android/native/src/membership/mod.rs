use crate::accounts::{NativeError, NativeResult, text};
use crate::points::{bag_json, ledger_listing, page};
use fishpi_sdk::{
    IdempotencyKey, Session,
    community::PageRequest,
    membership::{
        Benefits, DisplayConfig, MembershipExpiration, MembershipLevel, MembershipStatus,
    },
};
use jni::sys::jint;
use serde_json::{Value, json};

const LEVEL_PAGE_SIZE: u8 = 50;
const LEVEL_PAGE_LIMIT: u32 = 20;

fn coupon_value(raw: &str) -> Option<&str> {
    let trimmed = raw.trim();
    (!trimmed.is_empty()).then_some(trimmed)
}

fn flag(value: jint) -> NativeResult<Option<bool>> {
    match value {
        -1 => Ok(None),
        0 => Ok(Some(false)),
        1 => Ok(Some(true)),
        _ => Err(NativeError::invalid("昵称样式参数无效")),
    }
}

fn benefits_json(benefits: &Benefits) -> Value {
    json!({
        "bold": benefits.bold,
        "underline": benefits.underline,
        "color": benefits.color,
        "autoCheckin": benefits.auto_checkin,
        "checkinCard": benefits.checkin_card,
        "metal": benefits.metal,
        "jointVip": benefits.joint_vip,
    })
}

fn level_json(level: &MembershipLevel) -> Value {
    json!({
        "id": level.id,
        "code": level.code,
        "name": level.name,
        "price": level.price,
        "durationType": level.duration_type,
        "durationValue": level.duration_value,
        "benefits": benefits_json(&level.benefits),
    })
}

fn status_json(status: &MembershipStatus) -> Value {
    match status {
        MembershipStatus::Inactive => json!({
            "active": false,
            "levelCode": "",
            "expiresAt": 0,
            "permanent": false,
            "config": benefits_json(&Benefits::default()),
        }),
        MembershipStatus::Active {
            level_code,
            expiration,
            config,
        } => {
            let (expires_at, permanent) = match expiration {
                MembershipExpiration::Permanent => (0u64, true),
                MembershipExpiration::AtMillis(value) => (value.get(), false),
            };
            json!({
                "active": true,
                "levelCode": level_code,
                "expiresAt": expires_at,
                "permanent": permanent,
                "config": benefits_json(config),
            })
        }
    }
}

fn result_json(result: Result<Value, Value>) -> Value {
    match result {
        Ok(data) => json!({"ok": true, "data": data}),
        Err(error) => json!({"ok": false, "error": error}),
    }
}

async fn all_levels(session: &Session) -> NativeResult<Vec<MembershipLevel>> {
    let mut levels = Vec::new();
    let mut current = 1u32;
    loop {
        let result = session
            .membership()
            .levels(PageRequest::new(current, LEVEL_PAGE_SIZE)?)
            .await?;
        let count = result.pagination.page_count;
        levels.extend(result.list);
        if current as u64 >= count || current >= LEVEL_PAGE_LIMIT {
            break;
        }
        current += 1;
    }
    Ok(levels)
}

fn missing_level() -> NativeError {
    NativeError::invalid("所选会员套餐已不可用，请刷新后重试")
}

async fn requested_level(session: &Session, id: &str) -> NativeResult<MembershipLevel> {
    all_levels(session)
        .await?
        .into_iter()
        .find(|level| level.id == id)
        .ok_or_else(missing_level)
}

call_session!(Java_dev_fishpi_mobile_data_MembershipNative_overview, _e, owner, s => {
    let levels = all_levels(&s).await?;
    let status = s.membership().current().await?;
    let history = ledger_listing(s.points().ledger(PageRequest::new(1, 20)?).await?, 1)?;
    let level = match &status {
        MembershipStatus::Active { level_code, .. } => levels
            .iter()
            .find(|level| &level.code == level_code)
            .map(level_json),
        MembershipStatus::Inactive => None,
    };
    Ok(json!({
        "membership": status_json(&status),
        "level": level,
        "levels": levels.iter().map(level_json).collect::<Vec<_>>(),
        "history": history,
    }))
});

call_session!(Java_dev_fishpi_mobile_data_MembershipNative_history, _e, owner, s, p: int => {
    let listing = s.points().ledger(page(p, 20)?).await?;
    ledger_listing(listing, p)
});

call_session!(Java_dev_fishpi_mobile_data_MembershipNative_quote, e, owner, s, level_id: str, coupon: str, key: jstr => {
    let key = IdempotencyKey::new(&text(e, &key)?)?;
    let level = requested_level(&s, &level_id).await?;
    drop(s.membership().prepare_activation(
        &level,
        coupon_value(&coupon),
        key,
    )?);
    let review = s
        .membership()
        .review_activation(PageRequest::new(1, 20)?)
        .await;
    let membership = review
        .membership
        .map(|status| status_json(&status))
        .map_err(|error| NativeError::from(error).json());
    let bag = review
        .bag
        .map(|bag| bag_json(&bag))
        .map_err(|error| NativeError::from(error).json());
    let ledger = match review.ledger {
        Ok(listing) => ledger_listing(listing, 1).map_err(|error| error.json()),
        Err(error) => Err(NativeError::from(error).json()),
    };
    Ok(json!({
        "level": level_json(&level),
        "costPoints": level.price,
        "membership": result_json(membership),
        "bag": result_json(bag),
        "ledger": result_json(ledger),
    }))
});

call_session!(Java_dev_fishpi_mobile_data_MembershipNative_confirm, e, owner, s, level_id: str, coupon: str, points: long, key: jstr => {
    let expected = u64::try_from(points)
        .map_err(|_| NativeError::invalid("套餐价格无效，请刷新后重试"))?;
    let key = IdempotencyKey::new(&text(e, &key)?)?;
    let level = requested_level(&s, &level_id).await?;
    if level.price != expected {
        return Ok(json!({
            "outcome": "quote_changed",
            "level": level_json(&level),
            "costPoints": level.price,
        }));
    }
    let pending = s
        .membership()
        .prepare_activation(&level, coupon_value(&coupon), key)?;
    match pending.confirm().await {
        Ok(receipt) => Ok(json!({
            "outcome": "confirmed",
            "receipt": {
                "id": receipt.id,
                "levelCode": receipt.level_code,
                "paidPoints": receipt.paid_points,
                "expiresAt": receipt.expires_at,
            },
        })),
        Err(error) => Ok(json!({
            "outcome": "purchase_error",
            "failure": NativeError::from(error).json(),
        })),
    }
});

call_session!(Java_dev_fishpi_mobile_data_MembershipNative_updateStyle, e, owner, s, bold: int, underline: int, color: str, key: jstr => {
    let patch = DisplayConfig {
        bold: flag(bold)?,
        underline: flag(underline)?,
        color: if color.is_empty() {
            None
        } else {
            Some(
                color
                    .parse()
                    .map_err(|_| NativeError::invalid("昵称颜色格式无效"))?,
            )
        },
    };
    let key = IdempotencyKey::new(&text(e, &key)?)?;
    let pending = s.membership().prepare_display_change(patch, key)?;
    let receipt = pending.apply().await?;
    let config = receipt.config;
    let color = match config.color {
        Some(display) => serde_json::to_value(display).unwrap_or(Value::Null),
        None => Value::Null,
    };
    Ok(json!({
        "bold": config.bold,
        "underline": config.underline,
        "color": color,
    }))
});
