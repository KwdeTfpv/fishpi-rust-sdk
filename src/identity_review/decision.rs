use super::{IdentityReview, require_write};
use crate::{Error, IdempotencyKey, Session};
use reqwest::Method;
use serde::{Deserialize, Serialize};
use crate::validation::{has_control, utf16_within};

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum Decision {
    Approved,
    Rejected,
}

#[derive(Serialize)]
struct DecisionBody<'a> {
    status: Decision,
    #[serde(skip_serializing_if = "Option::is_none")]
    note: Option<&'a str>,
}
#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct DecisionReceipt {
    pub id: String,
    pub status: Decision,
    pub reviewed_at: u64,
    pub note: String,
}

#[must_use = "a confirmed decision cannot be replaced"]
pub struct PendingDecision<'a> {
    session: &'a Session,
    id: &'a str,
    key: &'a IdempotencyKey,
    body: DecisionBody<'a>,
}
impl<'s> IdentityReview<'s> {
    pub fn prepare_decision<'a>(
        &self,
        id: &'a str,
        status: Decision,
        note: Option<&'a str>,
        key: &'a IdempotencyKey,
    ) -> Result<PendingDecision<'a>, Error>
    where
        's: 'a,
    {
        let note = note.map(str::trim);
        if note.is_some_and(|s| {
            !utf16_within(s, 0..=256) || has_control(s) || contains_markup(s)
        }) {
            return Err(Error::InvalidInput(
                "review note must be plain text of at most 256 UTF-16 units",
            ));
        }
        Ok(PendingDecision {
            session: self.0,
            id,
            key,
            body: DecisionBody { status, note },
        })
    }
}
fn contains_markup(s: &str) -> bool {
    s.match_indices('<').any(|(offset, _)| {
        let rest = &s[offset + 1..];
        let tag = rest.strip_prefix('/').unwrap_or(rest);
        (tag.as_bytes().first().is_some_and(u8::is_ascii_alphabetic)
            || tag.starts_with('!')
            || tag.starts_with('?'))
            && rest.contains('>')
    })
}
impl PendingDecision<'_> {
    pub fn application_id(&self) -> &str {
        self.id
    }
    pub fn status(&self) -> Decision {
        self.body.status
    }
    pub fn note(&self) -> Option<&str> {
        self.body.note
    }
    pub async fn confirm_irreversible_decision(&self) -> Result<DecisionReceipt, Error> {
        require_write(self.session)?;
        let receipt: DecisionReceipt = self
            .session
            .api_write(
                Method::PUT,
                &["review", "identity-applications", self.id, "decision"],
                self.key,
                &self.body,
            )
            .await?;
        if receipt.id != self.id
            || receipt.status != self.body.status
            || receipt.note != self.body.note.unwrap_or("")
        {
            return Err(Error::Protocol("identity review decision receipt mismatch"));
        }
        Ok(receipt)
    }
}
