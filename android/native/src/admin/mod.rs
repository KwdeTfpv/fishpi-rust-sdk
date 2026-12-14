use crate::accounts::{NativeError, NativeResult, text};
use fishpi_sdk::{
    IdempotencyKey, Pagination,
    admin::{
        AdminPagination,
        content::{
            ModerationStatus,
            articles::{
                ArticleCreation, ArticleEdit, ArticleFields, ArticleFilter, ArticleKind,
                ArticleStatus, ChapterNumber,
            },
            breezemoons::{BreezemoonEdit, BreezemoonFilter},
            comments::{CommentEdit, CommentFilter, CommentVisibility},
            milestones::MilestoneEdit,
            repeater::RepeaterEntry,
            reports::{ReportDataType, ReportFilter, ReportStatus},
        },
        site_security::AddressAction,
        taxonomy::domains::{DomainOptions, DomainUpdate, NewDomain},
        taxonomy::tags::TagUpdate,
    },
};
use jni::sys::jint;
use serde_json::{Value, json};
use std::net::IpAddr;
use std::num::{NonZeroU32, NonZeroU64};

fn page_arg(p: jint) -> NativeResult<NonZeroU32> {
    let page: u32 = p
        .try_into()
        .map_err(|_| NativeError::invalid("页码无效"))?;
    NonZeroU32::new(page).ok_or_else(|| NativeError::invalid("页码无效"))
}

fn listing_value(rows: Vec<Value>, pagination: Pagination, page: NonZeroU32) -> NativeResult<Value> {
    if pagination.p != u64::from(page.get()) {
        return Err(NativeError::protocol("列表分页不一致"));
    }
    Ok(json!({
        "rows": rows,
        "page": pagination.p,
        "hasMore": pagination.p < pagination.page_count,
    }))
}

fn admin_page_value(rows: Vec<Value>, pagination: AdminPagination) -> Value {
    json!({
        "rows": rows,
        "page": pagination.page,
        "total": pagination.total,
        "totalPages": pagination.total_pages,
    })
}

fn report_status(value: &str) -> NativeResult<ReportStatus> {
    match value.trim() {
        "" | "pending" => Ok(ReportStatus::Pending),
        "all" => Ok(ReportStatus::All),
        "handled" => Ok(ReportStatus::Handled),
        "ignored" => Ok(ReportStatus::Ignored),
        _ => Err(NativeError::invalid("举报状态无效")),
    }
}

fn report_data_type(value: jint) -> NativeResult<Option<ReportDataType>> {
    match value {
        -1 => Ok(None),
        0 => Ok(Some(ReportDataType::Article)),
        1 => Ok(Some(ReportDataType::Comment)),
        2 => Ok(Some(ReportDataType::User)),
        3 => Ok(Some(ReportDataType::ChatMessage)),
        4 => Ok(Some(ReportDataType::Repeater)),
        _ => Err(NativeError::invalid("举报目标类型无效")),
    }
}

fn task_status(value: fishpi_sdk::admin::tasks::TaskStatus) -> &'static str {
    use fishpi_sdk::admin::tasks::TaskStatus;
    match value {
        TaskStatus::Queued => "queued",
        TaskStatus::Running => "running",
        TaskStatus::Succeeded => "succeeded",
        TaskStatus::Failed => "failed",
        TaskStatus::Partial => "partial",
        TaskStatus::Unknown => "unknown",
    }
}

fn task_kind(value: fishpi_sdk::admin::tasks::TaskKind) -> &'static str {
    use fishpi_sdk::admin::tasks::TaskKind;
    match value {
        TaskKind::Ip => "ip",
        TaskKind::Switches => "switches",
        TaskKind::ReindexOne => "reindexOne",
        TaskKind::ReindexAll => "reindexAll",
    }
}

fn submission_value(submission: fishpi_sdk::admin::tasks::Submission) -> Value {
    use fishpi_sdk::admin::tasks::Submission;
    match submission {
        Submission::Accepted {
            task_id,
            triggered_at,
            replayed,
        } => json!({
            "accepted": true,
            "taskId": task_id,
            "triggeredAt": triggered_at,
            "replayed": replayed,
        }),
        Submission::LegacyUnverified => json!({
            "accepted": false,
            "taskId": null,
            "triggeredAt": null,
            "replayed": false,
        }),
    }
}

fn report_value(report: &fishpi_sdk::admin::content::reports::Report) -> Value {
    json!({
        "id": report.o_id,
        "reporterId": report.report_user_id,
        "reporterName": report.reporter_name,
        "reporterNickname": report.reporter_nickname,
        "targetId": report.report_data_id,
        "targetTypeLabel": report.report_data_type_label,
        "reasonLabel": report.report_type_label,
        "memo": report.report_memo,
        "createdAt": report.created_at,
        "targetType": report.report_data_type,
        "reason": report.report_type,
        "handled": report.report_handled,
        "own": report.is_own_report,
        "target": {
            "id": report.target.id,
            "type": report.target.data_type,
            "exists": report.target.exists,
            "title": report.target.title,
            "snippet": report.target.snippet,
            "url": report.target.url,
            "status": report.target.status,
            "statusLabel": report.target.status_label,
            "removable": report.target.removable,
            "revoked": report.target.revoked,
        },
    })
}

