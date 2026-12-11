use crate::accounts::{NativeError, NativeResult, text};
use fishpi_sdk::{
    IdempotencyKey,
    preferences::{
        CommentViewMode, DisplayChanges, DisplaySettings, FunctionChanges, FunctionSettings,
        ListViewMode, LocaleChanges, LocaleOptions, LocaleSettings, Personality,
        PersonalityOptions, PrivacyChanges, PrivacySettings, ProfileChanges, ProfileSettings,
        SkinCatalog, TimezoneOption,
    },
};
use jni::{
    JNIEnv,
    objects::JString,
};
use serde_json::{Map, Value, json};

fn object(value: Value) -> NativeResult<Map<String, Value>> {
    match value {
        Value::Object(map) => Ok(map),
        _ => Err(NativeError::invalid("设置内容必须是对象")),
    }
}

fn text_field(map: &Map<String, Value>, key: &str) -> NativeResult<Option<String>> {
    match map.get(key) {
        None | Some(Value::Null) => Ok(None),
        Some(Value::String(value)) => Ok(Some(value.clone())),
        _ => Err(NativeError::invalid("设置项的文本类型无效")),
    }
}

fn bool_field(map: &Map<String, Value>, key: &str) -> NativeResult<Option<bool>> {
    match map.get(key) {
        None | Some(Value::Null) => Ok(None),
        Some(Value::Bool(value)) => Ok(Some(*value)),
        _ => Err(NativeError::invalid("设置项的开关类型无效")),
    }
}

fn number_field(map: &Map<String, Value>, key: &str) -> NativeResult<Option<u8>> {
    match map.get(key) {
        None | Some(Value::Null) => Ok(None),
        Some(Value::Number(value)) => value
            .as_u64()
            .and_then(|value| u8::try_from(value).ok())
            .map(Some)
            .ok_or_else(|| NativeError::invalid("设置项的数值无效")),
        _ => Err(NativeError::invalid("设置项的数值类型无效")),
    }
}

fn profile_value(profile: &ProfileSettings) -> Value {
    json!({
        "userNickname": profile.user_nickname,
        "userIntro": profile.user_intro,
        "userURL": profile.user_url,
    })
}

fn privacy_value(privacy: &PrivacySettings) -> Value {
    json!({
        "articles": privacy.articles,
        "comments": privacy.comments,
        "breezemoons": privacy.breezemoons,
        "points": privacy.points,
        "followers": privacy.followers,
        "followingUsers": privacy.following_users,
        "followingTags": privacy.following_tags,
        "followingArticles": privacy.following_articles,
        "watchingArticles": privacy.watching_articles,
        "online": privacy.online,
        "userAgent": privacy.user_agent,
        "joinPointRank": privacy.join_point_rank,
        "joinUsedPointRank": privacy.join_used_point_rank,
    })
}

fn comment_mode(mode: CommentViewMode) -> u8 {
    match mode {
        CommentViewMode::Traditional => 0,
        CommentViewMode::Realtime => 1,
    }
}

fn avatar_mode(mode: fishpi_sdk::preferences::AvatarViewMode) -> u8 {
    match mode {
        fishpi_sdk::preferences::AvatarViewMode::Original => 0,
        fishpi_sdk::preferences::AvatarViewMode::Static => 1,
    }
}

fn display_value(display: &DisplaySettings) -> Value {
    json!({
        "commentViewMode": comment_mode(display.comment_view_mode),
        "avatarViewMode": avatar_mode(display.avatar_view_mode),
        "skin": display.skin,
        "mobileSkin": display.mobile_skin,
    })
}

fn skins_value(catalog: &SkinCatalog) -> Value {
    json!({
        "list": catalog.list.iter().map(|skin| json!({
            "id": skin.id,
            "device": match &skin.device {
                fishpi_sdk::preferences::SkinDevice::Pc => "pc",
                fishpi_sdk::preferences::SkinDevice::Mobile => "mobile",
            },
            "name": skin.name,
            "description": skin.description,
            "previewURL": skin.preview_url,
            "order": skin.order,
        })).collect::<Vec<_>>(),
    })
}

fn list_mode(mode: ListViewMode) -> u8 {
    match mode {
        ListViewMode::Title => 0,
        ListViewMode::TitleAndSummary => 1,
    }
}

