use super::{
    IdempotencyKey, NativeError, NativeResult, ProductKind, RentalQuote, RentalTerm, Session,
    products, text,
};
use serde_json::json;

async fn current_quote(
    session: &Session,
    id: &str,
    days: i32,
    revision: i64,
    points: i64,
) -> NativeResult<Option<RentalQuote>> {
    let term = match days {
        7 => RentalTerm::SevenDays,
        30 => RentalTerm::ThirtyDays,
        _ => return Err(NativeError::invalid("租期无效")),
    };
    let list = products(session).await?;
    let mut matches = list
        .iter()
        .filter(|p| p.id == id && matches!(p.kind, ProductKind::Frame | ProductKind::Bubble));
    let Some(product) = matches.next() else {
        return Ok(None);
    };
    if matches.next().is_some() {
        return Err(NativeError::protocol("商品目录包含重复编号"));
    }
    let Ok(quote) = product.quote(term) else {
        return Ok(None);
    };
    Ok(
        (quote.revision() == revision && i64::try_from(quote.points()).ok() == Some(points))
            .then_some(quote),
    )
}

call_session!(Java_dev_fishpi_mobile_data_AppearanceNative_purchase, env, handle, session, id: str, days: int, revision: long, points: long, key: jstr => {
    let key = IdempotencyKey::new(&text(env, &key)?)?;
    let quote = match current_quote(&session, &id, days, revision, points).await {
        Ok(Some(quote)) => quote,
        Ok(None) => return Ok(json!({"outcome":"quote_changed"})),
        Err(e) => return Ok(json!({"outcome":"not_submitted", "failure":e.json()})),
    };
    match session
        .appearance()
        .confirm_rental(quote, key)
        .purchase()
        .await
    {
        Ok(r) => Ok(
            json!({"outcome":"confirmed", "receipt":{"id":r.id,"productId":r.product_id,"paidPoints":r.paid_points,"expiresAt":r.expires_at}}),
        ),
        Err(e) => {
            Ok(json!({"outcome":"purchase_error", "failure":NativeError::from(e).json()}))
        }
    }
});