fn operation_value(op: &fishpi_sdk::admin::audit::Operation) -> Value {
    json!({
        "id": op.o_id,
        "userId": op.operation_user_id,
        "userName": op.operation_user_name,
        "userNickname": op.operation_user_nickname,
        "code": op.operation_code,
        "codeLabel": op.operation_code_label,
        "targetType": op.target_type,
        "dataId": op.operation_data_id,
        "created": op.operation_created,
        "ip": op.operation_ip,
        "ua": op.operation_ua,
    })
}

fn capabilities_value(c: &fishpi_sdk::admin::console::Capabilities) -> Value {
    json!({
        "userId": c.user_id,
        "userName": c.user_name,
        "userNickname": c.user_nickname,
        "avatarUrl": c.avatar_url,
        "roleId": c.role_id,
        "roleName": c.role_name,
        "canAccessAdmin": c.can_access_admin,
        "canEnterConsole": c.can_enter_console,
        "isAdmin": c.is_admin,
        "isSecurityOperator": c.is_security_operator,
        "isIdentityReviewer": c.is_identity_reviewer,
        "rhypicEnabled": c.rhypic_enabled,
        "permissions": c.permissions,
        "menus": c.menus,
        "actions": c.actions,
        "fetchedAt": c.fetched_at,
    })
}

call_session!(Java_dev_fishpi_mobile_data_AdminNative_capabilities, _e, owner, s => {
    let c = s.administration().capabilities().await?;
    Ok(capabilities_value(&c))
});

call_session!(Java_dev_fishpi_mobile_data_AdminNative_dashboard, _e, owner, s => {
    let d = s.administration().dashboard().await?;
    Ok(json!({
        "capabilities": capabilities_value(&d.capabilities),
        "todos": d.todos.map(|t| json!({
            "pendingReports": t.pending_reports,
            "pendingIdentityApplications": t.pending_identity_applications,
        })),
        "communityStats": d.community_stats.map(|v| json!({
            "memberCount": v.member_count,
            "articleCount": v.article_count,
            "commentCount": v.comment_count,
            "domainCount": v.domain_count,
            "tagCount": v.tag_count,
            "linkCount": v.link_count,
            "maxOnlineVisitorCount": v.max_online_visitor_count,
        })),
        "frontendUsage": d.frontend_usage.map(|v| json!({
            "timezone": v.timezone,
            "since": v.since,
            "days": v.days.iter().map(|day| json!({
                "date": day.date,
                "modern": day.modern,
                "classic": day.classic,
                "both": day.both,
                "total": day.total,
            })).collect::<Vec<_>>(),
        })),
        "recentOperations": d.recent_operations.iter().map(operation_value).collect::<Vec<_>>(),
        "meta": {
            "fetchedAt": d.meta.fetched_at,
            "source": d.meta.source,
            "statsNote": d.meta.stats_note,
        },
    }))
});

call_session!(Java_dev_fishpi_mobile_data_AdminNative_reports, e, owner, s, status: jstr, data_type: int, p: int => {
    let filter = ReportFilter {
        status: report_status(&text(e, &status)?)?,
        data_type: report_data_type(data_type)?,
    };
    let r = s
        .administration()
        .content()
        .reports()
        .search(page_arg(p)?, 20, filter)
        .await?;
    listing_value(
        r.list.iter().map(report_value).collect(),
        r.pagination,
        page_arg(p)?,
    )
});

call_session!(Java_dev_fishpi_mobile_data_AdminNative_reportHandle, e, owner, s, key: jstr, id: str => {
    let key = IdempotencyKey::new(&text(e, &key)?)?;
    let r = s
        .administration()
        .content()
        .reports()
        .mark_handled(&id, &key)
        .await?;
    Ok(json!({ "id": r.report_id, "handled": r.report_handled, "updatedAt": r.updated_at }))
});

call_session!(Java_dev_fishpi_mobile_data_AdminNative_reportIgnore, e, owner, s, key: jstr, id: str => {
    let key = IdempotencyKey::new(&text(e, &key)?)?;
    let r = s
        .administration()
        .content()
        .reports()
        .ignore(&id, &key)
        .await?;
    Ok(json!({ "id": r.report_id, "handled": r.report_handled, "updatedAt": r.updated_at }))
});

call_session!(Java_dev_fishpi_mobile_data_AdminNative_ipSummary, _e, owner, s => {
    let f = s.administration().site_security().firewall_summary().await?;
    Ok(json!({
        "firewallEnabled": f.switches.firewall_enabled,
        "verificationEnabled": f.switches.verification_enabled,
        "firstVisitCaptchaEnabled": f.switches.first_visit_captcha_enabled,
        "threshold": f.switches.threshold.get(),
        "defaultThreshold": f.default_threshold,
    }))
});

call_session!(Java_dev_fishpi_mobile_data_AdminNative_ipChange, e, owner, s, key: jstr, action: jstr, addresses: jstr => {
    let key = IdempotencyKey::new(&text(e, &key)?)?;
    let action = match text(e, &action)?.trim() {
        "ban" => AddressAction::Ban,
        "unban" => AddressAction::Unban,
        _ => return Err(NativeError::invalid("IP 操作无效")),
    };
    let raw = text(e, &addresses)?;
    let mut parsed = Vec::new();
    for part in raw.split([',', '\n', ' ', ';']) {
        let part = part.trim();
        if part.is_empty() {
            continue;
        }
        let ip: IpAddr = part
            .parse()
            .map_err(|_| NativeError::invalid("IP 地址无效"))?;
        parsed.push(ip);
    }
    if parsed.is_empty() {
        return Err(NativeError::invalid("请填写 IP 地址"));
    }
    let submission = s
        .administration()
        .site_security()
        .change_addresses(action, &parsed, &key)
        .await?;
    Ok(submission_value(submission))
});