fn functions_value(functions: &FunctionSettings) -> Value {
    json!({
        "listPageSize": functions.list_page_size,
        "listViewMode": list_mode(functions.list_view_mode),
        "notifications": functions.notifications,
        "subscriptionEmail": functions.subscription_email,
        "keyboardShortcuts": functions.keyboard_shortcuts,
        "autoSubscribeOnReply": functions.auto_subscribe_on_reply,
        "externalLinkConfirmation": functions.external_link_confirmation,
        "chatImageBlur": functions.chat_image_blur,
        "indexRedirectURL": functions.index_redirect_url,
    })
}

fn locale_value(locale: &LocaleSettings) -> Value {
    json!({"language": locale.language, "timezone": locale.timezone})
}

fn locale_options_value(options: &LocaleOptions) -> Value {
    json!({
        "languages": options.languages,
        "timezones": options.timezones.iter().map(|zone| match zone {
            TimezoneOption::Named { id, name } => json!({"id": id, "name": name}),
            TimezoneOption::Id(id) => json!({"id": id, "name": Value::Null}),
        }).collect::<Vec<_>>(),
    })
}

fn personality_value(personality: &Personality) -> Value {
    json!({"mbti": personality.mbti})
}

fn personality_options_value(options: &PersonalityOptions) -> Value {
    json!({"types": options.types, "variants": options.variants})
}

fn profile_changes(map: &Map<String, Value>) -> NativeResult<ProfileChanges> {
    Ok(ProfileChanges {
        user_nickname: text_field(map, "userNickname")?,
        user_intro: text_field(map, "userIntro")?,
        user_url: text_field(map, "userURL")?,
    })
}

fn privacy_changes(map: &Map<String, Value>) -> NativeResult<PrivacyChanges> {
    Ok(PrivacyChanges {
        articles: bool_field(map, "articles")?,
        comments: bool_field(map, "comments")?,
        breezemoons: bool_field(map, "breezemoons")?,
        points: bool_field(map, "points")?,
        followers: bool_field(map, "followers")?,
        following_users: bool_field(map, "followingUsers")?,
        following_tags: bool_field(map, "followingTags")?,
        following_articles: bool_field(map, "followingArticles")?,
        watching_articles: bool_field(map, "watchingArticles")?,
        online: bool_field(map, "online")?,
        user_agent: bool_field(map, "userAgent")?,
        join_point_rank: bool_field(map, "joinPointRank")?,
        join_used_point_rank: bool_field(map, "joinUsedPointRank")?,
    })
}

fn display_changes(map: &Map<String, Value>) -> NativeResult<DisplayChanges> {
    let comment_view_mode = number_field(map, "commentViewMode")?
        .map(CommentViewMode::try_from)
        .transpose()
        .map_err(|_| NativeError::invalid("评论展示方式无效"))?;
    let avatar_view_mode = number_field(map, "avatarViewMode")?
        .map(fishpi_sdk::preferences::AvatarViewMode::try_from)
        .transpose()
        .map_err(|_| NativeError::invalid("头像展示方式无效"))?;
    Ok(DisplayChanges {
        comment_view_mode,
        avatar_view_mode,
        skin: text_field(map, "skin")?,
        mobile_skin: text_field(map, "mobileSkin")?,
    })
}

fn functions_changes(map: &Map<String, Value>) -> NativeResult<FunctionChanges> {
    let list_page_size = number_field(map, "listPageSize")?;
    let list_view_mode = number_field(map, "listViewMode")?
        .map(ListViewMode::try_from)
        .transpose()
        .map_err(|_| NativeError::invalid("列表展示方式无效"))?;
    Ok(FunctionChanges {
        list_page_size,
        list_view_mode,
        notifications: bool_field(map, "notifications")?,
        subscription_email: bool_field(map, "subscriptionEmail")?,
        keyboard_shortcuts: bool_field(map, "keyboardShortcuts")?,
        auto_subscribe_on_reply: bool_field(map, "autoSubscribeOnReply")?,
        external_link_confirmation: bool_field(map, "externalLinkConfirmation")?,
        chat_image_blur: bool_field(map, "chatImageBlur")?,
        index_redirect_url: text_field(map, "indexRedirectURL")?,
    })
}

