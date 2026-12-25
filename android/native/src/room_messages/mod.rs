use crate::accounts::{NativeError, NativeResult, run, text, with_session};
use fishpi_sdk::{IdempotencyKey, Session, chatroom::MessageId};
use jni::{JNIEnv, objects::JString};
use serde_json::{Value, json};

mod commands;
mod packets;
mod queries;
pub(crate) use commands::release_owner;

fn field<'a>(input: &'a Value, name: &str) -> NativeResult<&'a str> {
    input[name]
        .as_str()
        .ok_or_else(|| NativeError::invalid("缺少聊天室参数"))
}
fn id(input: &Value) -> NativeResult<MessageId> {
    Ok(MessageId::new(field(input, "id")?)?)
}
fn key(input: &Value) -> NativeResult<IdempotencyKey> {
    Ok(IdempotencyKey::new(field(input, "key")?)?)
}
fn parse(env: &mut JNIEnv, body: &JString) -> NativeResult<Value> {
    serde_json::from_str(&text(env, body)?).map_err(|_| NativeError::invalid("聊天室参数格式无效"))
}

macro_rules! entry {
    ($name:ident, $action:path) => {
        call!($name, env, handle, body: jstr => {
            let body = parse(env, &body)?;
            run(with_session(handle, |session| $action(session, handle, body)))
        });
    };
}
entry!(Java_dev_fishpi_mobile_data_RoomMessagesNative_history, queries::history);
entry!(Java_dev_fishpi_mobile_data_RoomMessagesNative_context, queries::context);
entry!(Java_dev_fishpi_mobile_data_RoomMessagesNative_message, queries::message);
entry!(Java_dev_fishpi_mobile_data_RoomMessagesNative_members, queries::members);
entry!(Java_dev_fishpi_mobile_data_RoomMessagesNative_mentions, queries::mentions);
entry!(Java_dev_fishpi_mobile_data_RoomMessagesNative_liveness, queries::liveness);
entry!(Java_dev_fishpi_mobile_data_RoomMessagesNative_balance, queries::balance);
entry!(Java_dev_fishpi_mobile_data_RoomMessagesNative_barragePrice, queries::barrage_price);
entry!(Java_dev_fishpi_mobile_data_RoomMessagesNative_reactionChoices, queries::reaction_choices);
entry!(Java_dev_fishpi_mobile_data_RoomMessagesNative_reaction, commands::reaction);
entry!(Java_dev_fishpi_mobile_data_RoomMessagesNative_withdraw, commands::withdraw);
entry!(Java_dev_fishpi_mobile_data_RoomMessagesNative_prepareMessage, commands::prepare_message);
entry!(Java_dev_fishpi_mobile_data_RoomMessagesNative_prepareTopic, commands::prepare_topic);
entry!(Java_dev_fishpi_mobile_data_RoomMessagesNative_prepareBarrage, commands::prepare_barrage);
entry!(Java_dev_fishpi_mobile_data_RoomMessagesNative_submit, commands::submit);
call!(Java_dev_fishpi_mobile_data_RoomMessagesNative_discard, env, handle, body: jstr => {
    commands::discard(handle, parse(env, &body)?)
});
entry!(Java_dev_fishpi_mobile_data_RoomMessagesNative_packetTypes, packets::types);
entry!(Java_dev_fishpi_mobile_data_RoomMessagesNative_packetDetail, packets::detail);
entry!(Java_dev_fishpi_mobile_data_RoomMessagesNative_createPacket, packets::create);
entry!(Java_dev_fishpi_mobile_data_RoomMessagesNative_claimPacket, packets::claim);