call_session!(Java_dev_fishpi_mobile_data_AdminNative_switches, e, owner, s, key: jstr, firewall: int, verification: int, captcha: int, threshold: long => {
    let key = IdempotencyKey::new(&text(e, &key)?)?;
    let threshold = NonZeroU64::new(threshold as u64)
        .ok_or_else(|| NativeError::invalid("阈值必须大于 0"))?;
    let switches = fishpi_sdk::admin::site_security::Switches {
        firewall_enabled: firewall != 0,
        verification_enabled: verification != 0,
        first_visit_captcha_enabled: captcha != 0,
        threshold,
    };
    let submission = s
        .administration()
        .site_security()
        .update_temporary_switches(&switches, &key)
        .await?;
    Ok(submission_value(submission))
});

call_session!(Java_dev_fishpi_mobile_data_AdminNative_task, _e, owner, s, id: str => {
    let t = s.administration().task(&id).await?;
    Ok(json!({
        "taskId": t.task_id,
        "kind": task_kind(t.kind),
        "status": task_status(t.status),
        "createdAt": t.created_at,
        "updatedAt": t.updated_at,
        "result": t.result.map(|r| json!({
            "processedCount": r.processed_count,
            "items": r.items.map(|items| items.into_iter().map(|i| json!({
                "ip": i.ip.to_string(),
                "status": i.status,
            })).collect::<Vec<_>>()),
            "switches": r.switches.map(|w| json!({
                "firewallEnabled": w.switches.firewall_enabled,
                "verificationEnabled": w.switches.verification_enabled,
                "firstVisitCaptchaEnabled": w.switches.first_visit_captcha_enabled,
                "threshold": w.switches.threshold.get(),
                "runtimeMode": w.runtime_mode,
                "editable": w.editable,
            })),
            "skipped": r.skipped,
            "error": r.error,
        })),
    }))
});

call_session!(Java_dev_fishpi_mobile_data_AdminNative_repeaters, _e, owner, s, p: int => {
    let r = s
        .administration()
        .content()
        .repeater_items()
        .list(page_arg(p)?, 20)
        .await?;
    listing_value(
        r.list.iter().map(repeater_value).collect(),
        r.pagination,
        page_arg(p)?,
    )
});

fn repeater_value(item: &RepeaterEntry) -> Value {
    json!({
        "id": item.id,
        "kind": item.kind,
        "createdTime": item.created_time,
        "content": item.content,
        "status": item.status,
    })
}

call_session!(Java_dev_fishpi_mobile_data_AdminNative_addRepeater, e, owner, s, key: jstr, kind: str, content: jstr => {
    let key = IdempotencyKey::new(&text(e, &key)?)?;
    let receipt = s
        .administration()
        .content()
        .repeater_items()
        .add(&kind, &text(e, &content)?, &key)
        .await?;
    Ok(json!({
        "id": receipt.id,
        "kind": receipt.kind,
        "createdTime": receipt.created_time,
    }))
});

call_session!(Java_dev_fishpi_mobile_data_AdminNative_removeRepeater, e, owner, s, key: jstr, id: str => {
    let key = IdempotencyKey::new(&text(e, &key)?)?;
    let r = s
        .administration()
        .content()
        .repeater_items()
        .remove(&id, &key)
        .await?;
    Ok(json!({ "id": r.repeater_id, "removedAt": r.removed_at }))
});

call_session!(Java_dev_fishpi_mobile_data_AdminNative_tags, _e, owner, s => {
    let page = s.administration().tags().list().await?;
    Ok(admin_page_value(
        page.items.iter().map(|t| json!({
            "id": t.id,
            "title": t.tag_title,
            "uri": t.tag_uri,
            "icon": t.tag_icon_path,
            "css": t.tag_css,
            "description": t.tag_description,
            "referenceCount": t.tag_reference_count,
            "status": t.tag_status,
            "commentCount": t.tag_comment_count,
            "followerCount": t.tag_follower_count,
            "linkCount": t.tag_link_count,
        })).collect(),
        page.pagination,
    ))
});

call_session!(Java_dev_fishpi_mobile_data_AdminNative_createTag, e, owner, s, key: jstr, title: str => {
    let key = IdempotencyKey::new(&text(e, &key)?)?;
    let created = s.administration().tags().create(&title, &key).await?;
    Ok(json!({ "id": created.id, "title": created.tag_title }))
});

