use fishpi_sdk::{
    IdempotencyKey, Session,
    appearance::{
        AppearanceProduct, Entitlement, ProductKind, ShopOptions,
    },
    community::{PageRequest, PublicAuthor, TopicOrder},
    emoji_library::{
        AddedItem, DeleteGroupConfirmation, EmojiGroup, EmojiId, GroupKind, GroupSettings,
        ImageSource, ItemId, ItemSettings, LibraryPage, RemoveItemConfirmation,
    },
    medals::Medal,
    member_pages::{
        MajorContribution, MemberArticleFilter, ProfessionDefinition, ProfessionProfile,
        ProfessionState, PublicProfile, RewardKind, RewardStatus, VisibleProfession,
    },
    membership::{Benefits, MembershipExpiration, MembershipStatus},
    professions::{
        AccountProgress, ActionContribution, ExperienceRecord, LevelMilestone, OnboardingState,
        PrimaryState, PrivacyPreset, PrivacySettings, ProfessionPage, ProgressDetail, ProgressState,
        ProgressSummary, RankingEntry, Visibility,
    },
};
use serde_json::{Map, Value, json};

use std::sync::atomic::{AtomicU64, Ordering};
use std::time::{SystemTime, UNIX_EPOCH};

use crate::accounts::{NativeError, NativeResult};

static KEY_SEQUENCE: AtomicU64 = AtomicU64::new(1);

pub(crate) async fn call(
    s: &Session,
    method: &str,
    args: &serde_json::Value,
) -> Option<NativeResult<Value>> {
    Some(match method {
        "getUser" => get_user(s, args).await,
        "getUserProfile" => get_user_profile(s, args).await,
        "getUserArticles" => get_user_articles(s, args).await,
        "getUserBreezemoons" => get_user_breezemoons(s, args).await,
        "getUserMedals" => get_user_medals(s, args).await,
        "getUserPoints" => get_user_points(s, args).await,
        "getUserActivity" => get_user_activity(s, args).await,
        "getUserDailyState" => get_user_daily_state(s, args).await,
        "getUserProfession" => get_user_profession(s, args).await,
        "searchAtUsers" => search_at_users(s, args).await,
        "getMembership" => get_membership(s, args).await,
        "getEmojiGroups" => get_emoji_groups(s, args).await,
        "getEmojiGroupItems" => get_emoji_group_items(s, args).await,
        "getAppearanceItems" => get_appearance_items(s, args).await,
        "getAppearanceShop" => get_appearance_shop(s, args).await,
        "createEmojiGroup" => create_emoji_group(s, args).await,
        "updateEmojiGroup" => update_emoji_group(s, args).await,
        "deleteEmojiGroup" => delete_emoji_group(s, args).await,
        "addEmojiToGroup" => add_emoji_to_group(s, args).await,
        "addEmojiUrlToGroup" => add_emoji_url_to_group(s, args).await,
        "updateEmojiItem" => update_emoji_item(s, args).await,
        "removeEmojiFromGroup" => remove_emoji_from_group(s, args).await,
        "uploadEmojiUrl" => upload_emoji_url(s, args).await,
        "getProfessionMe" => get_profession_me(s, args).await,
        "getProfessionDetail" => get_profession_detail(s, args).await,
        "getProfessionRecords" => get_profession_records(s, args).await,
        "getProfessionRanking" => get_profession_ranking(s, args).await,
        _ => return None,
    })
}

async fn get_user(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &["username", "userName"])?;
    let name = match pick_text(&args, &["username", "userName"])? {
        Some(name) => name,
        None => s.profile().current().await?.user_name,
    };
    let profile = s.member_pages().profile(&name, false).await?;
    Ok(profile_json(&profile))
}

async fn get_user_profile(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &["username", "userName"])?;
    let name = match pick_text(&args, &["username", "userName"])? {
        Some(name) => name,
        None => s.profile().current().await?.user_name,
    };
    let profile = s.member_pages().profile(&name, true).await?;
    Ok(profile_json(&profile))
}

async fn get_user_articles(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &["username", "userName", "page"])?;
    let name = required_name(&args, &["username", "userName"])?;
    let page = page_request(&args, "page", 20)?;
    let data = s
        .member_pages()
        .articles(
            &name,
            MemberArticleFilter {
                sort: TopicOrder::Latest,
                kind: None,
                page,
            },
        )
        .await?;
    let items = data.list.iter().map(article_json).collect();
    Ok(list_json(items, data.pagination))
}

async fn get_user_breezemoons(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &["username", "userName", "page"])?;
    let name = required_name(&args, &["username", "userName"])?;
    let page = page_request(&args, "page", 20)?;
    let data = s.breezemoons().by_author(&name, page).await?;
    let items = data.list.iter().map(breezemoon_json).collect();
    Ok(list_json(items, data.pagination))
}

