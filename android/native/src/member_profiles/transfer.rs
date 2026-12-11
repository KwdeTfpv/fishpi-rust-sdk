use crate::accounts::{NativeError, text};
use fishpi_sdk::IdempotencyKey;
use serde_json::json;

call_session!(Java_dev_fishpi_mobile_data_MemberProfileNative_transfer, env, handle, s, recipient: str, amount: long, memo: jstr, key: jstr => {
    let amount = amount.try_into().map_err(|_| NativeError::invalid("转账总额无效"))?;
    let memo = (!memo.is_null()).then(|| text(env,&memo)).transpose()?;
    let key = IdempotencyKey::new(&text(env,&key)?)?;
    let receipt = s.points().prepare_transfer(&recipient,amount,memo.as_deref(),key)?.confirm().await?;
    if receipt.amount != amount || receipt.received_points.checked_add(receipt.fee_points) != Some(amount)
        || receipt.transfer_id.trim().is_empty() || receipt.recipient.user_id.trim().is_empty() || receipt.recipient.user_name.trim().is_empty() {
        return Err(NativeError::protocol("转账回执不完整或金额不符"));
    }
    Ok(json!({"id":receipt.transfer_id,"recipientId":receipt.recipient.user_id,"recipient":receipt.recipient.user_name,
        "amount":receipt.amount,"received":receipt.received_points,"fee":receipt.fee_points,"memo":receipt.memo}))
});