call_session!(Java_dev_fishpi_mobile_data_AdminNative_updateTag, e, owner, s, key: jstr, id: str, title: jstr, uri: jstr, description: jstr, icon: jstr, status: int => {
    let key = IdempotencyKey::new(&text(e, &key)?)?;
    let title = text(e, &title)?;
    let uri = text(e, &uri)?;
    let description = text(e, &description)?;
    let icon = text(e, &icon)?;
    let update = TagUpdate {
        tag_title: (!title.trim().is_empty()).then_some(title.as_str()),
        tag_uri: (!uri.trim().is_empty()).then_some(uri.as_str()),
        tag_description: (!description.trim().is_empty()).then_some(description.as_str()),
        tag_icon_path: (!icon.trim().is_empty()).then_some(icon.as_str()),
        tag_status: (0..=1).contains(&status).then_some(status as u8),
    };
    let tag = s.administration().tags().update(&id, &update, &key).await?;
    Ok(json!({
        "id": tag.id,
        "title": tag.tag_title,
        "uri": tag.tag_uri,
        "description": tag.tag_description,
        "status": tag.tag_status,
    }))
});

call_session!(Java_dev_fishpi_mobile_data_AdminNative_removeUnusedTags, e, owner, s, key: jstr => {
    let key = IdempotencyKey::new(&text(e, &key)?)?;
    s.administration().tags().remove_unused(&key).await?;
    Ok(json!({ "cleaned": true }))
});

call_session!(Java_dev_fishpi_mobile_data_AdminNative_domains, _e, owner, s => {
    let page = s.administration().domains().list().await?;
    Ok(admin_page_value(
        page.items.iter().map(|d| json!({
            "id": d.domain.id,
            "title": d.domain.domain_title,
            "uri": d.domain.domain_uri,
            "description": d.domain.domain_description,
            "icon": d.domain.domain_icon_path,
            "css": d.domain.domain_css,
            "type": d.domain.domain_type,
            "sort": d.domain.domain_sort,
            "status": d.domain.domain_status,
            "nav": d.domain.domain_nav,
            "tagCount": d.domain.domain_tag_cnt,
            "tags": d.tags.iter().map(|t| json!({
                "bindId": t.bind_id,
                "id": t.tag_id,
                "title": t.tag_title,
                "uri": t.tag_uri,
            })).collect::<Vec<_>>(),
        })).collect(),
        page.pagination,
    ))
});

call_session!(Java_dev_fishpi_mobile_data_AdminNative_createDomain, e, owner, s, key: jstr, title: str, uri: str, kind: jstr, description: jstr, icon: jstr, css: jstr, sort: int, status: int, nav: int => {
    let key = IdempotencyKey::new(&text(e, &key)?)?;
    let kind = text(e, &kind)?;
    let description = text(e, &description)?;
    let icon = text(e, &icon)?;
    let css = text(e, &css)?;
    let new = NewDomain {
        domain_title: &title,
        domain_uri: &uri,
        domain_type: (!kind.trim().is_empty()).then_some(kind.as_str()),
        options: DomainOptions {
            domain_description: (!description.trim().is_empty()).then_some(description.as_str()),
            domain_icon_path: (!icon.trim().is_empty()).then_some(icon.as_str()),
            domain_css: (!css.trim().is_empty()).then_some(css.as_str()),
            domain_sort: u32::try_from(sort).ok(),
            domain_status: (0..=1).contains(&status).then_some(status as u8),
            domain_nav: (0..=1).contains(&nav).then_some(nav as u8),
        },
    };
    let created = s.administration().domains().create(&new, &key).await?;
    Ok(json!({ "id": created.id }))
});

call_session!(Java_dev_fishpi_mobile_data_AdminNative_updateDomain, e, owner, s, key: jstr, id: str, title: jstr, uri: jstr, _kind: jstr, description: jstr, icon: jstr, css: jstr, sort: int, status: int, nav: int => {
    let key = IdempotencyKey::new(&text(e, &key)?)?;
    let title = text(e, &title)?;
    let uri = text(e, &uri)?;
    let description = text(e, &description)?;
    let icon = text(e, &icon)?;
    let css = text(e, &css)?;
    let update = DomainUpdate {
        domain_title: (!title.trim().is_empty()).then_some(title.as_str()),
        domain_uri: (!uri.trim().is_empty()).then_some(uri.as_str()),
        options: DomainOptions {
            domain_description: (!description.trim().is_empty()).then_some(description.as_str()),
            domain_icon_path: (!icon.trim().is_empty()).then_some(icon.as_str()),
            domain_css: (!css.trim().is_empty()).then_some(css.as_str()),
            domain_sort: u32::try_from(sort).ok(),
            domain_status: (0..=1).contains(&status).then_some(status as u8),
            domain_nav: (0..=1).contains(&nav).then_some(nav as u8),
        },
    };
    let domain = s.administration().domains().update(&id, &update, &key).await?;
    Ok(json!({
        "id": domain.id,
        "title": domain.domain_title,
        "uri": domain.domain_uri,
        "status": domain.domain_status,
        "nav": domain.domain_nav,
    }))
});

call_session!(Java_dev_fishpi_mobile_data_AdminNative_removeDomain, e, owner, s, key: jstr, id: str => {
    let key = IdempotencyKey::new(&text(e, &key)?)?;
    let removed = s.administration().domains().remove(&id, &key).await?;
    Ok(json!({ "id": removed.id, "removed": removed.removed }))
});

call_session!(Java_dev_fishpi_mobile_data_AdminNative_reservedWords, _e, owner, s => {
    let words = s.administration().reserved_words().list().await?;
    Ok(json!({
        "rows": words.iter().map(|w| json!({ "id": w.id, "word": w.word })).collect::<Vec<_>>(),
    }))
});

