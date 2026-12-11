use crate::accounts::{NativeError, NativeResult, text};
use fishpi_sdk::{IdempotencyKey, reporting::ReportTarget};
use jni::sys::jint;
use serde_json::{Value, json};

fn target(value: jint) -> NativeResult<ReportTarget> {
    let raw: u8 = value
        .try_into()
        .map_err(|_| NativeError::invalid("举报目标类型无效"))?;
    ReportTarget::try_from(raw).map_err(|_| NativeError::invalid("举报目标类型无效"))
}

call_session!(Java_dev_fishpi_mobile_data_ReportingNative_options, _e, owner, s => {
    let options = s.reporting().options().await?;
    let targets: Vec<Value> = options
        .targets()
        .iter()
        .map(|target| {
            json!({
                "type": u8::from(target.target_type),
                "label": target.label,
                "reasons": target
                    .reasons
                    .iter()
                    .map(|reason| json!({"reason": reason.reason, "label": reason.label}))
                    .collect::<Vec<_>>(),
            })
        })
        .collect();
    Ok(json!({ "targets": targets }))
});

call_session!(Java_dev_fishpi_mobile_data_ReportingNative_submit, e, owner, s, key: jstr, target_type: int, target_id: str, reason: int, memo: jstr => {
    let key = IdempotencyKey::new(&text(e, &key)?)?;
    let memo = text(e, &memo)?;
    let memo = if memo.trim().is_empty() { None } else { Some(memo.as_str()) };
    let prepared = s
        .reporting()
        .prepare(key, target(target_type)?, &target_id, reason as u32, memo)?;
    let receipt = prepared.submit().await?;
    Ok(json!({ "id": receipt.id }))
});
