use serde_json::{Value, json};

#[derive(Clone, Copy, PartialEq, Eq)]
pub(crate) enum Route {
    Account,
    Community,
    Chat,
    Messages,
    Profession,
    Host,
}

impl Route {
    pub(crate) fn name(self) -> &'static str {
        match self {
            Route::Account => "account",
            Route::Community => "community",
            Route::Chat => "chat",
            Route::Messages => "messages",
            Route::Profession => "profession",
            Route::Host => "host",
        }
    }
}

pub(crate) struct Capability {
    pub name: &'static str,
    pub permission: &'static str,
    pub route: Route,
}

pub(crate) const CAPABILITIES: &[Capability] = &[
    Capability { name: "addEmojiToGroup", permission: "emoji.write", route: Route::Account },
    Capability { name: "addEmojiUrlToGroup", permission: "emoji.write", route: Route::Account },
    Capability { name: "createEmojiGroup", permission: "emoji.write", route: Route::Account },
    Capability { name: "deleteEmojiGroup", permission: "emoji.write", route: Route::Account },
    Capability { name: "getAppearanceItems", permission: "plugin.read", route: Route::Account },
    Capability { name: "getAppearanceShop", permission: "plugin.read", route: Route::Account },
    Capability { name: "getEmojiGroupItems", permission: "plugin.read", route: Route::Account },
    Capability { name: "getEmojiGroups", permission: "plugin.read", route: Route::Account },
    Capability { name: "getMembership", permission: "plugin.read", route: Route::Account },
    Capability { name: "getProfessionDetail", permission: "plugin.read", route: Route::Account },
    Capability { name: "getProfessionMe", permission: "plugin.read", route: Route::Account },
    Capability { name: "getProfessionRanking", permission: "plugin.read", route: Route::Account },
    Capability { name: "getProfessionRecords", permission: "plugin.read", route: Route::Account },
    Capability { name: "getUser", permission: "plugin.read", route: Route::Account },
    Capability { name: "getUserActivity", permission: "plugin.read", route: Route::Account },
    Capability { name: "getUserArticles", permission: "plugin.read", route: Route::Account },
    Capability { name: "getUserBreezemoons", permission: "plugin.read", route: Route::Account },
    Capability { name: "getUserDailyState", permission: "plugin.read", route: Route::Account },
    Capability { name: "getUserMedals", permission: "plugin.read", route: Route::Account },
    Capability { name: "getUserPoints", permission: "plugin.read", route: Route::Account },
    Capability { name: "getUserProfession", permission: "plugin.read", route: Route::Account },
    Capability { name: "getUserProfile", permission: "plugin.read", route: Route::Account },
    Capability { name: "removeEmojiFromGroup", permission: "emoji.write", route: Route::Account },
    Capability { name: "searchAtUsers", permission: "plugin.read", route: Route::Account },
    Capability { name: "updateEmojiGroup", permission: "emoji.write", route: Route::Account },
    Capability { name: "updateEmojiItem", permission: "emoji.write", route: Route::Account },
    Capability { name: "uploadEmojiUrl", permission: "emoji.write", route: Route::Account },
    Capability { name: "deleteArticleDraft", permission: "article.write", route: Route::Community },
    Capability { name: "followArticle", permission: "article.write", route: Route::Community },
    Capability { name: "followUser", permission: "article.write", route: Route::Community },
    Capability { name: "getArticleDetail", permission: "plugin.read", route: Route::Community },
    Capability { name: "getArticleDraftDetail", permission: "plugin.read", route: Route::Community },
    Capability { name: "getArticleDrafts", permission: "plugin.read", route: Route::Community },
    Capability { name: "getArticleHeat", permission: "plugin.read", route: Route::Community },
    Capability { name: "getArticles", permission: "plugin.read", route: Route::Community },
    Capability { name: "getBreezemoons", permission: "plugin.read", route: Route::Community },
    Capability { name: "getNoticeUnreadCount", permission: "plugin.read", route: Route::Community },
    Capability { name: "getNotices", permission: "plugin.read", route: Route::Community },
    Capability { name: "publishArticle", permission: "article.write", route: Route::Community },
    Capability { name: "rewardArticle", permission: "article.write", route: Route::Community },
    Capability { name: "saveArticleDraft", permission: "article.write", route: Route::Community },
    Capability { name: "sendArticleComment", permission: "article.write", route: Route::Community },
    Capability { name: "sendBreezemoon", permission: "breeze.write", route: Route::Community },
    Capability { name: "thankArticle", permission: "article.write", route: Route::Community },
    Capability { name: "thankComment", permission: "article.write", route: Route::Community },
    Capability { name: "unfollowArticle", permission: "article.write", route: Route::Community },
    Capability { name: "unfollowUser", permission: "article.write", route: Route::Community },
    Capability { name: "voteArticle", permission: "article.write", route: Route::Community },
    Capability { name: "voteComment", permission: "article.write", route: Route::Community },
    Capability { name: "watchArticle", permission: "article.write", route: Route::Community },
    Capability { name: "getChatAppearance", permission: "plugin.read", route: Route::Chat },
    Capability { name: "getChatRoomBarragerCost", permission: "plugin.read", route: Route::Chat },
    Capability { name: "getChatRoomHistory", permission: "plugin.read", route: Route::Chat },
    Capability { name: "getChatRoomMessagesAround", permission: "plugin.read", route: Route::Chat },
    Capability { name: "openRedPacket", permission: "chat.redpacket", route: Route::Chat },
    Capability { name: "reactChatRoomMessage", permission: "chat.write", route: Route::Chat },
    Capability { name: "revokeChatRoomMessage", permission: "chat.write", route: Route::Chat },
    Capability { name: "sendChatRoomBarrager", permission: "chat.write", route: Route::Chat },
    Capability { name: "sendChatRoomMessage", permission: "chat.write", route: Route::Chat },
    Capability { name: "sendChatRoomMessageWithClientType", permission: "chat.write", route: Route::Chat },
    Capability { name: "sendRedPacket", permission: "chat.redpacket", route: Route::Chat },
    Capability { name: "setChatAppearance", permission: "chat.appearance", route: Route::Chat },
    Capability { name: "setChatRoomDiscuss", permission: "chat.write", route: Route::Chat },
    Capability { name: "uploadChatFile", permission: "file.upload", route: Route::Chat },
    Capability { name: "getPrivateChatHistory", permission: "plugin.read", route: Route::Messages },
    Capability { name: "getPrivateChatSessions", permission: "plugin.read", route: Route::Messages },
    Capability { name: "markAllNoticesRead", permission: "notice.write", route: Route::Messages },
    Capability { name: "markPrivateChatRead", permission: "message.write", route: Route::Messages },
    Capability { name: "revokePrivateChatMessage", permission: "message.write", route: Route::Messages },
    Capability { name: "sendPrivateChatMessage", permission: "message.write", route: Route::Messages },
    Capability { name: "profession.levels", permission: "profession.progress.read", route: Route::Profession },
    Capability { name: "profession.progress", permission: "profession.progress.read", route: Route::Profession },
    Capability { name: "profession.ranking", permission: "profession.ranking.read", route: Route::Profession },
    Capability { name: "profession.records", permission: "profession.records.read", route: Route::Profession },
    Capability { name: "app.notify", permission: "", route: Route::Host },
    Capability { name: "chat.clearClientType", permission: "", route: Route::Host },
    Capability { name: "chat.setClientType", permission: "", route: Route::Host },
    Capability { name: "http.request", permission: "http.request", route: Route::Host },
    Capability { name: "http.stream.abort", permission: "http.request", route: Route::Host },
    Capability { name: "http.stream.start", permission: "http.request", route: Route::Host },
    Capability { name: "menu.clear", permission: "room.message.read", route: Route::Host },
    Capability { name: "menu.register", permission: "room.message.read", route: Route::Host },
    Capability { name: "menu.unregister", permission: "room.message.read", route: Route::Host },
    Capability { name: "purchaseAppearanceItem", permission: "points.write", route: Route::Host },
    Capability { name: "storage.get", permission: "", route: Route::Host },
    Capability { name: "storage.set", permission: "", route: Route::Host },
    Capability { name: "storage.remove", permission: "", route: Route::Host },
    Capability { name: "systemMessage", permission: "", route: Route::Host },
    Capability { name: "toolbar.clear", permission: "", route: Route::Host },
    Capability { name: "toolbar.register", permission: "", route: Route::Host },
    Capability { name: "toolbar.unregister", permission: "", route: Route::Host },
    Capability { name: "transferPoint", permission: "points.write", route: Route::Host },
    Capability { name: "ui.clear", permission: "", route: Route::Host },
    Capability { name: "ui.close", permission: "", route: Route::Host },
    Capability { name: "ui.copy", permission: "", route: Route::Host },
    Capability { name: "ui.exportCard", permission: "", route: Route::Host },
    Capability { name: "ui.open", permission: "", route: Route::Host },
    Capability { name: "ui.streamEnd", permission: "", route: Route::Host },
    Capability { name: "ui.streamPush", permission: "", route: Route::Host },
    Capability { name: "ui.update", permission: "", route: Route::Host },
    Capability { name: "v3.request", permission: "v3.request", route: Route::Host },
];