call_session!(Java_dev_fishpi_mobile_data_AdminNative_addReservedWord, e, owner, s, key: jstr, word: str => {
    let key = IdempotencyKey::new(&text(e, &key)?)?;
    let added = s.administration().reserved_words().add(&word, &key).await?;
    Ok(json!({ "word": added.word, "added": added.added }))
});

call_session!(Java_dev_fishpi_mobile_data_AdminNative_removeReservedWord, e, owner, s, key: jstr, word: str => {
    let key = IdempotencyKey::new(&text(e, &key)?)?;
    let removed = s.administration().reserved_words().remove(&word, &key).await?;
    Ok(json!({ "word": removed.word, "removed": removed.removed }))
});

fn non_empty(raw: &str) -> Option<String> {
    let value = raw.trim();
    (!value.is_empty()).then(|| value.to_owned())
}

fn number_arg(raw: &str) -> NativeResult<Option<u64>> {
    let value = raw.trim();
    if value.is_empty() {
        return Ok(None);
    }
    value
        .parse()
        .map(Some)
        .map_err(|_| NativeError::invalid("数值无效"))
}

fn article_kind_arg(value: jint) -> NativeResult<Option<ArticleKind>> {
    match value {
        -1 => Ok(None),
        0 => Ok(Some(ArticleKind::Ordinary)),
        1 => Ok(Some(ArticleKind::Discussion)),
        2 => Ok(Some(ArticleKind::Broadcast)),
        3 => Ok(Some(ArticleKind::Thought)),
        5 => Ok(Some(ArticleKind::Question)),
        6 => Ok(Some(ArticleKind::LongForm)),
        _ => Err(NativeError::invalid("帖子分类无效")),
    }
}

fn article_status_arg(value: jint) -> NativeResult<Option<ArticleStatus>> {
    match value {
        -1 => Ok(None),
        0 => Ok(Some(ArticleStatus::Normal)),
        1 => Ok(Some(ArticleStatus::Banned)),
        2 => Ok(Some(ArticleStatus::Locked)),
        _ => Err(NativeError::invalid("帖子状态无效")),
    }
}

fn json_text(value: &Value, key: &str) -> Option<String> {
    value
        .get(key)
        .and_then(Value::as_str)
        .map(str::trim)
        .filter(|text| !text.is_empty())
        .map(str::to_owned)
}

fn json_i64(value: &Value, key: &str) -> NativeResult<Option<i64>> {
    match value.get(key) {
        None | Some(Value::Null) => Ok(None),
        Some(number) => number
            .as_i64()
            .map(Some)
            .ok_or(NativeError::invalid("文章数值参数无效")),
    }
}

fn json_u64(value: &Value, key: &str) -> NativeResult<Option<u64>> {
    match value.get(key) {
        None | Some(Value::Null) => Ok(None),
        Some(number) => number
            .as_u64()
            .map(Some)
            .ok_or(NativeError::invalid("文章数值参数无效")),
    }
}

fn article_toggle_arg(value: Option<i64>) -> NativeResult<Option<u8>> {
    match value {
        None | Some(-1) => Ok(None),
        Some(0) => Ok(Some(0)),
        Some(1) => Ok(Some(1)),
        _ => Err(NativeError::invalid("文章开关参数无效")),
    }
}

fn article_fields_from_json(value: &Value) -> NativeResult<ArticleFields> {
    let kind = json_i64(value, "kind")?
        .map(|raw| i32::try_from(raw).map_err(|_| NativeError::invalid("帖子分类无效")))
        .transpose()?;
    let commentable = match json_i64(value, "commentable")? {
        None | Some(-1) => None,
        Some(0) => Some(false),
        Some(1) => Some(true),
        _ => return Err(NativeError::invalid("可评论取值无效")),
    };
    Ok(ArticleFields {
        article_reward_content: json_text(value, "rewardContent"),
        article_tags: json_text(value, "tags"),
        article_type: kind.map(article_kind_arg).transpose()?.flatten(),
        article_reward_point: json_u64(value, "rewardPoint")?,
        article_qna_offer_point: json_u64(value, "qnaOfferPoint")?,
        article_show_in_list: article_toggle_arg(json_i64(value, "showInList")?)?,
        article_statement: article_toggle_arg(json_i64(value, "statement")?)?,
        article_commentable: commentable,
        column_id: json_text(value, "columnId"),
        column_title: json_text(value, "columnTitle"),
        column_cover_url: json_text(value, "columnCoverUrl"),
        chapter_no: json_text(value, "chapterNo").map(ChapterNumber::Text),
    })
}

fn moderation_arg(value: jint) -> NativeResult<Option<ModerationStatus>> {
    match value {
        -1 => Ok(None),
        0 => Ok(Some(ModerationStatus::Normal)),
        1 => Ok(Some(ModerationStatus::Banned)),
        _ => Err(NativeError::invalid("内容状态无效")),
    }
}