fn locale_changes(map: &Map<String, Value>) -> NativeResult<LocaleChanges> {
    Ok(LocaleChanges {
        language: text_field(map, "language")?,
        timezone: text_field(map, "timezone")?,
    })
}

fn parse_changes(env: &mut JNIEnv, value: &JString) -> NativeResult<Map<String, Value>> {
    let raw = text(env, value)?;
    let parsed: Value = serde_json::from_str(&raw).map_err(|_| NativeError::invalid("设置内容无效"))?;
    object(parsed)
}

fn key(env: &mut JNIEnv, value: &JString) -> NativeResult<IdempotencyKey> {
    Ok(IdempotencyKey::new(&text(env, value)?)?)
}

call_session!(Java_dev_fishpi_mobile_data_PreferencesNative_overview, _e, owner, s => {
    let overview = s.preferences().overview().await?;
    Ok(json!({
        "profile": profile_value(&overview.profile),
        "privacy": {
            "articles": overview.privacy.articles,
            "comments": overview.privacy.comments,
            "breezemoons": overview.privacy.breezemoons,
            "points": overview.privacy.points,
            "followers": overview.privacy.followers,
            "followingUsers": overview.privacy.following_users,
            "followingTags": overview.privacy.following_tags,
            "followingArticles": overview.privacy.following_articles,
        },
        "display": display_value(&overview.display),
    }))
});

call_session!(Java_dev_fishpi_mobile_data_PreferencesNative_profile, _e, owner, s => {
    let profile = s.preferences().profile().await?;
    Ok(profile_value(&profile))
});

call_session!(Java_dev_fishpi_mobile_data_PreferencesNative_updateProfile, e, owner, s, key_value: jstr, changes: jstr => {
    let key = key(e, &key_value)?;
    let changes = profile_changes(&parse_changes(e, &changes)?)?;
    let profile = s.preferences().update_profile(&changes, &key).await?;
    Ok(profile_value(&profile))
});

call_session!(Java_dev_fishpi_mobile_data_PreferencesNative_tags, _e, owner, s => {
    let tags = s.preferences().personal_tags().await?;
    Ok(json!({"tags": tags.tags}))
});

call_session!(Java_dev_fishpi_mobile_data_PreferencesNative_replaceTags, e, owner, s, key_value: jstr, tags: jstr => {
    let key = key(e, &key_value)?;
    let tags = text(e, &tags)?;
    let saved = s
        .preferences()
        .replace_personal_tags(&fishpi_sdk::preferences::PersonalTags { tags }, &key)
        .await?;
    Ok(json!({"tags": saved.tags}))
});

call_session!(Java_dev_fishpi_mobile_data_PreferencesNative_qq, _e, owner, s => {
    let qq = s.preferences().private_qq().await?;
    Ok(json!({"qq": qq.qq}))
});

call_session!(Java_dev_fishpi_mobile_data_PreferencesNative_replaceQq, e, owner, s, key_value: jstr, qq: jstr => {
    let key = key(e, &key_value)?;
    let qq = text(e, &qq)?;
    let saved = s.preferences().replace_private_qq(&qq, &key).await?;
    Ok(json!({"qq": saved.qq}))
});

call_session!(Java_dev_fishpi_mobile_data_PreferencesNative_privacy, _e, owner, s => {
    let privacy = s.preferences().privacy().await?;
    Ok(privacy_value(&privacy))
});

call_session!(Java_dev_fishpi_mobile_data_PreferencesNative_updatePrivacy, e, owner, s, key_value: jstr, changes: jstr => {
    let key = key(e, &key_value)?;
    let changes = privacy_changes(&parse_changes(e, &changes)?)?;
    let privacy = s.preferences().update_privacy(&changes, &key).await?;
    Ok(privacy_value(&privacy))
});

call_session!(Java_dev_fishpi_mobile_data_PreferencesNative_location, _e, owner, s => {
    let location = s.preferences().location_visibility().await?;
    Ok(json!({"publicLocation": location.public_location}))
});