async fn get_user_medals(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &["username", "userName", "page"])?;
    let name = required_name(&args, &["username", "userName"])?;
    let page = page_request(&args, "page", 20)?;
    let data = s.member_pages().medals(&name, page).await?;
    let items = data.list.iter().map(medal_json).collect();
    Ok(list_json(items, data.pagination))
}

async fn get_user_points(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &["username", "userName"])?;
    let name = required_name(&args, &["username", "userName"])?;
    let profile = s.member_pages().profile(&name, false).await?;
    Ok(json!({
        "points": profile.user_point,
        "point": profile.user_point,
        "userName": profile.user_name
    }))
}

async fn get_user_activity(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &["username", "userName"])?;
    ensure_self(s, pick_text(&args, &["username", "userName"])?.as_deref()).await?;
    let status = s.points().checkin_status().await?;
    let reward = s.points().yesterday_reward().await?;
    Ok(json!({
        "checkedIn": status.checked_in,
        "liveness": status.liveness,
        "threshold": status.threshold,
        "streak": status.streak,
        "canCheckIn": !status.checked_in,
        "livenessRewarded": reward.claimed,
        "yesterdayReward": {
            "date": reward.date.yyyymmdd(),
            "amount": reward.amount,
            "claimed": reward.claimed,
            "claimable": reward.claimable
        }
    }))
}

async fn get_user_daily_state(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &["username", "userName"])?;
    ensure_self(s, pick_text(&args, &["username", "userName"])?.as_deref()).await?;
    let status = s.points().checkin_status().await?;
    let reward = s.points().yesterday_reward().await?;
    Ok(json!({
        "checkedIn": status.checked_in,
        "liveness": status.liveness,
        "threshold": status.threshold,
        "streak": status.streak,
        "canCheckIn": !status.checked_in,
        "livenessRewarded": reward.claimed,
        "yesterdayReward": {
            "date": reward.date.yyyymmdd(),
            "amount": reward.amount,
            "claimed": reward.claimed,
            "claimable": reward.claimable
        }
    }))
}

async fn get_user_profession(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &["username", "userName"])?;
    let name = required_name(&args, &["username", "userName"])?;
    let data = s.member_pages().professions(&name).await?;
    Ok(profession_profile_json(&data))
}

async fn search_at_users(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &["keyword", "prefix"])?;
    let keyword = match pick_text(&args, &["keyword", "prefix"])? {
        Some(keyword) => keyword,
        None => return Ok(json!({"list": []})),
    };
    if keyword.is_empty() {
        return Ok(json!({"list": []}));
    }
    if keyword.contains('@') {
        return Ok(json!({"list": []}));
    }
    let users = s.suggestions().users(&keyword).await?;
    let items: Vec<Value> = users.iter().map(author_json).collect();
    Ok(json!({"list": items}))
}

async fn get_membership(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &[])?;
    let status = s.membership().current().await?;
    Ok(match status {
        MembershipStatus::Inactive => json!({
            "active": false,
            "levelCode": "",
            "level": "",
            "expiration": {"kind": "inactive"},
            "expiresAt": Value::Null,
            "benefits": benefits_json(&Benefits::default())
        }),
        MembershipStatus::Active {
            level_code,
            expiration,
            config,
        } => {
            let (expiration, expires_at) = match expiration {
                MembershipExpiration::Permanent => (json!({"kind": "permanent"}), Value::Null),
                MembershipExpiration::AtMillis(value) => (
                    json!({"kind": "at", "atMillis": value.get()}),
                    json!(value.get()),
                ),
            };
            json!({
                "active": true,
                "levelCode": level_code,
                "level": level_code,
                "expiration": expiration,
                "expiresAt": expires_at,
                "benefits": benefits_json(&config)
            })
        }
    })
}

async fn get_emoji_groups(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &["page"])?;
    let page = library_page(&args, "page", 20)?;
    let data = s.emoji_library().groups(page).await?;
    let items = data.list.iter().map(emoji_group_json).collect();
    Ok(list_json(items, data.pagination))
}

async fn get_emoji_group_items(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &["group", "groupId", "page"])?;
    let page = library_page(&args, "page", 20)?;
    let wanted = pick_text(&args, &["group", "groupId"])?;
    let group = resolve_emoji_group(s, wanted.as_deref()).await?;
    let data = s.emoji_library().items(&group.id, page).await?;
    let items = data
        .list
        .iter()
        .map(|item| {
            json!({
                "id": item.id.as_str(),
                "emojiId": item.emoji_id.as_str(),
                "name": item.name,
                "sort": item.sort,
                "url": item.url,
                "groupId": group.id.as_str(),
                "groupName": group.name
            })
        })
        .collect();
    Ok(list_json(items, data.pagination))
}