fn article_summary_value(a: &fishpi_sdk::admin::content::articles::ArticleSummary) -> Value {
    json!({
        "id": a.o_id,
        "title": a.article_title,
        "tags": a.article_tags,
        "authorId": a.article_author_id,
        "authorName": a.article_author_name,
        "authorNickname": a.article_author_nickname,
        "authorAvatar": a.article_author_avatar_url,
        "statusLabel": a.article_status_label,
        "typeLabel": a.article_type_label,
        "permalink": a.article_permalink,
        "status": a.article_status,
        "type": a.article_type,
        "perfect": a.article_perfect,
        "stick": a.article_stick,
        "commentCount": a.article_comment_count,
        "viewCount": a.article_view_count,
        "goodCount": a.article_good_cnt,
        "badCount": a.article_bad_cnt,
        "collectCount": a.article_collect_cnt,
        "watchCount": a.article_watch_cnt,
        "showInList": a.article_show_in_list,
        "createdTime": a.article_create_time,
        "updatedTime": a.article_update_time,
        "latestCommentTime": a.article_latest_cmt_time,
        "chapter": a.long_article_chapter.as_ref().map(|c| json!({
            "columnId": c.column_id,
            "columnTitle": c.column_title,
            "columnCoverUrl": c.column_cover_url,
            "chapterNo": c.chapter_no,
        })),
    })
}

fn comment_summary_value(c: &fishpi_sdk::admin::content::comments::CommentSummary) -> Value {
    json!({
        "id": c.o_id,
        "content": c.comment_content,
        "preview": c.comment_content_preview,
        "authorId": c.comment_author_id,
        "authorName": c.comment_author_name,
        "authorNickname": c.comment_author_nickname,
        "authorAvatar": c.comment_author_avatar_url,
        "articleId": c.comment_on_article_id,
        "articleTitle": c.comment_article_title,
        "articlePermalink": c.comment_article_permalink,
        "originalId": c.comment_original_comment_id,
        "statusLabel": c.comment_status_label,
        "sharpUrl": c.comment_sharp_url,
        "ip": c.comment_ip,
        "status": c.comment_status,
        "visible": c.comment_visible,
        "type": c.comment_type,
        "goodCount": c.comment_good_cnt,
        "badCount": c.comment_bad_cnt,
        "replyCount": c.comment_reply_cnt,
        "thankCount": c.comment_thank_cnt,
        "createdTime": c.comment_create_time,
    })
}

fn breezemoon_summary_value(b: &fishpi_sdk::admin::content::breezemoons::BreezemoonSummary) -> Value {
    json!({
        "id": b.o_id,
        "content": b.breezemoon_content,
        "authorId": b.breezemoon_author_id,
        "authorName": b.breezemoon_author_name,
        "authorNickname": b.breezemoon_author_nickname,
        "authorAvatar": b.breezemoon_author_avatar_url,
        "statusLabel": b.breezemoon_status_label,
        "city": b.breezemoon_city,
        "ip": b.breezemoon_ip,
        "status": b.breezemoon_status,
        "created": b.breezemoon_created,
        "updated": b.breezemoon_updated,
    })
}

fn milestone_value(m: &fishpi_sdk::admin::content::milestones::Milestone) -> Value {
    json!({
        "id": m.o_id,
        "title": m.milestone_title,
        "content": m.milestone_content,
        "link": m.milestone_link,
        "authorId": m.milestone_author_id,
        "authorName": m.author_name,
        "mediaType": m.milestone_media_type,
        "mediaUrl": m.milestone_media_url,
        "mediaCaption": m.milestone_media_caption,
        "date": m.milestone_date,
        "endDate": m.milestone_end_date,
        "status": m.milestone_status,
        "createdTime": m.milestone_create_time,
        "updateTime": m.milestone_update_time,
    })
}

call_session!(Java_dev_fishpi_mobile_data_AdminNative_articles, e, owner, s, keyword: jstr, status: int, kind: int, p: int => {
    let keyword = non_empty(&text(e, &keyword)?);
    let filter = ArticleFilter {
        keyword: keyword.as_deref(),
        status: article_status_arg(status)?,
        kind: article_kind_arg(kind)?,
    };
    let r = s.administration().content().articles().search(page_arg(p)?, 20, filter).await?;
    listing_value(r.list.iter().map(article_summary_value).collect(), r.pagination, page_arg(p)?)
});

call_session!(Java_dev_fishpi_mobile_data_AdminNative_articleDetail, _e, owner, s, id: str => {
    let d = s.administration().content().articles().detail(&id).await?;
    let mut value = article_summary_value(&d.summary);
    let map = value.as_object_mut().ok_or_else(|| NativeError::protocol("文章详情格式无效"))?;
    map.insert("content".into(), json!(d.article_content));
    map.insert("rewardContent".into(), json!(d.article_reward_content));
    map.insert("commentable".into(), json!(d.article_commentable));
    map.insert("statement".into(), json!(d.article_statement));
    map.insert("rewardPoint".into(), json!(d.article_reward_point));
    map.insert("qnaOfferPoint".into(), json!(d.article_qna_offer_point));
    map.insert("columns".into(), json!(d.author_columns.iter().map(|c| json!({
        "id": c.o_id,
        "title": c.column_title,
        "coverUrl": c.column_cover_url,
        "articleCount": c.column_article_count,
        "order": c.column_order,
    })).collect::<Vec<_>>()));
    map.insert("recentOperations".into(), json!(d.recent_operations.iter().map(operation_value).collect::<Vec<_>>()));
    Ok(value)
});

