mod purchase;

use crate::accounts::{NativeError, NativeResult, text};
use fishpi_sdk::{
    IdempotencyKey, Session,
    appearance::{
        AppearanceProduct, ChatAppearanceChange, EffectiveChatAppearance, ProductKind, RentalQuote,
        RentalTerm, ShopOptions,
    },
    membership::{MembershipExpiration, MembershipStatus},
};
use serde_json::{Value, json};

async fn products(session: &Session) -> NativeResult<Vec<AppearanceProduct>> {
    Ok(session
        .appearance_shop()
        .catalog(ShopOptions {
            include_vip_weekly: true,
            include_red_packet_skins: false,
        })
        .await?)
}

fn quote_value(quote: RentalQuote) -> Value {
    json!({"productId":quote.product_id(), "days":quote.days(), "revision":quote.revision(), "points":quote.points()})
}

call_session!(Java_dev_fishpi_mobile_data_AppearanceNative_catalog, _e, handle, session => {
    let list = products(&session).await?.into_iter().filter_map(|p| {
    let kind = match p.kind { ProductKind::Bubble => "bubble", ProductKind::Frame => "frame", _ => return None };
    let quotes = [RentalTerm::SevenDays, RentalTerm::ThirtyDays].into_iter()
        .filter_map(|term| p.quote(term).ok().map(quote_value)).collect::<Vec<_>>();
    Some(json!({"id":p.id, "kind":kind, "styleId":p.style_id, "name":p.name, "version":p.version, "enabled":p.enabled, "vipIncluded":p.vip_included, "quotes":quotes}))
}).collect::<Vec<_>>();
    Ok(json!({"list":list}))
});

call_session!(Java_dev_fishpi_mobile_data_AppearanceNative_bubbles, _e, handle, session => {
    let list = session.chatroom().bubbles().await?.into_iter().map(|b| json!({"id":b.id, "name":b.name, "access":b.access, "style":b.style, "revision":b.bubble_revision})).collect::<Vec<_>>();
    Ok(json!({"list":list}))
});

call_session!(Java_dev_fishpi_mobile_data_AppearanceNative_inventory, _e, handle, session => {
    let inv = session.appearance().inventory().await?;
    let list = inv
        .list
        .into_iter()
        .map(|e| json!({"productId":e.product_id, "expiresAt":e.expires_at}))
        .collect::<Vec<_>>();
    Ok(
        json!({"list":list, "mountId":inv.mount_id, "serverNow":inv.server_now, "balance":inv.balance}),
    )
});

call_session!(Java_dev_fishpi_mobile_data_AppearanceNative_membership, _e, handle, session => {
    Ok(match session.membership().current().await? {
        MembershipStatus::Inactive => json!({"active":false}),
        MembershipStatus::Active {
            level_code,
            expiration,
            ..
        } => {
            json!({"active":true, "levelCode":level_code, "expiresAt":match expiration { MembershipExpiration::Permanent => None, MembershipExpiration::AtMillis(ms) => Some(ms.get()) }})
        }
    })
});

fn appearance(value: EffectiveChatAppearance) -> Value {
    json!({"bubbleId":value.bubble_id, "frameId":value.frame_id, "version":value.version, "redPacketSkinId":value.red_packet_skin_id})
}

fn website(session: &Session) -> NativeResult<()> {
    if !session.is_website() {
        return Err(
            NativeError::invalid("聊天外观设置仅支持网站第一方会话").with_code("website_only")
        );
    }
    Ok(())
}

call_session!(Java_dev_fishpi_mobile_data_AppearanceNative_equipped, _e, handle, session => {
    website(&session)?;
    Ok(appearance(session.appearance().effective_chat().await?))
});

call_session!(Java_dev_fishpi_mobile_data_AppearanceNative_equip, env, handle, session, bubble: jstr, frame: jstr, key: jstr => {
    let change = ChatAppearanceChange::BubbleAndFrame {
        bubble_id: text(env, &bubble)?,
        frame_id: text(env, &frame)?,
        red_packet_skin_id: None,
    };
    let key = IdempotencyKey::new(&text(env, &key)?)?;
    website(&session)?;
    Ok(appearance(
        session.appearance().set_chat(&key, &change).await?.0,
    ))
});