async fn get_appearance_items(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &[])?;
    let data = s.appearance().inventory().await?;
    let items: Vec<Value> = data.list.iter().map(entitlement_json).collect();
    Ok(json!({
        "list": items,
        "serverNow": data.server_now,
        "balance": data.balance,
        "mountId": data.mount_id
    }))
}

async fn get_appearance_shop(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &[])?;
    let items = s
        .appearance_shop()
        .catalog(ShopOptions {
            include_vip_weekly: true,
            include_red_packet_skins: true,
        })
        .await?;
    let items: Vec<Value> = items.iter().map(appearance_product_json).collect();
    Ok(json!({"list": items}))
}

async fn get_profession_me(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &[])?;
    let data = s
        .professions()
        .overview(ProfessionPage::new(1, 20)?)
        .await?;
    Ok(account_progress_json(&data))
}

async fn get_profession_detail(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &["id", "professionId"])?;
    let id = required_profession_id(&args, &["id", "professionId"])?;
    let data = s.professions().detail(&id).await?;
    Ok(progress_detail_json(&data))
}

async fn get_profession_records(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &["id", "professionId", "page", "size"])?;
    let id = required_profession_id(&args, &["id", "professionId"])?;
    let page = profession_page(&args)?;
    let data = s.professions().recent_records(&id, page).await?;
    let items = data.list.iter().map(experience_json).collect();
    Ok(list_json(items, data.pagination))
}

async fn get_profession_ranking(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &["id", "professionId", "page", "size"])?;
    let id = required_profession_id(&args, &["id", "professionId"])?;
    let page = profession_page(&args)?;
    let data = s.professions().ranking(&id, page).await?;
    let items = data.list.iter().map(ranking_json).collect();
    Ok(list_json(items, data.pagination))
}

async fn create_emoji_group(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &["name", "sort"])?;
    let settings = group_settings(&args)?;
    let group = s
        .emoji_library()
        .create_group(&settings, &new_key()?)
        .await?;
    Ok(emoji_group_json(&group))
}

async fn update_emoji_group(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &["groupId", "id", "name", "sort"])?;
    let group = resolve_emoji_group(s, Some(&required_text(&args, &["groupId", "id"])?)).await?;
    let settings = group_settings(&args)?;
    let updated = s
        .emoji_library()
        .update_group(&group.id, &settings, &new_key()?)
        .await?;
    Ok(emoji_group_json(&updated))
}

async fn delete_emoji_group(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &["groupId", "id"])?;
    let group = resolve_emoji_group(s, Some(&required_text(&args, &["groupId", "id"])?)).await?;
    if matches!(group.kind, GroupKind::All) {
        return Err(NativeError::invalid("不允许删除全部分组"));
    }
    let receipt = s
        .emoji_library()
        .delete_group(
            &group.id,
            DeleteGroupConfirmation::DeleteGroupAndMemberships,
            &new_key()?,
        )
        .await?;
    Ok(json!({"id": receipt.id.as_str(), "deleted": receipt.deleted}))
}

async fn add_emoji_to_group(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(
        &args,
        &["groupId", "id", "emojiId", "name", "sort"],
    )?;
    let group = resolve_emoji_group(s, Some(&required_text(&args, &["groupId", "id"])?)).await?;
    if matches!(group.kind, GroupKind::All) {
        return Err(NativeError::invalid("只能向自定义表情分组添加表情"));
    }
    let emoji = EmojiId::try_from(required_text(&args, &["emojiId"])?)
        .map_err(|_| NativeError::invalid("表情 ID 无效"))?;
    let settings = item_settings(&args)?;
    let receipt = s
        .emoji_library()
        .add_to_group(
            &group.id,
            ImageSource::Existing { emoji_id: &emoji },
            &settings,
            &new_key()?,
        )
        .await?;
    Ok(added_item_json(&receipt))
}

async fn add_emoji_url_to_group(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &["groupId", "id", "url", "name", "sort"])?;
    let group = resolve_emoji_group(s, Some(&required_text(&args, &["groupId", "id"])?)).await?;
    if matches!(group.kind, GroupKind::All) {
        return Err(NativeError::invalid("只能向自定义表情分组添加表情"));
    }
    let url = required_text(&args, &["url"])?;
    let settings = item_settings(&args)?;
    let receipt = s
        .emoji_library()
        .add_to_group(
            &group.id,
            ImageSource::Url { url: &url },
            &settings,
            &new_key()?,
        )
        .await?;
    Ok(added_item_json(&receipt))
}

async fn update_emoji_item(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(
        &args,
        &["groupId", "id", "emojiId", "itemId", "name", "sort"],
    )?;
    let group = resolve_emoji_group(s, Some(&required_text(&args, &["groupId", "id"])?)).await?;
    let item = ItemId::try_from(required_text(&args, &["emojiId", "itemId"])?)
        .map_err(|_| NativeError::invalid("表情条目 ID 无效"))?;
    let settings = item_settings(&args)?;
    let receipt = s
        .emoji_library()
        .update_item(&group.id, &item, &settings, &new_key()?)
        .await?;
    Ok(added_item_json(&receipt))
}