call_session!(Java_dev_fishpi_mobile_data_AdminNative_articleEdit, e, owner, s, key: jstr, id: str, payload: jstr => {
    let key = IdempotencyKey::new(&text(e, &key)?)?;
    let payload: Value = serde_json::from_str(&text(e, &payload)?)
        .map_err(|_| NativeError::invalid("文章参数格式无效"))?;
    let status = json_i64(&payload, "status")?
        .map(|raw| i32::try_from(raw).map_err(|_| NativeError::invalid("帖子状态无效")))
        .transpose()?;
    let push_order = match json_text(&payload, "pushOrder") {
        None => None,
        Some(text) => Some(
            text.parse::<i64>()
                .map_err(|_| NativeError::invalid("推送排序无效"))?,
        ),
    };
    let edit = ArticleEdit {
        article_title: json_text(&payload, "title"),
        article_content: json_text(&payload, "content"),
        article_status: status.map(article_status_arg).transpose()?.flatten(),
        article_perfect: article_toggle_arg(json_i64(&payload, "perfect")?)?,
        article_push_order: push_order,
        article_view_count: json_u64(&payload, "viewCount")?,
        article_good_cnt: json_u64(&payload, "goodCount")?,
        article_bad_cnt: json_u64(&payload, "badCount")?,
        article_collect_cnt: json_u64(&payload, "collectCount")?,
        article_watch_cnt: json_u64(&payload, "watchCount")?,
        fields: article_fields_from_json(&payload)?,
    };
    let r = s.administration().content().articles().edit(&id, &key, &edit).await?;
    Ok(json!({ "id": r.article_id, "updatedAt": r.updated_at, "replayed": r.replayed }))
});

call_session!(Java_dev_fishpi_mobile_data_AdminNative_articleAdd, e, owner, s, key: jstr, payload: jstr => {
    let key = IdempotencyKey::new(&text(e, &key)?)?;
    let payload: Value = serde_json::from_str(&text(e, &payload)?)
        .map_err(|_| NativeError::invalid("文章参数格式无效"))?;
    let creation = ArticleCreation {
        user_name: json_text(&payload, "userName")
            .ok_or_else(|| NativeError::invalid("缺少作者用户名"))?,
        article_title: json_text(&payload, "title")
            .ok_or_else(|| NativeError::invalid("缺少帖子标题"))?,
        article_content: json_text(&payload, "content")
            .ok_or_else(|| NativeError::invalid("缺少帖子正文"))?,
        time: None,
        fields: article_fields_from_json(&payload)?,
    };
    let r = s.administration().content().articles().create(&key, &creation).await?;
    Ok(json!({
        "id": r.article_id,
        "permalink": r.article_permalink,
        "createdAt": r.created_at,
        "replayed": r.replayed,
    }))
});

call_session!(Java_dev_fishpi_mobile_data_AdminNative_articleRemove, e, owner, s, key: jstr, id: str => {
    let key = IdempotencyKey::new(&text(e, &key)?)?;
    let r = s.administration().content().articles().remove(&id, &key).await?;
    Ok(json!({ "id": r.article_id, "deleted": r.deleted, "removedAt": r.removed_at }))
});

call_session!(Java_dev_fishpi_mobile_data_AdminNative_articlePin, e, owner, s, key: jstr, id: str, pin: flag => {
    let key = IdempotencyKey::new(&text(e, &key)?)?;
    let articles = s.administration().content().articles();
    let r = if pin != 0 { articles.pin_permanently(&id, &key).await? } else { articles.unpin(&id, &key).await? };
    Ok(json!({ "id": r.article_id, "stick": r.article_stick, "updatedAt": r.updated_at }))
});

call_session!(Java_dev_fishpi_mobile_data_AdminNative_articleReindex, e, owner, s, key: jstr, id: str => {
    let key = IdempotencyKey::new(&text(e, &key)?)?;
    let article_id = id.trim().to_owned();
    let articles = s.administration().content().articles();
    let r = if article_id.is_empty() {
        articles.reindex_all(&key).await?
    } else {
        articles.reindex_article(&article_id, &key).await?
    };
    Ok(json!({
        "taskId": r.task_id,
        "accepted": r.accepted,
        "triggeredAt": r.triggered_at,
        "replayed": r.replayed,
        "statusUrl": r.status_url,
        "status": r.status,
    }))
});

call_session!(Java_dev_fishpi_mobile_data_AdminNative_comments, e, owner, s, keyword: jstr, status: int, article_id: str, p: int => {
    let keyword = non_empty(&text(e, &keyword)?);
    let article_id = non_empty(&article_id);
    let filter = CommentFilter {
        status: moderation_arg(status)?,
        keyword: keyword.as_deref(),
        article_id: article_id.as_deref(),
    };
    let r = s.administration().content().comments().search(page_arg(p)?, 20, filter).await?;
    listing_value(r.list.iter().map(comment_summary_value).collect(), r.pagination, page_arg(p)?)
});

call_session!(Java_dev_fishpi_mobile_data_AdminNative_commentDetail, _e, owner, s, id: str => {
    let d = s.administration().content().comments().detail(&id).await?;
    let mut value = comment_summary_value(&d.summary);
    let map = value.as_object_mut().ok_or_else(|| NativeError::protocol("评论详情格式无效"))?;
    map.insert("ua".into(), json!(d.comment_ua));
    map.insert("paragraphId".into(), json!(d.comment_paragraph_id));
    map.insert("paragraphIndex".into(), json!(d.comment_paragraph_index));
    map.insert("paragraphSnapshot".into(), json!(d.comment_paragraph_snapshot));
    map.insert("paragraphStatus".into(), json!(d.comment_paragraph_status));
    map.insert("recentOperations".into(), json!(d.recent_operations.iter().map(operation_value).collect::<Vec<_>>()));
    Ok(value)
});