call_session!(Java_dev_fishpi_mobile_data_PreferencesNative_setLocation, e, owner, s, key_value: jstr, visible: flag => {
    let key = key(e, &key_value)?;
    let visible = visible != 0;
    let location = s
        .preferences()
        .set_location_visibility(visible, &key)
        .await?;
    Ok(json!({"publicLocation": location.public_location}))
});

call_session!(Java_dev_fishpi_mobile_data_PreferencesNative_display, _e, owner, s => {
    let display = s.preferences().display().await?;
    Ok(display_value(&display))
});

call_session!(Java_dev_fishpi_mobile_data_PreferencesNative_skins, _e, owner, s => {
    let skins = s.preferences().skins().await?;
    Ok(skins_value(&skins))
});

call_session!(Java_dev_fishpi_mobile_data_PreferencesNative_updateDisplay, e, owner, s, key_value: jstr, changes: jstr => {
    let key = key(e, &key_value)?;
    let changes = display_changes(&parse_changes(e, &changes)?)?;
    let display = s.preferences().update_display(&changes, &key).await?;
    Ok(display_value(&display))
});

call_session!(Java_dev_fishpi_mobile_data_PreferencesNative_functions, _e, owner, s => {
    let functions = s.preferences().functions().await?;
    Ok(functions_value(&functions))
});

call_session!(Java_dev_fishpi_mobile_data_PreferencesNative_updateFunctions, e, owner, s, key_value: jstr, changes: jstr => {
    let key = key(e, &key_value)?;
    let changes = functions_changes(&parse_changes(e, &changes)?)?;
    let functions = s.preferences().update_functions(&changes, &key).await?;
    Ok(functions_value(&functions))
});

call_session!(Java_dev_fishpi_mobile_data_PreferencesNative_locale, _e, owner, s => {
    let locale = s.preferences().locale().await?;
    Ok(locale_value(&locale))
});

call_session!(Java_dev_fishpi_mobile_data_PreferencesNative_localeOptions, _e, owner, s => {
    let options = s.preferences().locale_options().await?;
    Ok(locale_options_value(&options))
});

call_session!(Java_dev_fishpi_mobile_data_PreferencesNative_updateLocale, e, owner, s, key_value: jstr, changes: jstr => {
    let key = key(e, &key_value)?;
    let changes = locale_changes(&parse_changes(e, &changes)?)?;
    let locale = s.preferences().update_locale(&changes, &key).await?;
    Ok(locale_value(&locale))
});

call_session!(Java_dev_fishpi_mobile_data_PreferencesNative_personality, _e, owner, s => {
    let personality = s.preferences().personality().await?;
    Ok(personality_value(&personality))
});

call_session!(Java_dev_fishpi_mobile_data_PreferencesNative_personalityOptions, _e, owner, s => {
    let options = s.preferences().personality_options().await?;
    Ok(personality_options_value(&options))
});

call_session!(Java_dev_fishpi_mobile_data_PreferencesNative_setPersonality, e, owner, s, key_value: jstr, mbti: jstr => {
    let key = key(e, &key_value)?;
    let mbti = text(e, &mbti)?;
    let personality = s.preferences().set_personality(&mbti, &key).await?;
    Ok(personality_value(&personality))
});

call_session!(Java_dev_fishpi_mobile_data_PreferencesNative_avatar, _e, owner, s => {
    let avatar = s.preferences().avatar().await?;
    Ok(json!({"url": avatar.avatar_url}))
});

call_session!(Java_dev_fishpi_mobile_data_PreferencesNative_setAvatar, e, owner, s, key_value: jstr, url: jstr => {
    let key = key(e, &key_value)?;
    let url = text(e, &url)?;
    let avatar = s.preferences().set_avatar(&url, &key).await?;
    Ok(json!({"url": avatar.avatar_url}))
});

call_session!(Java_dev_fishpi_mobile_data_PreferencesNative_cardBackground, _e, owner, s => {
    let background = s.preferences().card_background().await?;
    Ok(json!({"url": background.card_bg}))
});

call_session!(Java_dev_fishpi_mobile_data_PreferencesNative_setCardBackground, e, owner, s, key_value: jstr, url: jstr => {
    let key = key(e, &key_value)?;
    let url = text(e, &url)?;
    let background = s.preferences().set_card_background(&url, &key).await?;
    Ok(json!({"url": background.card_bg}))
});