async fn remove_emoji_from_group(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &["groupId", "id", "emojiId", "itemId"])?;
    let group = resolve_emoji_group(s, Some(&required_text(&args, &["groupId", "id"])?)).await?;
    let item = ItemId::try_from(required_text(&args, &["emojiId", "itemId"])?)
        .map_err(|_| NativeError::invalid("表情条目 ID 无效"))?;
    let confirmation = match group.kind {
        GroupKind::Custom => RemoveItemConfirmation::FromCustomGroupOnly,
        GroupKind::All => RemoveItemConfirmation::FromAllMyGroups,
    };
    let receipt = s
        .emoji_library()
        .remove_item(&group, &item, confirmation, &new_key()?)
        .await?;
    Ok(json!({
        "id": receipt.id.as_str(),
        "groupId": receipt.group_id.as_str(),
        "deleted": receipt.deleted
    }))
}

async fn upload_emoji_url(s: &Session, args: &Value) -> NativeResult<Value> {
    let args = object(args)?;
    check_keys(&args, &["url", "name", "sort"])?;
    let url = required_text(&args, &["url"])?;
    let settings = item_settings(&args)?;
    let receipt = s
        .emoji_library()
        .register_image(&url, &settings, &new_key()?)
        .await?;
    Ok(added_item_json(&receipt))
}

fn new_key() -> NativeResult<IdempotencyKey> {
    let stamp = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|duration| duration.as_nanos())
        .unwrap_or_default();
    let sequence = KEY_SEQUENCE.fetch_add(1, Ordering::Relaxed);
    IdempotencyKey::new(&format!("plugin-{stamp:x}-{sequence:x}"))
        .map_err(|_| NativeError::internal())
}

fn group_settings(args: &Map<String, Value>) -> NativeResult<GroupSettings> {
    Ok(GroupSettings {
        name: required_text(args, &["name"])?,
        sort: sort_value(args)?,
    })
}

fn item_settings(args: &Map<String, Value>) -> NativeResult<ItemSettings> {
    Ok(ItemSettings {
        name: pick_text(args, &["name"])?.filter(|name| !name.is_empty()),
        sort: sort_value(args)?,
    })
}

fn sort_value(args: &Map<String, Value>) -> NativeResult<Option<i32>> {
    pick_number(args, &["sort"])?
        .map(|value| {
            i32::try_from(value).map_err(|_| NativeError::invalid("排序值超出范围"))
        })
        .transpose()
}

fn added_item_json(receipt: &AddedItem) -> Value {
    json!({
        "groupId": receipt.group_id.as_str(),
        "id": receipt.item.id.as_str(),
        "emojiId": receipt.item.emoji_id.as_str(),
        "name": receipt.item.name,
        "sort": receipt.item.sort,
        "url": receipt.item.url
    })
}

fn object(args: &Value) -> NativeResult<Map<String, Value>> {
    args.as_object()
        .cloned()
        .ok_or_else(|| NativeError::invalid("插件调用参数必须是对象"))
}

fn check_keys(args: &Map<String, Value>, allowed: &[&str]) -> NativeResult<()> {
    if args
        .keys()
        .any(|key| !allowed.contains(&key.as_str()))
    {
        return Err(NativeError::invalid("插件调用参数包含未知字段"));
    }
    Ok(())
}

fn pick_text(args: &Map<String, Value>, keys: &[&str]) -> NativeResult<Option<String>> {
    let mut found: Option<(String, String)> = None;
    for key in keys {
        let Some(value) = args.get(*key) else {
            continue;
        };
        if value.is_null() {
            continue;
        }
        let Value::String(text) = value else {
            return Err(NativeError::invalid("插件调用参数类型应为字符串"));
        };
        let text = text.trim();
        if text.is_empty() {
            return Err(NativeError::invalid("插件调用字符串参数不能为空"));
        }
        if let Some((previous, _)) = &found {
            if previous != text {
                return Err(NativeError::invalid("插件调用参数相互冲突"));
            }
        } else {
            found = Some((text.to_owned(), key.to_string()));
        }
    }
    Ok(found.map(|(text, _)| text))
}

fn required_text(args: &Map<String, Value>, keys: &[&str]) -> NativeResult<String> {
    pick_text(args, keys)?.ok_or_else(|| NativeError::invalid("插件调用缺少必填字符串参数"))
}