call_session!(Java_dev_fishpi_mobile_data_AdminNative_commentEdit, e, owner, s, key: jstr, id: str, content: jstr, status: int, visible: int, good: jstr, bad: jstr => {
    let key = IdempotencyKey::new(&text(e, &key)?)?;
    let edit = CommentEdit {
        comment_content: non_empty(&text(e, &content)?),
        comment_status: moderation_arg(status)?,
        comment_good_cnt: number_arg(&text(e, &good)?)?,
        comment_bad_cnt: number_arg(&text(e, &bad)?)?,
        comment_visible: match visible {
            -1 => None,
            0 => Some(CommentVisibility::Everyone),
            1 => Some(CommentVisibility::AuthorOnly),
            _ => return Err(NativeError::invalid("评论可见性无效")),
        },
    };
    let r = s.administration().content().comments().edit(&id, &key, &edit).await?;
    Ok(json!({ "id": r.comment_id, "updatedAt": r.updated_at, "replayed": r.replayed }))
});

call_session!(Java_dev_fishpi_mobile_data_AdminNative_commentRemove, e, owner, s, key: jstr, id: str => {
    let key = IdempotencyKey::new(&text(e, &key)?)?;
    let r = s.administration().content().comments().remove(&id, &key).await?;
    Ok(json!({ "id": r.comment_id, "deleted": r.deleted, "removedAt": r.removed_at }))
});

call_session!(Java_dev_fishpi_mobile_data_AdminNative_breezemoons, e, owner, s, keyword: jstr, status: int, author: jstr, p: int => {
    let keyword = non_empty(&text(e, &keyword)?);
    let author = non_empty(&text(e, &author)?);
    let filter = BreezemoonFilter {
        status: moderation_arg(status)?,
        keyword: keyword.as_deref(),
        author_id: author.as_deref(),
    };
    let r = s.administration().content().breezemoons().search(page_arg(p)?, 20, filter).await?;
    listing_value(r.list.iter().map(breezemoon_summary_value).collect(), r.pagination, page_arg(p)?)
});

call_session!(Java_dev_fishpi_mobile_data_AdminNative_breezemoonDetail, _e, owner, s, id: str => {
    let d = s.administration().content().breezemoons().detail(&id).await?;
    let mut value = breezemoon_summary_value(&d.summary);
    let map = value.as_object_mut().ok_or_else(|| NativeError::protocol("清风明月详情格式无效"))?;
    map.insert("ua".into(), json!(d.breezemoon_ua));
    map.insert("recentOperations".into(), json!(d.recent_operations.iter().map(operation_value).collect::<Vec<_>>()));
    Ok(value)
});

call_session!(Java_dev_fishpi_mobile_data_AdminNative_breezemoonEdit, e, owner, s, key: jstr, id: str, content: jstr, status: int => {
    let key = IdempotencyKey::new(&text(e, &key)?)?;
    let edit = BreezemoonEdit {
        breezemoon_content: non_empty(&text(e, &content)?),
        breezemoon_status: moderation_arg(status)?,
    };
    let r = s.administration().content().breezemoons().edit(&id, &key, &edit).await?;
    Ok(json!({ "id": r.breezemoon_id, "updatedAt": r.updated_at, "replayed": r.replayed }))
});

call_session!(Java_dev_fishpi_mobile_data_AdminNative_breezemoonRemove, e, owner, s, key: jstr, id: str => {
    let key = IdempotencyKey::new(&text(e, &key)?)?;
    let r = s.administration().content().breezemoons().remove(&id, &key).await?;
    Ok(json!({ "id": r.breezemoon_id, "deleted": r.deleted, "removedAt": r.removed_at }))
});

call_session!(Java_dev_fishpi_mobile_data_AdminNative_milestones, _e, owner, s => {
    let page = s.administration().content().milestones().list().await?;
    Ok(admin_page_value(page.items.iter().map(milestone_value).collect(), page.pagination))
});

call_session!(Java_dev_fishpi_mobile_data_AdminNative_milestoneEdit, e, owner, s, key: jstr, id: str, title: jstr, content: jstr, link: jstr, date: jstr, end_date: jstr, status: int => {
    let key = IdempotencyKey::new(&text(e, &key)?)?;
    let edit = MilestoneEdit {
        milestone_title: non_empty(&text(e, &title)?),
        milestone_content: non_empty(&text(e, &content)?),
        milestone_link: non_empty(&text(e, &link)?),
        milestone_date: non_empty(&text(e, &date)?),
        milestone_end_date: non_empty(&text(e, &end_date)?),
        milestone_status: (status >= 0).then_some(status),
    };
    let m = s.administration().content().milestones().edit(&id, &key, &edit).await?;
    Ok(milestone_value(&m))
});

call_session!(Java_dev_fishpi_mobile_data_AdminNative_milestoneRemove, e, owner, s, key: jstr, id: str => {
    let key = IdempotencyKey::new(&text(e, &key)?)?;
    let r = s.administration().content().milestones().remove(&id, &key).await?;
    Ok(json!({ "id": r.o_id, "removed": r.removed }))
});
