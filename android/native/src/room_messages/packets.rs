use super::*;
use fishpi_sdk::{chatroom::packets::*, community::PublicAuthor};
fn consent(b: &Value) -> NativeResult<PointLossConsent> {
    if b["riskAccepted"].as_bool() != Some(true) {
        return Err(NativeError::invalid("必须明确同意损失积分的风险"));
    }
    Ok(PointLossConsent::IAcceptPossiblePointLoss)
}
fn gesture(b: &Value) -> NativeResult<Gesture> {
    Ok(Gesture::try_from(number::<u8>(b, "gesture")?)?)
}
fn number<T: TryFrom<u64>>(b: &Value, k: &str) -> NativeResult<T> {
    b[k].as_u64()
        .and_then(|n| T::try_from(n).ok())
        .ok_or_else(|| NativeError::invalid("红包数值不正确"))
}
pub(super) async fn types(s: Session, _: i64, _: Value) -> NativeResult<Value> {
    let p = s.chatroom().red_packets().types().await?;
    Ok(
        json!({"create":p.creation_supported,"claim":p.claim_supported,"list":p.types.iter().map(|t|json!({"id":t.id,"name":t.name,"risk":t.may_lose_points})).collect::<Vec<_>>()}),
    )
}
pub(super) async fn create(s: Session, _: i64, b: Value) -> NativeResult<Value> {
    let distribution = match field(&b, "type")? {
        "random" => Distribution::Random {
            count: number(&b, "count")?,
        },
        "average" => Distribution::Average {
            count: number(&b, "count")?,
        },
        "specify" => Distribution::Specify {
            recipient_ids: serde_json::from_value(b["recipientIds"].clone())
                .map_err(|_| NativeError::invalid("接收人格式错误"))?,
        },
        "heartbeat" => Distribution::Heartbeat {
            count: number(&b, "count")?,
            consent: consent(&b)?,
        },
        "rockPaperScissors" => Distribution::RockPaperScissors {
            gesture: gesture(&b)?,
            consent: consent(&b)?,
        },
        _ => return Err(NativeError::invalid("红包类型不支持")),
    };
    let r = s
        .chatroom()
        .red_packets()
        .prepare_creation(
            key(&b)?,
            distribution,
            number(&b, "money")?,
            b["message"].as_str(),
        )?
        .submit()
        .await?;
    Ok(
        json!({"id":r.id,"createdAt":r.created_at,"principal":r.principal_points,"pool":r.pool_points,"tax":r.tax_points}),
    )
}
fn result(c: &ClaimResult) -> Value {
    json!({"amount":c.amount,"claimedAt":c.claimed_at,"gesture":c.gesture,"outcome":c.outcome.as_ref().map(|v|match v{GameOutcome::Win=>"win",GameOutcome::Lose=>"lose",GameOutcome::Tie=>"tie"}),"refund":c.sender_refund_points})
}
fn claim_row(c: &ClaimEntry) -> Value {
    json!({"userId":c.user.id,"userName":c.user.user_name,"userNickname":c.user.user_nickname,"avatar":c.user.user_avatar_url,"userMoney":c.result.amount,"time":c.result.claimed_at.to_string(),"gesture":c.result.gesture.map(u8::from),"outcome":c.result.outcome.as_ref().map(|v|match v{GameOutcome::Win=>"win",GameOutcome::Lose=>"lose",GameOutcome::Tie=>"tie"})})
}
fn row(u: &PublicAuthor, amount: i64, at: Option<i64>) -> Value {
    json!({"userId":u.id,"userName":u.user_name,"userNickname":u.user_nickname,"avatar":u.user_avatar_url,"userMoney":amount,"time":at.map(|t|t.to_string()).unwrap_or_default()})
}
pub(super) async fn detail(s: Session, _: i64, b: Value) -> NativeResult<Value> {
    Ok(match s.chatroom().red_packets().detail(&id(&b)?).await? {
        Packet::Historical(p) => {
            json!({"id":p.id,"type":p.kind,"historical":true,"message":p.message,"count":p.count,"got":p.got,"senderId":p.sender.id,"senderName":p.sender.user_name,"senderNickname":p.sender.user_nickname,"senderAvatar":p.sender.user_avatar_url,"who":p.claims.iter().map(|c|row(&c.user,c.amount,c.claimed_at)).collect::<Vec<_>>()})
        }
        Packet::Current(p) => {
            json!({"id":p.id,"type":p.kind,"historical":false,"message":p.message,"count":p.count,"got":p.got,"senderId":p.sender.id,"senderName":p.sender.user_name,"senderNickname":p.sender.user_nickname,"senderAvatar":p.sender.user_avatar_url,"senderGesture":p.sender_gesture,"recipientIds":p.recipient_ids,"principal":p.principal_points,"pool":p.pool_points,"tax":p.tax_points,"mine":p.current_user_claim.as_ref().map(result),"who":p.claims.iter().map(claim_row).collect::<Vec<_>>()})
        }
    })
}
pub(super) async fn claim(s: Session, _: i64, b: Value) -> NativeResult<Value> {
    let choice = match field(&b, "type")? {
        "random" | "average" | "specify" => ClaimChoice::Ordinary,
        "heartbeat" => ClaimChoice::Heartbeat(consent(&b)?),
        "rockPaperScissors" => ClaimChoice::RockPaperScissors {
            gesture: gesture(&b)?,
            consent: consent(&b)?,
        },
        _ => return Err(NativeError::invalid("不支持领取此类红包")),
    };
    let r = s
        .chatroom()
        .red_packets()
        .prepare_claim(key(&b)?, id(&b)?, choice)
        .submit()
        .await?;
    Ok(result(&r.result))
}