fn required_name(args: &Map<String, Value>, keys: &[&str]) -> NativeResult<String> {
    let name = required_text(args, keys)?;
    if name.chars().count() > 80 {
        return Err(NativeError::invalid("用户名长度超过限制"));
    }
    if name
        .chars()
        .any(|c| c.is_control() || c.is_whitespace() || matches!(c, '/' | '\\' | '?' | '#'))
    {
        return Err(NativeError::invalid("用户名包含非法字符"));
    }
    Ok(name)
}

fn required_profession_id(args: &Map<String, Value>, keys: &[&str]) -> NativeResult<String> {
    let mut found: Option<String> = None;
    for key in keys {
        let Some(value) = args.get(*key) else {
            continue;
        };
        if value.is_null() {
            continue;
        }
        let text = match value {
            Value::String(text) => text.trim().to_owned(),
            Value::Number(number) => number
                .as_u64()
                .ok_or_else(|| NativeError::invalid("职业标识必须是数字 ID"))?
                .to_string(),
            _ => return Err(NativeError::invalid("职业标识必须是数字 ID")),
        };
        if text.is_empty() {
            return Err(NativeError::invalid("职业标识必须是数字 ID"));
        }
        if let Some(previous) = &found {
            if previous != &text {
                return Err(NativeError::invalid("插件调用参数相互冲突"));
            }
        } else {
            found = Some(text);
        }
    }
    let id = found.ok_or_else(|| NativeError::invalid("缺少职业标识"))?;
    if !(1..=19).contains(&id.len()) || !id.bytes().all(|byte| byte.is_ascii_digit()) {
        return Err(NativeError::invalid("职业标识必须是数字 ID"));
    }
    Ok(id)
}

fn pick_number(args: &Map<String, Value>, keys: &[&str]) -> NativeResult<Option<u64>> {
    let mut found = None;
    for key in keys {
        let Some(value) = args.get(*key) else {
            continue;
        };
        if value.is_null() {
            continue;
        }
        let number = value
            .as_u64()
            .or_else(|| {
                value.as_f64().and_then(|number| {
                    (number.is_finite()
                        && number >= 0.0
                        && number.fract() == 0.0
                        && number <= u64::MAX as f64)
                        .then_some(number as u64)
                })
            })
            .ok_or_else(|| NativeError::invalid("插件调用参数类型应为非负整数"))?;
        if let Some(previous) = found {
            if previous != number {
                return Err(NativeError::invalid("插件调用参数相互冲突"));
            }
        } else {
            found = Some(number);
        }
    }
    Ok(found)
}

fn page_request(args: &Map<String, Value>, key: &str, size: u8) -> NativeResult<PageRequest> {
    let number = pick_number(args, &[key])?.unwrap_or(1);
    if !(1..=42_949_672).contains(&number) {
        return Err(NativeError::invalid("分页页码超出允许范围"));
    }
    Ok(PageRequest::new(number as u32, size)?)
}

fn profession_page(args: &Map<String, Value>) -> NativeResult<ProfessionPage> {
    let page = pick_number(args, &["page"])?.unwrap_or(1);
    let size = pick_number(args, &["size"])?.unwrap_or(20);
    if !(1..=50).contains(&size) {
        return Err(NativeError::invalid("分页大小必须为 1 至 50"));
    }
    Ok(ProfessionPage::new(page, size as u8)?)
}

fn library_page(args: &Map<String, Value>, key: &str, size: u8) -> NativeResult<LibraryPage> {
    let number = pick_number(args, &[key])?.unwrap_or(1);
    if !(1..=42_949_672).contains(&number) {
        return Err(NativeError::invalid("分页页码超出允许范围"));
    }
    Ok(LibraryPage::new(number, size)?)
}

async fn ensure_self(s: &Session, name: Option<&str>) -> NativeResult<()> {
    let Some(name) = name else {
        return Ok(());
    };
    let me = s.profile().current().await?;
    if me.user_name != name {
        return Err(NativeError::invalid("只能查询本人的活跃数据"));
    }
    Ok(())
}

async fn resolve_emoji_group(s: &Session, wanted: Option<&str>) -> NativeResult<EmojiGroup> {
    let mut page = 1u64;
    let mut first: Option<EmojiGroup> = None;
    let mut all_group: Option<EmojiGroup> = None;
    loop {
        let data = s
            .emoji_library()
            .groups(LibraryPage::new(page, 50)?)
            .await?;
        if first.is_none() {
            first = data.list.first().cloned();
        }
        if all_group.is_none() {
            all_group = data
                .list
                .iter()
                .find(|group| matches!(group.kind, GroupKind::All))
                .cloned();
        }
        if let Some(wanted) = wanted {
            if let Some(group) = data
                .list
                .iter()
                .find(|group| group.id.as_str() == wanted || group.name == wanted)
            {
                return Ok(group.clone());
            }
        } else {
            return all_group
                .or(first)
                .ok_or_else(|| NativeError::invalid("当前账号没有可用的表情分组"));
        }
        if page >= data.pagination.page_count || data.list.is_empty() {
            break;
        }
        page += 1;
    }
    Err(NativeError::invalid("未找到指定的表情分组"))
}

