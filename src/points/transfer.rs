use super::{AccountPoints, Keyed};
use crate::{Error, IdempotencyKey};
use serde::{Deserialize, Serialize};
use crate::validation::chars_within;

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct Transfer {
    user_name: String,
    amount: u64,
    #[serde(skip_serializing_if = "Option::is_none")]
    memo: Option<String>,
}

#[must_use = "转账仅在确认扣款后执行"]
pub struct PendingTransfer<'a> {
    request: Keyed<'a>,
    body: Transfer,
}

impl<'a> AccountPoints<'a> {
    pub fn prepare_transfer(
        &self,
        user_name: &str,
        amount: u64,
        memo: Option<&str>,
        key: IdempotencyKey,
    ) -> Result<PendingTransfer<'a>, Error> {
        if !(1..=64).contains(&user_name.len())
            || !user_name
                .bytes()
                .all(|b| b.is_ascii_alphanumeric() || matches!(b, b'-' | b'_'))
        {
            return Err(Error::InvalidInput(
                "接收者用户名须为 1 至 64 位字母、数字、下划线或连字符",
            ));
        }
        if amount < 2 {
            return Err(Error::InvalidInput("含手续费的转账总额至少为 2 积分"));
        }
        let memo = memo.map(str::trim);
        if memo.is_some_and(|m| !chars_within(m, 0..=128)) {
            return Err(Error::InvalidInput("转账备注最多 128 个字符"));
        }
        Ok(PendingTransfer {
            request: self.keyed(key),
            body: Transfer {
                user_name: user_name.to_owned(),
                amount,
                memo: memo.map(str::to_owned),
            },
        })
    }
}

impl PendingTransfer<'_> {
    pub fn recipient(&self) -> &str {
        &self.body.user_name
    }
    pub fn total_debit(&self) -> u64 {
        self.body.amount
    }
    pub fn memo(&self) -> Option<&str> {
        self.body.memo.as_deref()
    }
    pub async fn confirm(&self) -> Result<TransferReceipt, Error> {
        self.request
            .post(&["me", "point-transfers"], &self.body)
            .await
    }
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TransferRecipient {
    pub user_id: String,
    pub user_name: String,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TransferReceipt {
    pub transfer_id: String,
    pub recipient: TransferRecipient,
    pub amount: u64,
    pub received_points: u64,
    pub fee_points: u64,
    pub memo: String,
}
