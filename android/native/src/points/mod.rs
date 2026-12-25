use crate::accounts::{NativeError, NativeResult, text};
use fishpi_sdk::{
    IdempotencyKey, Session,
    community::{Listing, PageRequest},
    points::{Bag, CheckinCard, InvitationCode, InvitationStatus, LedgerEntry, PointDirection},
};
use jni::sys::{jint, jlong};
use serde_json::{Value, json};

const SCAN_PAGE_LIMIT: u32 = 5;
const SCAN_PAGE_SIZE: u8 = 50;

pub(crate) fn page(p: jint, size: u8) -> NativeResult<PageRequest> {
    Ok(PageRequest::new(
        p.try_into().map_err(|_| NativeError::invalid("页码无效"))?,
        size,
    )?)
}

pub(crate) fn bag_json(bag: &Bag) -> Value {
    json!({
        "list": bag.list.iter().map(|item| json!({"code": item.code, "count": item.count})).collect::<Vec<_>>(),
    })
}

fn ledger_entry(entry: &LedgerEntry) -> Value {
    let direction = match entry.summary.operation {
        PointDirection::Credit => "+",
        PointDirection::Debit => "-",
    };
    json!({
        "time": entry.summary.time,
        "amount": entry.summary.amount,
        "direction": direction,
        "balance": entry.summary.balance,
        "type": entry.summary.type_code,
        "displayType": entry.summary.display_type,
        "description": entry.description_html,
    })
}

pub(crate) fn ledger_listing(
    listing: Listing<LedgerEntry>,
    requested: jint,
) -> NativeResult<Value> {
    let rows: Vec<Value> = listing.list.iter().map(ledger_entry).collect();
    let pagination = listing.pagination;
    if pagination.p != requested as u64 || (rows.is_empty() && pagination.p < pagination.page_count)
    {
        return Err(NativeError::protocol("积分流水分页不一致"));
    }
    Ok(json!({
        "rows": rows,
        "page": pagination.p,
        "more": pagination.p < pagination.page_count,
    }))
}

async fn latest_balance(session: &Session) -> NativeResult<Option<i64>> {
    let listing = session
        .points()
        .ledger(PageRequest::new(1, 1)?)
        .await?;
    Ok(listing.list.first().map(|entry| entry.summary.balance))
}

async fn today_totals(session: &Session, start: jlong) -> NativeResult<(i64, i64)> {
    let mut credits = 0i64;
    let mut debits = 0i64;
    let mut current = 1u32;
    loop {
        let listing = session
            .points()
            .ledger(PageRequest::new(current, SCAN_PAGE_SIZE)?)
            .await?;
        let mut recent = false;
        for entry in &listing.list {
            if entry.summary.time >= start {
                recent = true;
                let value = entry.summary.amount.abs();
                match entry.summary.operation {
                    PointDirection::Credit => credits += value,
                    PointDirection::Debit => debits += value,
                }
            }
        }
        if !recent
            || listing.pagination.p >= listing.pagination.page_count
            || current >= SCAN_PAGE_LIMIT
        {
            break;
        }
        current += 1;
    }
    Ok((credits, debits))
}

fn invitation_status(status: InvitationStatus) -> &'static str {
    match status {
        InvitationStatus::Unused => "unused",
        InvitationStatus::Used => "used",
        InvitationStatus::Stopped => "stopped",
    }
}

call_session!(Java_dev_fishpi_mobile_data_PointsNative_overview, _e, owner, s, today_start: long => {
    let listing = s.points().ledger(PageRequest::new(1, 20)?).await?;
    let balance = listing.list.first().map(|entry| entry.summary.balance);
    let ledger = ledger_listing(listing, 1)?;
    let (today_credits, today_debits) = today_totals(&s, today_start).await?;
    let bag = s.points().bag().await?;
    Ok(json!({
        "balance": balance,
        "todayCredits": today_credits,
        "todayDebits": today_debits,
        "ledger": ledger,
        "bag": bag_json(&bag),
    }))
});

call_session!(Java_dev_fishpi_mobile_data_PointsNative_ledger, _e, owner, s, p: int => {
    let listing = s.points().ledger(page(p, 20)?).await?;
    ledger_listing(listing, p)
});