fn list_json(items: Vec<Value>, pagination: fishpi_sdk::Pagination) -> Value {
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

fn author_json(author: &PublicAuthor) -> Value {
    json!({
        "id": author.id,
        "userName": author.user_name,
        "userNickname": author.user_nickname,
        "userAvatarURL": author.user_avatar_url,
        "nickname": author.user_nickname,
        "avatar": author.user_avatar_url,
        "name": author.user_nickname
    })
}

fn profile_json(profile: &PublicProfile) -> Value {
    json!({
        "id": profile.id,
        "userId": profile.id,
        "userName": profile.user_name,
        "username": profile.user_name,
        "userNickname": profile.user_nickname,
        "name": profile.user_nickname,
        "nickname": profile.user_nickname,
        "userAvatarURL": profile.avatar_url,
        "avatar": profile.avatar_url,
        "userIntro": profile.user_intro,
        "intro": profile.user_intro,
        "userURL": profile.homepage,
        "url": profile.homepage,
        "userRole": profile.user_role,
        "userRoleId": profile.user_role_id,
        "cardBg": profile.card_bg,
        "userPoint": profile.user_point,
        "points": profile.user_point,
        "onlineMinute": profile.online_minute,
        "onlineMinutes": profile.online_minute,
        "userLatestLoginTime": profile.user_latest_login_time
    })
}

fn article_json(article: &fishpi_sdk::community::ArticleSummary) -> Value {
    let stick = article.stick.as_ref().map(|stick| {
        json!({
            "active": stick.active,
            "permanent": stick.permanent,
            "expiresAt": stick.expires_at
        })
    });
    json!({
        "id": article.id,
        "articleId": article.id,
        "title": article.title,
        "preview": article.preview,
        "tags": article.tags,
        "type": article.article_type,
        "anonymous": article.anonymous,
        "author": author_json(&article.author),
        "permalink": article.permalink,
        "createdAt": article.created_at,
        "time": article.created_at,
        "updatedAt": article.updated_at,
        "commentCount": article.comment_count,
        "viewCount": article.view_count,
        "perfect": article.perfect,
        "stick": stick
    })
}

fn breezemoon_json(item: &fishpi_sdk::breezemoons::Breezemoon) -> Value {
    json!({
        "id": item.id,
        "content": item.content,
        "contentHtml": item.content_html,
        "createdAt": item.created_at,
        "time": item.created_at,
        "updatedAt": item.updated_at,
        "author": author_json(&item.author)
    })
}

fn medal_json(medal: &Medal) -> Value {
    json!({
        "id": medal.id.as_str(),
        "medalId": medal.id.as_str(),
        "name": medal.name,
        "description": medal.description,
        "type": medal.kind,
        "order": medal.order,
        "expiresAt": medal.expires_at
    })
}

fn benefits_json(benefits: &Benefits) -> Value {
    json!({
        "bold": benefits.bold,
        "underline": benefits.underline,
        "color": benefits.color,
        "autoCheckin": benefits.auto_checkin,
        "checkinCard": benefits.checkin_card,
        "metal": benefits.metal,
        "jointVip": benefits.joint_vip
    })
}

fn emoji_group_json(group: &EmojiGroup) -> Value {
    let kind = match &group.kind {
        GroupKind::Custom => "custom",
        GroupKind::All => "all",
    };
    json!({
        "id": group.id.as_str(),
        "groupId": group.id.as_str(),
        "name": group.name,
        "sort": group.sort,
        "type": kind
    })
}

fn entitlement_json(item: &Entitlement) -> Value {
    json!({
        "productId": item.product_id,
        "expiresAt": item.expires_at
    })
}

fn appearance_product_json(product: &AppearanceProduct) -> Value {
    let kind = match &product.kind {
        ProductKind::Bubble => "bubble",
        ProductKind::Frame => "frame",
        ProductKind::Mount => "mount",
        ProductKind::RedPacket => "redPacket",
    };
    json!({
        "id": product.id,
        "productId": product.id,
        "kind": kind,
        "type": kind,
        "styleId": product.style_id,
        "name": product.name,
        "version": product.version,
        "price7": product.price7,
        "price30": product.price30,
        "enabled": product.enabled,
        "revision": product.revision,
        "vipIncluded": product.vip_included
    })
}

fn profession_definition_json(definition: &ProfessionDefinition) -> Value {
    json!({
        "professionId": definition.profession_id,
        "professionCode": definition.profession_code,
        "displayName": definition.display_name,
        "shortName": definition.short_name,
        "description": definition.description,
        "iconUrl": definition.icon_url
    })
}

fn visible_rank_json(rank: &fishpi_sdk::member_pages::VisibleRank) -> Value {
    json!({
        "rank": rank.rank,
        "totalUsers": rank.total_users,
        "surpassedPercent": rank.surpassed_percent
    })
}

fn profession_level_json(level: &fishpi_sdk::member_pages::ProfessionLevel) -> Value {
    json!({
        "levelCode": level.level_code,
        "levelName": level.level_name,
        "totalExperience": level.total_experience,
        "requiredExperience": level.required_experience,
        "rarity": level.rarity.as_ref().map(visible_rank_json)
    })
}

fn visible_profession_json(item: &VisibleProfession) -> Value {
    let mut value = profession_definition_json(&item.definition);
    match &item.state {
        ProfessionState::Selected => {
            value["state"] = json!("SELECTED");
        }
        ProfessionState::Active(level) => {
            value["state"] = json!("ACTIVE");
            value["level"] = profession_level_json(level);
        }
        ProfessionState::Retired(level) => {
            value["state"] = json!("RETIRED");
            value["level"] = profession_level_json(level);
        }
    }
    value
}

fn contribution_stats_json(stats: &fishpi_sdk::member_pages::ContributionStats) -> Value {
    json!({
        "professionId": stats.profession_id,
        "eventCount": stats.event_count,
        "lastOccurredAt": stats.last_occurred_at,
        "experienceSum": stats.experience_sum
    })
}

fn major_contribution_json(item: &MajorContribution) -> Value {
    let mut value = contribution_stats_json(&item.stats);
    value["actionCode"] = json!(item.action_code);
    value
}

fn profession_profile_json(profile: &ProfessionProfile) -> Value {
    json!({
        "primaryProfession": profile.primary_profession.as_ref().map(visible_profession_json),
        "professions": profile.professions.as_ref().map(|items| {
            items.iter().map(visible_profession_json).collect::<Vec<_>>()
        }),
        "majorContributions": profile.major_contributions.as_ref().map(|items| {
            items.iter().map(major_contribution_json).collect::<Vec<_>>()
        }),
        "contributionStats": profile.contribution_stats.as_ref().map(|items| {
            items.iter().map(contribution_stats_json).collect::<Vec<_>>()
        }),
        "activityFeed": profile.activity_feed.as_ref().map(|items| {
            items.iter().map(profession_activity_json).collect::<Vec<_>>()
        }),
        "levelHistory": profile.level_history.as_ref().map(|items| {
            items.iter().map(level_change_json).collect::<Vec<_>>()
        }),
        "rewards": profile.rewards.as_ref().map(|items| {
            items.iter().map(profession_reward_json).collect::<Vec<_>>()
        }),
        "ranking": profile.ranking.as_ref().map(|items| {
            items.iter().map(ranked_profession_json).collect::<Vec<_>>()
        })
    })
}

fn profession_activity_json(item: &fishpi_sdk::member_pages::ProfessionActivity) -> Value {
    json!({
        "professionId": item.profession_id,
        "actionCode": item.action_code,
        "sourceDescription": item.source_description,
        "occurredAt": item.occurred_at,
        "experienceDelta": item.experience_delta
    })
}

fn level_change_json(item: &fishpi_sdk::member_pages::LevelChange) -> Value {
    json!({
        "professionId": item.profession_id,
        "beforeLevelCode": item.before_level_code,
        "afterLevelCode": item.after_level_code,
        "occurredAt": item.occurred_at
    })
}

fn profession_reward_json(item: &fishpi_sdk::member_pages::ProfessionReward) -> Value {
    let reward_type = match &item.reward_type {
        RewardKind::Point => "POINT",
        RewardKind::Medal => "MEDAL",
    };
    let status = match &item.status {
        RewardStatus::Pending => "PENDING",
        RewardStatus::Granted => "GRANTED",
        RewardStatus::Revoked => "REVOKED",
    };
    json!({
        "professionId": item.profession_id,
        "levelCode": item.level_code,
        "rewardCode": item.reward_code,
        "rewardType": reward_type,
        "status": status,
        "grantedAt": item.granted_at
    })
}

fn ranked_profession_json(item: &fishpi_sdk::member_pages::RankedProfession) -> Value {
    json!({
        "professionId": item.profession_id,
        "rank": item.ranking.rank,
        "totalUsers": item.ranking.total_users,
        "surpassedPercent": item.ranking.surpassed_percent
    })
}

fn visibility_wire(value: &Visibility) -> &'static str {
    match value {
        Visibility::Public => "PUBLIC",
        Visibility::LoggedIn => "LOGGED_IN",
        Visibility::SelfOnly => "SELF",
        Visibility::Hidden => "HIDDEN",
    }
}

