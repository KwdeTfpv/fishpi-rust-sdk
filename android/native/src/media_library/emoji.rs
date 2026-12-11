use crate::accounts::{NativeError, NativeResult, run, text, with_session};
use fishpi_sdk::{IdempotencyKey, Session, emoji_library::*};
use jni::{
    objects::JString,
    sys::{jboolean, jint, jlong},
};
use serde_json::{Value, json};

fn page(p: i64) -> NativeResult<LibraryPage> {
    Ok(LibraryPage::new(
        p.try_into().map_err(|_| NativeError::invalid("页码无效"))?,
        50,
    )?)
}
fn group(g: EmojiGroup) -> Value {
    json!({"id":g.id, "name":g.name, "sort":g.sort, "all":g.kind == GroupKind::All})
}
fn item(i: EmojiItem) -> Value {
    json!({"id":i.id,"emojiId":i.emoji_id,"name":i.name,"url":i.url,"sort":i.sort})
}
fn added(r: AddedItem) -> Value {
    json!({"groupId":r.group_id, "item":item(r.item)})
}
fn validate_page<T>(p: i64, list: &LibraryListing<T>) -> NativeResult<()> {
    let pg = list.pagination;
    let expected_len = pg
        .total
        .saturating_sub((p as u64 - 1).saturating_mul(50))
        .min(50);
    if pg.p != p as u64
        || pg.size != 50
        || pg.page_count != pg.total.div_ceil(50)
        || pg.p > pg.page_count.max(1)
        || list.list.len() as u64 != expected_len
    {
        return Err(NativeError::protocol("表情库分页响应无效"));
    }
    Ok(())
}
fn listed<T>(p: i64, list: LibraryListing<T>, encode: impl Fn(T) -> Value) -> NativeResult<Value> {
    validate_page(p, &list)?;
    let pg = list.pagination;
    Ok(
        json!({"list":list.list.into_iter().map(encode).collect::<Vec<_>>(),"pages":pg.page_count, "total":pg.total}),
    )
}
async fn find_group(s: &Session, id: &GroupId) -> NativeResult<EmojiGroup> {
    let api = s.emoji_library();
    let mut p = 1i64;
    loop {
        let r = api.groups(page(p)?).await?;
        validate_page(p, &r)?;
        if let Some(g) = r.list.into_iter().find(|g| &g.id == id) {
            return Ok(g);
        }
        if p as u64 >= r.pagination.page_count {
            return Err(NativeError::invalid("分组已不存在"));
        }
        p = p
            .checked_add(1)
            .ok_or_else(|| NativeError::protocol("分组页码无效"))?;
    }
}