call_session!(Java_dev_fishpi_mobile_data_PointsNative_invitationStatus, e, owner, s, code: jstr => {
    let code = InvitationCode::new(&text(e, &code)?)?;
    let status = s.points().invitation_status(&code).await?;
    Ok(json!({"code": code.expose(), "status": invitation_status(status)}))
});

call_session!(Java_dev_fishpi_mobile_data_PointsNative_invitationQuote, e, owner, s, key: jstr => {
    let key = IdempotencyKey::new(&text(e, &key)?)?;
    let purchase = s.points().prepare_invitation_purchase(key);
    let balance = latest_balance(&s).await?;
    Ok(json!({"costPoints": purchase.cost_points(), "balance": balance}))
});

call_session!(Java_dev_fishpi_mobile_data_PointsNative_invitationPurchase, e, owner, s, key: jstr => {
    let key = IdempotencyKey::new(&text(e, &key)?)?;
    let receipt = s.points().prepare_invitation_purchase(key).confirm().await?;
    Ok(json!({
        "code": receipt.code.expose(),
        "expiresAt": receipt.expires_at,
        "paidPoints": receipt.paid_points,
    }))
});

call_session!(Java_dev_fishpi_mobile_data_PointsNative_renameQuote, e, owner, s, name: str, mode: int, key: jstr => {
    let key = IdempotencyKey::new(&text(e, &key)?)?;
    let balance = latest_balance(&s).await?;
    let bag = s.points().bag().await?;
    let cards = bag
        .list
        .iter()
        .find(|item| item.code == "nameCard")
        .map_or(0, |item| item.count);
    match mode {
        0 => {
            let pending = s.points().prepare_paid_rename(key, &name)?;
            Ok(json!({
                "mode": "points",
                "name": pending.new_name(),
                "costPoints": 1000,
                "balance": balance,
                "nameCards": cards,
            }))
        }
        1 => {
            if cards == 0 {
                return Err(NativeError::invalid("改名卡不足，请先获取改名卡"));
            }
            let pending = s.points().prepare_name_card(key, &name)?;
            Ok(json!({
                "mode": "card",
                "name": pending.new_name(),
                "balance": balance,
                "nameCards": cards,
            }))
        }
        _ => Err(NativeError::invalid("修改用户名方式无效")),
    }
});

call_session!(Java_dev_fishpi_mobile_data_PointsNative_rename, e, owner, s, name: str, mode: int, key: jstr => {
    let key = IdempotencyKey::new(&text(e, &key)?)?;
    match mode {
        0 => {
            let receipt = s
                .points()
                .prepare_paid_rename(key, &name)?
                .confirm_point_charge()
                .await?;
            Ok(json!({
                "mode": "points",
                "userName": receipt.user_name,
                "paidPoints": receipt.paid_points,
            }))
        }
        1 => {
            let receipt = s
                .points()
                .prepare_name_card(key, &name)?
                .confirm_use_card()
                .await?;
            Ok(json!({
                "mode": "card",
                "userName": receipt.user_name,
                "bag": bag_json(&receipt.bag),
            }))
        }
        _ => Err(NativeError::invalid("修改用户名方式无效")),
    }
});

call_session!(Java_dev_fishpi_mobile_data_PointsNative_useBagItem, env, owner, s, code: str, key: jstr => {
    let key = IdempotencyKey::new(&text(env, &key)?)?;
    match code.as_str() {
        "checkin1day" | "checkin2days" => {
            let card = if code == "checkin1day" { CheckinCard::OneDay } else { CheckinCard::TwoDays };
            let receipt = s.points().prepare_card_extension(card, key).confirm().await?;
            Ok(json!({
                "kind": "extension",
                "remainingDays": receipt.remaining_days,
                "bag": bag_json(&receipt.bag),
            }))
        }
        "patchCheckinCard" => {
            let receipt = s.points().prepare_streak_patch(key).confirm().await?;
            Ok(json!({
                "kind": "patch",
                "streak": receipt.streak,
                "streakStart": receipt.streak_start.yyyymmdd(),
                "bag": bag_json(&receipt.bag),
            }))
        }
        _ => Err(NativeError::invalid("该背包物品不可直接使用")),
    }
});

call_session!(Java_dev_fishpi_mobile_data_PointsNative_donation, _e, owner, s => {
    let url = s.points().donation_page().await?;
    Ok(json!({"url": url.as_str()}))
});