fn privacy_json(privacy: &PrivacySettings) -> Value {
    let preset = match &privacy.privacy_preset {
        PrivacyPreset::AllPublic => "ALL_PUBLIC",
        PrivacyPreset::LevelOnly => "LEVEL_ONLY",
        PrivacyPreset::PrimaryOnly => "PRIMARY_ONLY",
        PrivacyPreset::SelfOnly => "SELF_ONLY",
        PrivacyPreset::FullyHidden => "FULLY_HIDDEN",
        PrivacyPreset::Custom => "CUSTOM",
    };
    let modules = &privacy.module_visibility;
    json!({
        "privacyPreset": preset,
        "moduleVisibility": {
            "primaryProfession": visibility_wire(&modules.primary_profession),
            "allProfessions": visibility_wire(&modules.all_professions),
            "experience": visibility_wire(&modules.experience),
            "rarity": visibility_wire(&modules.rarity),
            "majorContributions": visibility_wire(&modules.major_contributions),
            "contributionStats": visibility_wire(&modules.contribution_stats),
            "activityFeed": visibility_wire(&modules.activity_feed),
            "levelHistory": visibility_wire(&modules.level_history),
            "rewards": visibility_wire(&modules.rewards),
            "ranking": visibility_wire(&modules.ranking)
        }
    })
}