call_raw!(Java_dev_fishpi_mobile_data_MediaLibraryNative_groups, _env, h, p:jlong => {
    run(with_session(h, |s| async move { listed(p, s.emoji_library().groups(page(p)?).await?, group) }))
});
call_raw!(Java_dev_fishpi_mobile_data_MediaLibraryNative_items, env, h, g:JString, p:jlong => {
    let id = GroupId::try_from(text(env,&g)?)?;
    run(with_session(h, |s| async move { listed(p, s.emoji_library().items(&id,page(p)?).await?,item) }))
});
call_raw!(Java_dev_fishpi_mobile_data_MediaLibraryNative_saveGroup, env, h, g:JString, name:JString, sort:jint, k:JString => {
    let id = if g.is_null() { None } else { Some(GroupId::try_from(text(env,&g)?)?) };
    let settings = GroupSettings {name:text(env,&name)?,sort:Some(sort)};
    let key = IdempotencyKey::new(&text(env,&k)?)?;
    run(with_session(h, |s| async move { let api = s.emoji_library();
        Ok(group(match id { None => api.create_group(&settings,&key).await?, Some(id) => api.update_group(&id,&settings,&key).await? }))
    }))
});
call_raw!(Java_dev_fishpi_mobile_data_MediaLibraryNative_deleteGroup, env, h, g:JString, k:JString => {
    let id = GroupId::try_from(text(env,&g)?)?;
    let key = IdempotencyKey::new(&text(env,&k)?)?;
    run(with_session(h, |s| async move {
        let r = s.emoji_library().delete_group(&id,DeleteGroupConfirmation::DeleteGroupAndMemberships,&key).await?;
        Ok(json!({"id":r.id,"deleted":r.deleted}))
    }))
});
call_raw!(Java_dev_fishpi_mobile_data_MediaLibraryNative_addImage, env, h, g:JString, url:JString, k:JString => {
    let id = if g.is_null() { None } else { Some(GroupId::try_from(text(env,&g)?)?) };
    let url = text(env,&url)?;
    let key = IdempotencyKey::new(&text(env,&k)?)?;
    run(with_session(h, |s| async move { let api = s.emoji_library(); let settings = ItemSettings::default();
        Ok(added(match id {None => api.register_image(&url,&settings,&key).await?, Some(id)=>api.add_to_group(&id,ImageSource::Url{url:&url},&settings,&key).await?}))
    }))
});
call_raw!(Java_dev_fishpi_mobile_data_MediaLibraryNative_copyItem, env, h, g:JString, emoji:JString, name:JString, k:JString => {
    let id = GroupId::try_from(text(env,&g)?)?;
    let emoji = EmojiId::try_from(text(env,&emoji)?)?;
    let settings = ItemSettings {name:Some(text(env,&name)?),sort:None};
    let key = IdempotencyKey::new(&text(env,&k)?)?;
    run(with_session(h, |s| async move {Ok(added(s.emoji_library().add_to_group(&id,ImageSource::Existing{emoji_id:&emoji},&settings,&key).await?))}))
});
call_raw!(Java_dev_fishpi_mobile_data_MediaLibraryNative_saveItem, env, h, g:JString, i:JString, name:JString, sort:jint, k:JString => {
    let id = GroupId::try_from(text(env,&g)?)?; let i = ItemId::try_from(text(env,&i)?)?;
    let settings = ItemSettings { name:Some(text(env,&name)?),sort:Some(sort) };
    let key = IdempotencyKey::new(&text(env,&k)?)?;
    run(with_session(h, |s| async move { Ok(added(s.emoji_library().update_item(&id,&i,&settings,&key).await?)) }))
});
call_raw!(Java_dev_fishpi_mobile_data_MediaLibraryNative_removeItem, env, h, g:JString, i:JString, all:jboolean, k:JString => {
    let id = GroupId::try_from(text(env,&g)?)?; let i = ItemId::try_from(text(env,&i)?)?;
    let consent = if all == 0 { RemoveItemConfirmation::FromCustomGroupOnly } else { RemoveItemConfirmation::FromAllMyGroups };
    let key = IdempotencyKey::new(&text(env,&k)?)?;
    run(with_session(h, |s| async move { let g = find_group(&s,&id).await?;
        let r = s.emoji_library().remove_item(&g,&i,consent,&key).await?; Ok(json!({"id":r.id,"groupId":r.group_id,"deleted":r.deleted}))
    }))
});
call_raw!(Java_dev_fishpi_mobile_data_MediaLibraryNative_share, env, h, g:JString, k:JString => {
    let id = GroupId::try_from(text(env,&g)?)?; let key = IdempotencyKey::new(&text(env,&k)?)?;
    run(with_session(h, |s| async move { let r = s.emoji_library().share_group(&id,ShareConfirmation::CreatePersistentSnapshot,&key).await?;
        Ok(json!({"code":r.share_code.expose(),"name":r.group_name,"count":r.emoji_count,"createdTime":r.created_time}))
    }))
});
call_raw!(Java_dev_fishpi_mobile_data_MediaLibraryNative_importShared, env, h, code:JString, k:JString => {
    let code = ShareCode::new(&text(env,&code)?)?; let key = IdempotencyKey::new(&text(env,&k)?)?;
    run(with_session(h, |s| async move { let r = s.emoji_library().import_shared_group(&code,&key).await?;
        Ok(json!({"groupId":r.group_id,"name":r.group_name,"count":r.emoji_count,"sourceName":r.source_group_name}))
    }))
});
call_raw!(Java_dev_fishpi_mobile_data_MediaLibraryNative_migrate, env, h, k:JString => {
    let key = IdempotencyKey::new(&text(env,&k)?)?;
    run(with_session(h, |s| async move { let r = s.emoji_library().migrate_cloud_images(&key).await?;
        Ok(json!({"groupId":r.group_id,"processed":r.processed_count,"added":r.added_count}))
    }))
});
call_raw!(Java_dev_fishpi_mobile_data_MediaLibraryNative_emotionSelection, _env, h => {
    run(with_session(h, |s| async move { let api = s.emoji_library(); let (options, selected) = tokio::try_join!(api.emotion_options(), api.frequent_emotions())?;
        Ok(json!({"groups":options.groups,"defaults":options.defaults,"selected":selected.emotions}))
    }))
});
call_raw!(Java_dev_fishpi_mobile_data_MediaLibraryNative_replaceEmotions, env, h, list:JString, k:JString => {
    let aliases:Vec<String> = serde_json::from_str(&text(env,&list)?).map_err(|_| NativeError::invalid("常用表情格式无效"))?;
    let key = IdempotencyKey::new(&text(env,&k)?)?;
    run(with_session(h, |s| async move { let r = s.emoji_library().replace_frequent_emotions(&aliases,&key).await?; Ok(json!({"selected":r.emotions})) }))
});