pub(crate) const PERMISSIONS: &[(&str, &str)] = &[
    ("article.visible.read", "你点击文章工具时读取正在查看的标题、作者与正文"),
    ("article.write", "发表评论、投票、感谢、关注、发布或保存帖子草稿"),
    ("breeze.write", "发布清风明月动态"),
    ("chat.appearance", "修改前台聊天室的个人外观"),
    ("chat.redpacket", "发送或拆开聊天室红包"),
    ("chat.write", "在前台聊天室发送消息、表态、撤回消息、修改话题或发送弹幕"),
    ("emoji.write", "管理本账号的表情分组与表情"),
    ("file.upload", "上传聊天室文件"),
    ("http.request", "向插件声明的第三方地址发起网络请求"),
    ("message.write", "发送或撤回私信、标记私信已读"),
    ("notice.write", "把通知标记为已读"),
    ("plugin.read", "通过插件接口读取帖子、聊天室、私信、通知、表情、会员与用户公开资料"),
    ("points.write", "积分转账或购买外观"),
    ("profession.progress.read", "读取本账号职业和等级路线（包括未公开的等级）"),
    ("profession.ranking.read", "读取本账号可见的职业排行榜"),
    ("profession.records.read", "读取本账号职业经验记录（动作、时间和经验变化）"),
    ("room.message.read", "读取前台聊天室新到的公开文字，以及你选中的公开消息"),
    ("v3.request", "使用当前账号的登录态调用摸鱼派 V3 接口"),
];

pub(crate) fn find(name: &str) -> Option<&'static Capability> {
    CAPABILITIES.iter().find(|capability| capability.name == name)
}

pub(crate) fn document() -> Value {
    json!({
        "capabilities": CAPABILITIES
            .iter()
            .map(|capability| json!({
                "method": capability.name,
                "permission": capability.permission,
                "route": capability.route.name()
            }))
            .collect::<Vec<Value>>(),
        "permissions": PERMISSIONS
            .iter()
            .map(|(id, description)| json!({"id": id, "description": description}))
            .collect::<Vec<Value>>()
    })
}