fn profession_progress_json(progress: &fishpi_sdk::professions::ProfessionProgress) -> Value {
    let state = match &progress.state {
        ProgressState::Active => "ACTIVE",
        ProgressState::Retired => "RETIRED",
    };
    json!({
        "professionId": progress.definition.profession_id,
        "professionCode": progress.definition.profession_code,
        "displayName": progress.definition.display_name,
        "shortName": progress.definition.short_name,
        "description": progress.definition.description,
        "iconUrl": progress.definition.icon_url,
        "state": state,
        "totalExperience": progress.total_experience,
        "levelCode": progress.level_code,
        "levelName": progress.level_name,
        "requiredExperience": progress.required_experience
    })
}

fn progress_summary_json(item: &ProgressSummary) -> Value {
    let mut value = profession_progress_json(&item.progress);
    value["levelDescription"] = json!(item.level_description);
    value
}

fn account_progress_json(data: &AccountProgress) -> Value {
    let state = &data.state;
    let onboarding = match &state.onboarding_state {
        OnboardingState::Undecided => "UNDECIDED",
        OnboardingState::Skipped => "SKIPPED",
        OnboardingState::Selected => "SELECTED",
    };
    let primary_state = match &state.primary_profession_state {
        PrimaryState::None => "NONE",
        PrimaryState::Active => "ACTIVE",
        PrimaryState::Retired => "RETIRED",
        PrimaryState::Deleted => "DELETED",
    };
    let items: Vec<Value> = data.list.iter().map(progress_summary_json).collect();
    let mut value = list_json(items, data.pagination);
    value["onboardingState"] = json!(onboarding);
    value["primaryProfessionId"] = json!(state.primary_profession_id);
    value["primaryProfessionState"] = json!(primary_state);
    value["privacy"] = privacy_json(&state.privacy);
    value
}

fn level_milestone_json(item: &LevelMilestone) -> Value {
    json!({
        "levelCode": item.level_code,
        "sortOrder": item.sort_order,
        "requiredExperience": item.required_experience,
        "displayName": item.display_name,
        "shortName": item.short_name,
        "description": item.description,
        "achievementDescription": item.achievement_description,
        "topLevel": item.top_level
    })
}

fn action_contribution_json(item: &ActionContribution) -> Value {
    json!({
        "actionCode": item.action_code,
        "experienceSum": item.experience_sum,
        "eventCount": item.event_count,
        "lastOccurredAt": item.last_occurred_at
    })
}

fn progress_detail_json(data: &ProgressDetail) -> Value {
    json!({
        "profession": profession_progress_json(&data.profession),
        "levels": data.levels.iter().map(level_milestone_json).collect::<Vec<_>>(),
        "contributions": data.contributions.iter().map(action_contribution_json).collect::<Vec<_>>()
    })
}

fn experience_json(item: &ExperienceRecord) -> Value {
    json!({
        "actionCode": item.action_code,
        "experienceDelta": item.experience_delta,
        "beforeExperience": item.before_experience,
        "afterExperience": item.after_experience,
        "beforeLevelCode": item.before_level_code,
        "afterLevelCode": item.after_level_code,
        "occurredAt": item.occurred_at,
        "time": item.occurred_at
    })
}

fn ranking_json(item: &RankingEntry) -> Value {
    json!({
        "rank": item.rank,
        "userName": item.user_name,
        "userNickname": item.user_nickname,
        "userAvatarURL": item.user_avatar_url,
        "nickname": item.user_nickname,
        "avatar": item.user_avatar_url,
        "professionId": item.profession_id,
        "professionCode": item.profession_code,
        "professionName": item.profession_name,
        "levelCode": item.level_code,
        "levelName": item.level_name,
        "totalExperience": item.total_experience
    })
}