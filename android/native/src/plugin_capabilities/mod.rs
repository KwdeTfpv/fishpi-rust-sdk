use crate::accounts::{NativeError, NativeResult, run, text, with_session};
use fishpi_sdk::{
    Pagination,
    professions::{ProfessionPage, ProgressState},
};
use jni::sys::jint;
use serde_json::{Value, json};

mod account;
mod catalog;
mod chat;
mod community;
mod messages;

use catalog::Route;

fn page(number: jint, size: jint) -> NativeResult<ProfessionPage> {
    let invalid = || NativeError::invalid("职业分页无效");
    Ok(ProfessionPage::new(
        number.try_into().map_err(|_| invalid())?,
        size.try_into().map_err(|_| invalid())?,
    )?)
}

fn list(items: Vec<Value>, pagination: Pagination) -> Value {
    json!({
        "list": items,
        "pagination": {
            "page": pagination.p,
            "size": pagination.size,
            "total": pagination.total,
            "pageCount": pagination.page_count
        }
    })
}

call_session!(Java_dev_fishpi_mobile_data_PluginCapabilitiesNative_progress, _e, handle, s, number: int, size: int => {
    let data = s.professions().overview(page(number, size)?).await?;
    let items = data
        .list
        .into_iter()
        .map(|item| {
            let p = item.progress;
            json!({
                "id": p.definition.profession_id,
                "name": p.definition.display_name,
                "level": p.level_name,
                "experience": p.total_experience,
                "retired": p.state == ProgressState::Retired
            })
        })
        .collect();
    let mut result = list(items, data.pagination);
    result["primaryProfessionId"] = data.state.primary_profession_id.into();
    Ok(result)
});

call_session!(Java_dev_fishpi_mobile_data_PluginCapabilitiesNative_levels, env, handle, s, id: str => {
    let data = s.professions().detail(&id).await?;
    let levels = data
        .levels
        .into_iter()
        .map(|level| {
            json!({
                "name": level.display_name,
                "experience": level.required_experience,
                "description": level.description
            })
        })
        .collect::<Vec<_>>();
    Ok(json!({
        "name": data.profession.definition.display_name,
        "level": data.profession.level_name,
        "levels": levels
    }))
});

call_session!(Java_dev_fishpi_mobile_data_PluginCapabilitiesNative_records, env, handle, s, id: str, number: int, size: int => {
    let data = s
        .professions()
        .recent_records(&id, page(number, size)?)
        .await?;
    let items = data
        .list
        .into_iter()
        .map(|record| {
            json!({
                "action": record.action_code,
                "delta": record.experience_delta,
                "time": record.occurred_at
            })
        })
        .collect();
    Ok(list(items, data.pagination))
});

call_session!(Java_dev_fishpi_mobile_data_PluginCapabilitiesNative_ranking, env, handle, s, id: str, number: int, size: int => {
    let data = s.professions().ranking(&id, page(number, size)?).await?;
    let items = data
        .list
        .into_iter()
        .map(|entry| {
            json!({
                "rank": entry.rank,
                "userName": entry.user_name,
                "name": entry.user_nickname,
                "level": entry.level_name
            })
        })
        .collect();
    Ok(list(items, data.pagination))
});

call!(Java_dev_fishpi_mobile_data_PluginCapabilitiesNative_call, env, handle, method: str, args: jstr => {
    check_method(&method)?;
    let raw = text(env, &args)?;
    if raw.len() > 65_536 {
        return Err(NativeError::invalid("插件调用参数过大"));
    }
    let args: Value =
        serde_json::from_str(&raw).map_err(|_| NativeError::invalid("插件调用参数无效"))?;
    run(with_session(handle, move |s| async move {
        let Some(capability) = catalog::find(&method) else {
            return Err(NativeError::invalid("此版本未开放该插件调用"));
        };
        match capability.route {
            Route::Account => account::call(&s, &method, &args).await,
            Route::Community => community::call(&s, &method, &args).await,
            Route::Chat => chat::call(&s, &method, &args).await,
            Route::Messages => messages::call(&s, &method, &args).await,
            Route::Profession | Route::Host => {
                Some(Err(NativeError::invalid("此调用不经过原生插件层")))
            }
        }
        .unwrap_or_else(|| Err(NativeError::invalid("此版本未开放该插件调用")))
    }))
});

call_args!(Java_dev_fishpi_mobile_data_PluginCapabilitiesNative_catalog, _e => {
    Ok(catalog::document())
});

fn check_method(method: &str) -> NativeResult<()> {
    let valid = !method.is_empty()
        && method.len() <= 80
        && method
            .bytes()
            .all(|b| b.is_ascii_alphanumeric() || b == b'.' || b == b'_');
    if valid {
        Ok(())
    } else {
        Err(NativeError::invalid("插件调用名称无效"))
    }
}
