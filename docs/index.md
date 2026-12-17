---
title: FishPi Android 扩展开发指南
description: FishPi Android 插件与主题包开发文档
---

# FishPi Android 扩展开发指南

这里介绍两类扩展：用 JavaScript 编写的插件，以及 `.fpt` 主题包。

插件运行在系统 JavaScriptSandbox 的独立 isolate 中，通过客户端注入的 `FishPi` SDK 调用账号、社区、聊天室、私信、职业、积分、网络、存储和原生 UI 等能力，不需要手动拼接请求。插件从文件或集市安装后会直接启用，可在插件管理页随时停用；客户端不限制本地安装和集市来源，也不按文件头权限拦截调用。

## 快速开始

将下面的源码保存为 `.js`，在「插件管理」中导入即可运行：

```javascript
// ==FishPiPlugin==
// @name         阅读卡片
// @version      3.0.0
// @scenes       article
// ==/FishPiPlugin==

FishPi.toolbar({
    id: 'reader',
    title: '阅读卡片',
    actions: [{
        id: 'show',
        label: '查看正文',
        async onClick(event) {
            const article = event.context;
            if (!article) return FishPi.ui.notify('请在文章页点击');
            const detail = await FishPi.article.detail(article.id);
            await FishPi.ui.show(detail.title, page => {
                page.markdown(detail.content || '');
                page.button('复制标题', async () => {
                    await FishPi.ui.copy(detail.title);
                    await FishPi.ui.notify('已复制');
                });
            });
        }
    }]
});
```

## 文件头与场景

```text
// ==FishPiPlugin==
// @name         插件名称
// @version      1.0.0
// @author       your-name
// @scenes       article, chatRoom, privateChat
// @permissions  plugin.read
// ==/FishPiPlugin==
```

- `@name` 必填；`@author`、`@version`、`@scenes`、`@permissions` 可选，列表用英文逗号分隔。
- 支持 `article`、`chatRoom`、`privateChat`、`global` 四种场景。`global` 是全局场景：插件在 App 前台的所有页面运行，包括首页、文章、聊天室和私聊，切换页面不会停止。`@scenes` 留空表示三种场景专用插件（`article`、`chatRoom`、`privateChat`），不包含 `global`，也不表示后台运行。
- 文件名是插件标识，不是 `@name`。
- `@permissions` 仅作为说明字段显示在插件详情页，方便安装者了解用途；它不限制运行时调用，未声明也可以调用能力目录中的方法。
- 客户端不限制插件来源，本地安装与集市安装行为一致。请只安装信任的脚本，并在需要时于插件管理页停用。
- 账号切换、切到后台或停用插件时，旧 isolate、入口、原生文档、未完成的网络流与回调都会失效，不要依赖内存跨页面保留。场景专用插件离开对应场景时也会停止；全局插件在页面切换时保持运行，但切到后台仍会停止。

## SDK 基础

`FishPi` 由客户端注入，无需引入或导入。

- `await FishPi.call(method, args)`：调用能力目录中的方法，成功直接返回 `data`，失败抛出 `FishPiError`。
- `await FishPi.raw(method, args)`：返回原始响应 `{ok, data}` 或 `{ok: false, error, code, status, retryAfter}`。
- `FishPi.error`：错误构造类型，实例字段为 `message`、`code`、`status`、`retryAfter`、`method`。
- `FishPi.run(fn)`：立即执行 `fn`，同步异常或 Promise 拒绝都会通过 `FishPi.ui.notify` 提示「插件出错」，避免未处理的错误。
- `FishPi.on(event, fn)` / `FishPi.off(event, fn)`：订阅或取消事件；也可以使用 `FishPi.events` 的快捷方法。
- `FishPi.version`：SDK 版本号。

旧的低层接口仍然可用：`fishpi.call` 返回原始包装，`on`/`off`、`fishpi.ui`、`storage.get`/`set`、`fishpi.toolbar.register`、`fishpi.menu.register` 均可调用。新插件建议直接使用 `FishPi`。旧的 `message` 事件已移除，实时消息请使用 `chatMessage`、`chatEvent` 和 `privateMessage`。

插件脚本被包在普通函数中执行，不能在顶层直接使用 `await`；请在 `async` 函数中调用，或使用 `.then()`。

## 常用接口

所有读取类接口只读，写入类接口会真实影响当前账号。分页参数 `page` 默认 1，`size` 默认 20（1–50）；`pagination` 包含 `page, size, total, pageCount`，只在 `page < pageCount` 时请求下一页，不自动重发失败操作。职业 ID 是 1–19 位数字字符串。

### 账号与资料

- `FishPi.account`：`me()`、`get(username)`、`profile(username)`、`articles(username, page?)`、`breezemoons(username, page?)`、`medals(username, page?)`、`points(username)`、`activity(username?)`、`dailyState(username?)`、`profession(username)`、`membership()`、`searchAt(keyword)`、`follow(usernameOrId, follow?)`、`unfollow(usernameOrId)`
- `FishPi.emoji`：`groups(page?)`、`items(group?, page?)`、`createGroup(name, sort?)`、`updateGroup(groupId, changes)`、`deleteGroup(groupId)`、`addExisting(groupId, emojiId, opts?)`、`addUrl(groupId, url, opts?)`、`updateItem(groupId, itemId, changes)`、`removeItem(groupId, itemId)`、`uploadUrl(url, opts?)`
- `FishPi.appearance`：`items()`、`shop()`、`purchase(productId, days?)`
- `FishPi.profession`：`me()`、`detail(id)`、`records(id, page?, size?)`、`ranking(id, page?, size?)`、`progress(page?, size?)`、`levels(id)`

### 社区

- `FishPi.article`：`list({page?, size?, tag?, sort?, type?})`、`detail(id)`、`heat(id)`、`drafts(page?, size?)`、`draft(id)`、`publish(article)`、`saveDraft(draft)`、`deleteDraft(id)`、`comment(id, content, opts?)`、`follow(id)`、`unfollow(id)`、`watch(id, watch?)`、`vote(id, direction?)`、`voteComment(id, direction?)`、`thank(id)`、`thankComment(id)`、`reward(id, points?)`
- `FishPi.breeze`：`list(page?, size?)`、`send(content)`
- `FishPi.notice`：`list({page?, size?, type?, status?})`、`unread()`、`markAllRead()`

### 聊天与私信

- `FishPi.chat`：`history({size?, before?})`、`around(messageId, size?)`、`send(content)`、`sendWithClient(content, client, version)`、`react(messageId, emoji)`、`revoke(messageId)`、`discuss(content)`、`barrage(content, color?, cost?)`、`barragePrice()`、`appearance()`、`setAppearance({bubbleId?, frameId?, redPacketSkinId?})`、`upload(name, dataBase64, mediaType?)`、`sendRedPacket({type?, money, count?, content})`、`openRedPacket(messageId)`、`setClientType(client, version)`、`clearClientType()`、`onMessage(handler)`、`onEvent(handler)`
- `FishPi.privateChat`：`sessions(page?)`、`history(peer, {size?, before?})`、`send(peer, content)`、`revoke(messageId)`、`markRead(peer)`、`onMessage(handler)`
- `FishPi.points`：`transfer(username, amount, memo?)`、`purchaseAppearance(productId, days?)`
- `FishPi.http`：`request(options)`、`get(url, options?)`、`post(url, body, options?)`、`stream(options, handlers)`、`abortStream(streamId)`
- `FishPi.storage`：`get(key, fallback?)`、`set(key, value)`、`remove(key)`
- `FishPi.ui`：`page(title, builder)`、`dialog(title, builder)`、`show(title, builder)`、`showDialog(title, builder)`、`toast(text)`、`notify(textOrOptions)`、`copy(text)`、`exportCard(options)`

### 参数说明

- `article.list`：`sort` 支持 `latest/new/all/active/hot/comments`，`type` 支持 `all/recent/long/longform`，`tag` 用于过滤标签。
- `article.publish` / `article.saveDraft`：字段包括 `title, content, tags, tag, type, kind, articleType, anonymous, rewardPoint, rewardContent, qnaOfferPoint, commentable, notifyFollowers, showInList, statement, columnId, columnTitle, chapterNo, draftId`；`type` 可为 `0/1/2/5/6`。
- `article.vote` / `article.voteComment`：`direction` 可为 `'up' | true`、`'down' | false`、`'clear'`。
- `chat.barrage`：`color` 为 `#RRGGBB`，`cost` 可省略；传入时必须等于当前价格，否则返回 `price_changed`。
- `chat.sendRedPacket`：支持 `random`（默认）和 `average`；`money` 32–10240，`count` 1–100，`content` 最多 20 字。
- `chat.upload`：`mediaType` 省略时按文件名推断。聊天室发送、讨论、弹幕等操作可能返回 `confirmation_required` 错误，请提示用户到 App 原生页面确认。
- `privateChat` 的 `peer` 可以是用户名或用户 ID。
- `notice.list`：`type` 支持 `all/other/commented/comment/reply/at/following/follow/point/broadcast/sys-announce/sysAnnounce/system`，`status` 支持 `all/read/unread`。
- `profession`：`id` 为数字字符串；`progress` 返回 `{list, pagination, primaryProfessionId}`，`levels` 返回当前等级和等级列表。

## 事件与实时监听

`FishPi.events` 提供 `on`、`chatMessage`、`chatEvent`、`privateMessage`、`toolbar`、`menu`、`uiAction`、`stream` 订阅方法，均返回取消订阅函数。也可以使用 `FishPi.on(event, fn)` 和 `FishPi.off(event, fn)`。

- `chatMessage`（`FishPi.chat.onMessage`）：聊天室新消息，字段含 `oId, userName, userNickname, userAvatarURL, content, contentKind, time, authorId`；红包消息另带 `redPacket` 摘要。覆盖所有消息类型，不补发历史。
- `chatEvent`（`FishPi.chat.onEvent`）：聊天室原始实时事件，公共字段为 `type`：

  | `type` | 附带字段 |
  | --- | --- |
  | `message` / `barrage` | `message` |
  | `revoke` | `messageId` |
  | `reaction` | `messageId, actorReaction, actorUserId, unavailable, reactions` |
  | `redPacket` | `id, messageId, count, got, whoGive, actor, actorId, createdAt` |
  | `presence` | `id, text, username, avatarUrl, joined, createdAt, mountId, mountVersion` |
  | `discuss` | `topic, revision` |

- `privateMessage`（`FishPi.privateChat.onMessage`）：私聊会话列表出现对方的新消息时触发，字段为 `peerId, userName, nickname, avatar, messageId, preview, sentAt, unread`。这是会话摘要而非完整正文；完整内容请用 `FishPi.privateChat.history(peer, {size?, before?})` 读取。
- `toolbarAction`：`entryId, actionId, context`。文章场景的 `context` 含 `id, title, author, markdown`。
- `menuAction`：`scene, actionId, message`，`message` 为公开消息投影。
- `uiAction`：文档内按钮与表单的交互事件。

实时事件只在 App 前台且插件运行期间投递，不补发离线或历史消息；场景专用插件离开对应场景、切到后台或停用后订阅随 isolate 失效，重新进入后需要重新注册。全局插件在页面切换时保持运行和订阅，切到后台或停用后同样失效。例如 `@scenes global` 的红包助手可以在用户浏览帖子时自动抢聊天室红包。

```javascript
FishPi.chat.onMessage(message => {
    FishPi.ui.notify(`${message.userNickname || message.userName}: ${message.content}`);
});

FishPi.chat.onEvent(event => {
    if (event.type === 'discuss') FishPi.ui.notify(`话题更新：${event.topic}`);
});

FishPi.privateChat.onMessage(summary => {
    FishPi.ui.notify(`来自 ${summary.nickname || summary.userName} 的新私信`);
});
```

## 工具与菜单

声明式入口：

```javascript
FishPi.toolbar({
    id: 'reader',
    title: '阅读卡片',
    actions: [{
        id: 'show',
        label: '查看正文',
        onClick: event => {
            // event.context
        }
    }]
}).then(toolbar => toolbar.unregister());

FishPi.menu({
    id: 'msg-tools',
    label: '查看发送者',
    scene: 'chatRoom',
    onClick: event => {
        // event.message
    }
}).then(menu => menu.unregister());
```

- `FishPi.toolbar(entry)` 支持单个入口或入口数组；`FishPi.toolbar.clear()` 清除本插件全部工具栏入口，`FishPi.toolbar.unregister(id)` 按 ID 移除。
- `FishPi.menu(entry)` 支持单个入口或入口数组；`FishPi.menu.clear()` 清除本插件全部菜单入口，`FishPi.menu.unregister(id)` 按 ID 移除。
- 动作字段：`id, label, subtitle?, enabled?, onClick`；菜单的 `scene` 默认为 `chatRoom`。
- 工具栏和菜单在离开场景或停用时自动移除；全局插件注册的工具栏在页面切换后仍保留，菜单仍在聊天室生效；同一插件内的入口 ID 不能重复。

低层的 `fishpi.toolbar.register` 和 `fishpi.menu.register` 仍可使用，但不会自动管理回调，推荐使用上面的声明式接口。

## 原生页面与对话框

`FishPi.ui.show(title, build)` 打开页面；`build(page)` 同步构建内容并返回后，可以继续异步更新。`FishPi.ui.dialog` / `showDialog` 打开对话框。也可以使用 `FishPi.ui.page(title, build)` 或 `FishPi.ui.dialog(title, build)` 取得对象后调用 `open()`。

构建器支持：

- 内容：`text`、`markdown`、`image`、`divider`、`space`、`json`、`card`、`section`、`row`、`columns`、`tabs`、`list`、`table`、`stat`、`userCard`、`articleCard`。
- 操作：`button(label, fn)`、`actionBar`。按钮回调在点击时执行，可以异步。
- 表单：`input`、`textarea`、`number`、`select`、`switch`、`chips`、`slider`；通过 `uiAction` 或按钮回调读取提交值。
- 状态：`loading`、`empty`、`error`。
- 流式文本：`const stream = page.stream({markdown: true}); stream.push(text); stream.done();`，只更新本地文档，不发起网络请求。
- 重建：`page.nodes.length = 0` 后重新构建，再 `await page.update()`；`page.close()`、`page.clear()`、`await page.open()` 可用。

图片与外链不会自动加载；Markdown 中的图片和链接由用户确认后交给浏览器。`FishPi.ui.toast(text)` 在聊天室显示本地提示，`FishPi.ui.notify` 显示带插件署名的 App 内通知，`FishPi.ui.copy` 复制本地文本，`FishPi.ui.exportCard` 导出本地卡片。这些操作都不访问服务器。

## 网络存储与限制

```javascript
const response = await FishPi.http.get('https://example.com/data.json');
const result = await FishPi.http.request({
    url: 'https://example.com/api',
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ a: 1 })
});
```

- `FishPi.http.request` 仅接受 `http(s)`：请求头最多 16 个，正文最多 1 MiB，响应最多 2 MiB，超时 1–120 秒；`get`/`post` 在非 2xx 时抛出 `status` 为 HTTP 状态码的错误。
- `FishPi.http.stream(options, { chunk, done, error })` 发起流式请求，返回 `{ streamId, abort }`；事件名为 `httpStream`，`type` 为 `chunk`、`done` 或 `error`。插件停止、重载、切到后台或场景专用插件离开场景时未完成的流会被取消；全局插件切换页面不会取消。
- `await FishPi.storage.get(key, fallback?)` 读取并自动 `JSON.parse`；`await FishPi.storage.set(key, value)` 自动 `JSON.stringify`；`await FishPi.storage.remove(key)` 删除键。数据按账号、文件和插件版本隔离；最多 64 个键，单值 8192 字符，总值 65536 字符。
- 单脚本最大 2 MiB。每个 isolate 堆限额 16 MB，启动上限 10 秒、单次求值 2 秒；一次求值内最多处理 16 条请求/32 次往返。长期阻塞会显示运行错误；脚本应显示空态、错误与显式重试，不要忙等或轮询。

## 积分与外观

- `FishPi.points.transfer(username, amount, memo?)`：收款人必须是已存在的用户名且不能是本人；金额至少 2，备注最多 128 字。宿主先解析收款人并核对当前账号，再通过 App 的转账订单记录提交；结果不确定时返回审核中，不会静默重发。
- `FishPi.points.purchaseAppearance(productId, days?)`：`days` 只能为 7 或 30；按当前目录与报价提交，复用 App 的购买记录。商品下架、报价变化或积分不足会直接失败，不扣积分。
- `FishPi.appearance.purchase` 使用同一购买流程。发起写操作前请向用户展示金额、对象与用途，并分别处理失败与「审核中」。

## 完整示例

下面的聊天室助手监听新消息，回应 `!回声`，并在工具栏中查询弹幕价格：

```javascript
// ==FishPiPlugin==
// @name         聊天室助手
// @version      3.1.0
// @scenes       chatRoom
// ==/FishPiPlugin==

FishPi.chat.onMessage(message => {
    if (message.content !== '!回声') return;
    FishPi.run(async () => {
        await FishPi.chat.send(`收到：${message.content}`);
    });
});

FishPi.toolbar({
    id: 'assistant',
    title: '聊天助手',
    actions: [{
        id: 'price',
        label: '弹幕价格',
        async onClick() {
            const price = await FishPi.chat.barragePrice();
            await FishPi.ui.notify(`弹幕价格：${price.cost || price.amount} ${price.unit || '积分'}`);
        }
    }]
});
```

## 插件管理与调试

- 在插件管理页导入 `.js` 文件或从集市安装，安装后直接启用；停用后保留插件设置。
- 修改源码会覆盖原文件并立即重新启用；插件详情页显示文件头信息、场景与说明权限。
- 插件运行时错误会显示在插件管理页或通过 `FishPi.ui.notify` 提示。调试时可以使用 `FishPi.ui.notify`、`FishPi.ui.toast` 和 `FishPi.run`。
- 本地安装与集市安装不做来源限制；插件运行在独立 isolate 中，场景专用插件只在前台且处于对应场景时执行，`@scenes global` 插件在前台所有页面执行，切到后台仍会停止。

## 不兼容项

不提供原始 `apiKey`、账号凭据、`FishPiNative` 方法反射、能力目录外的方法、后台读取通知或私信、后台消息推送、修改待发文本和旧 `hook`。被移除的全局对象或方法不存在；旧的 `message` 事件也不再提供。

## 能力清单

下表由客户端能力目录生成，共 100 项。方法名用于 `FishPi.call` / `FishPi.raw`；权限列仅用于说明，不影响调用。

<details>
<summary>展开完整能力清单（100 项）</summary>

| 方法 | 执行方 | 说明权限 |
| --- | --- | --- |
| `addEmojiToGroup` | 账号与资料 | `emoji.write` |
| `addEmojiUrlToGroup` | 账号与资料 | `emoji.write` |
| `createEmojiGroup` | 账号与资料 | `emoji.write` |
| `deleteEmojiGroup` | 账号与资料 | `emoji.write` |
| `getAppearanceItems` | 账号与资料 | `plugin.read` |
| `getAppearanceShop` | 账号与资料 | `plugin.read` |
| `getEmojiGroupItems` | 账号与资料 | `plugin.read` |
| `getEmojiGroups` | 账号与资料 | `plugin.read` |
| `getMembership` | 账号与资料 | `plugin.read` |
| `getProfessionDetail` | 账号与资料 | `plugin.read` |
| `getProfessionMe` | 账号与资料 | `plugin.read` |
| `getProfessionRanking` | 账号与资料 | `plugin.read` |
| `getProfessionRecords` | 账号与资料 | `plugin.read` |
| `getUser` | 账号与资料 | `plugin.read` |
| `getUserActivity` | 账号与资料 | `plugin.read` |
| `getUserArticles` | 账号与资料 | `plugin.read` |
| `getUserBreezemoons` | 账号与资料 | `plugin.read` |
| `getUserDailyState` | 账号与资料 | `plugin.read` |
| `getUserMedals` | 账号与资料 | `plugin.read` |
| `getUserPoints` | 账号与资料 | `plugin.read` |
| `getUserProfession` | 账号与资料 | `plugin.read` |
| `getUserProfile` | 账号与资料 | `plugin.read` |
| `removeEmojiFromGroup` | 账号与资料 | `emoji.write` |
| `searchAtUsers` | 账号与资料 | `plugin.read` |
| `updateEmojiGroup` | 账号与资料 | `emoji.write` |
| `updateEmojiItem` | 账号与资料 | `emoji.write` |
| `uploadEmojiUrl` | 账号与资料 | `emoji.write` |
| `deleteArticleDraft` | 社区 | `article.write` |
| `followArticle` | 社区 | `article.write` |
| `followUser` | 社区 | `article.write` |
| `getArticleDetail` | 社区 | `plugin.read` |
| `getArticleDraftDetail` | 社区 | `plugin.read` |
| `getArticleDrafts` | 社区 | `plugin.read` |
| `getArticleHeat` | 社区 | `plugin.read` |
| `getArticles` | 社区 | `plugin.read` |
| `getBreezemoons` | 社区 | `plugin.read` |
| `getNotices` | 社区 | `plugin.read` |
| `getNoticeUnreadCount` | 社区 | `plugin.read` |
| `publishArticle` | 社区 | `article.write` |
| `rewardArticle` | 社区 | `article.write` |
| `saveArticleDraft` | 社区 | `article.write` |
| `sendArticleComment` | 社区 | `article.write` |
| `sendBreezemoon` | 社区 | `breeze.write` |
| `thankArticle` | 社区 | `article.write` |
| `thankComment` | 社区 | `article.write` |
| `unfollowArticle` | 社区 | `article.write` |
| `unfollowUser` | 社区 | `article.write` |
| `voteArticle` | 社区 | `article.write` |
| `voteComment` | 社区 | `article.write` |
| `watchArticle` | 社区 | `article.write` |
| `getChatAppearance` | 聊天室 | `plugin.read` |
| `getChatRoomBarragerCost` | 聊天室 | `plugin.read` |
| `getChatRoomHistory` | 聊天室 | `plugin.read` |
| `getChatRoomMessagesAround` | 聊天室 | `plugin.read` |
| `openRedPacket` | 聊天室 | `chat.redpacket` |
| `reactChatRoomMessage` | 聊天室 | `chat.write` |
| `revokeChatRoomMessage` | 聊天室 | `chat.write` |
| `sendChatRoomBarrager` | 聊天室 | `chat.write` |
| `sendChatRoomMessage` | 聊天室 | `chat.write` |
| `sendChatRoomMessageWithClientType` | 聊天室 | `chat.write` |
| `sendRedPacket` | 聊天室 | `chat.redpacket` |
| `setChatAppearance` | 聊天室 | `chat.appearance` |
| `setChatRoomDiscuss` | 聊天室 | `chat.write` |
| `uploadChatFile` | 聊天室 | `file.upload` |
| `getPrivateChatHistory` | 私信与通知 | `plugin.read` |
| `getPrivateChatSessions` | 私信与通知 | `plugin.read` |
| `markAllNoticesRead` | 私信与通知 | `notice.write` |
| `markPrivateChatRead` | 私信与通知 | `message.write` |
| `revokePrivateChatMessage` | 私信与通知 | `message.write` |
| `sendPrivateChatMessage` | 私信与通知 | `message.write` |
| `profession.levels` | 职业 | `profession.progress.read` |
| `profession.progress` | 职业 | `profession.progress.read` |
| `profession.ranking` | 职业 | `profession.ranking.read` |
| `profession.records` | 职业 | `profession.records.read` |
| `app.notify` | 宿主 | — |
| `chat.clearClientType` | 宿主 | — |
| `chat.setClientType` | 宿主 | — |
| `http.request` | 宿主 | `http.request` |
| `http.stream.abort` | 宿主 | `http.request` |
| `http.stream.start` | 宿主 | `http.request` |
| `menu.clear` | 宿主 | `room.message.read` |
| `menu.register` | 宿主 | `room.message.read` |
| `menu.unregister` | 宿主 | `room.message.read` |
| `purchaseAppearanceItem` | 宿主 | `points.write` |
| `storage.get` | 宿主 | — |
| `storage.remove` | 宿主 | — |
| `storage.set` | 宿主 | — |
| `systemMessage` | 宿主 | — |
| `toolbar.clear` | 宿主 | — |
| `toolbar.register` | 宿主 | — |
| `toolbar.unregister` | 宿主 | — |
| `transferPoint` | 宿主 | `points.write` |
| `ui.clear` | 宿主 | — |
| `ui.close` | 宿主 | — |
| `ui.copy` | 宿主 | — |
| `ui.exportCard` | 宿主 | — |
| `ui.open` | 宿主 | — |
| `ui.streamEnd` | 宿主 | — |
| `ui.streamPush` | 宿主 | — |
| `ui.update` | 宿主 | — |

</details>

## 自定义主题

FishPi Android 的分享主题使用 `.fpt` 主题包。主题包会把颜色、圆角、边距、边框、层级、聊天背景和预览图一起交给 App，App 再映射到 Compose 原生 UI、聊天室消息、插件 UI、帖子、资料页、清风明月和红包等界面。

主题可以在 App 内进入「我的 -> 设置 -> 主题」后编辑或导入。导入文件必须使用 `.fpt` 后缀，不能直接导入 `.json`。

### 主题包结构

`.fpt` 是 zip 格式的文件，包内路径使用 `/` 分隔。

```text
theme.fpt
├─ theme.json
├─ assets/
│  └─ wallpaper.png
└─ previews/
   ├─ chat.png
   ├─ chatroom.png
   ├─ home.png
   ├─ article.png
   └─ profile.png
```

`theme.json` 必须存在。`assets` 和 `previews` 可以不放；没有预览图时，App 会使用本地实时预览。

### theme.json 示例

```json
{
  "schema": 1,
  "previewTemplate": "fishpi-mobile-v1",
  "name": "Deep Blue Lime",
  "description": "深蓝、荧光绿、白色内容层",
  "colorScheme": "light",
  "colors": {
    "base-100": "#F3F8FF",
    "base-200": "#FFFFFF",
    "base-300": "#E9F2FF",
    "base-content": "#08233F",
    "primary": "#08233F",
    "primary-content": "#FFFFFF",
    "secondary": "#0B5C93",
    "secondary-content": "#FFFFFF",
    "accent": "#7CFF52",
    "accent-content": "#08233F",
    "neutral": "#B7C4D3",
    "neutral-content": "#5D7188",
    "info": "#0B5C93",
    "success": "#42D94D",
    "warning": "#EAB308",
    "error": "#E53935",
    "message-outgoing": "#EAF4FF"
  },
  "radius": {
    "radius-selector": 40,
    "radius-field": 18,
    "radius-box": 12
  },
  "spacing": {
    "page": 14,
    "section": 12,
    "item": 8,
    "control": 10
  },
  "border": {
    "border": 1,
    "opacity": 0.2
  },
  "depth": {
    "depth": 0.12
  },
  "wallpaper": {
    "image": "assets/wallpaper.png"
  }
}
```

### 字段说明

| 字段 | 必填 | 说明 |
|------|------|------|
| `schema` | 是 | 当前固定为 `1` |
| `previewTemplate` | 是 | 当前固定为 `fishpi-mobile-v1` |
| `name` | 是 | 主题名称，显示在主题列表中 |
| `description` | 否 | 主题说明 |
| `colorScheme` | 否 | `light` 或 `dark`；不填时使用默认深色规则 |
| `colors` | 是 | 颜色表 |
| `radius` | 否 | 圆角设置 |
| `spacing` | 否 | 间距设置 |
| `border` | 否 | 边框设置 |
| `depth` | 否 | 层级强度 |
| `wallpaper.image` | 否 | 聊天背景图片，可以是包内相对路径或 `https://...` |

颜色值必须是 `#RRGGBB` 格式，例如 `#08233F`。不支持透明度写在主题颜色里；透明度由 App 组件自己控制。

`wallpaper.image` 推荐写包内相对路径，例如 `assets/wallpaper.png`。导入后 App 会复制到私有目录，断网也能显示。也可以填写 `https://...` 图片地址，适合不想把图片放进主题包的情况。

包内路径不能使用绝对路径、空路径或 `../`。图片支持 `png`、`jpg`、`jpeg`、`webp`、`gif`、`svg`。

#### colors

| 字段 | 用途 |
|------|------|
| `base-100` | 页面背景 |
| `base-200` | 内容底色，例如主要内容面、列表项和普通容器 |
| `base-300` | 控件底色，例如输入框、轻按钮和二级区域 |
| `base-content` | 正文文字 |
| `primary` | 主色，用于关键操作、强选中态和主要视觉边界 |
| `primary-content` | 主色上的文字或图标 |
| `secondary` | 链接、用户名、@ 信息等辅助品牌色 |
| `secondary-content` | secondary 上的文字或图标 |
| `accent` | 强调点，例如当前状态、关键提示、引用线 |
| `accent-content` | accent 上的文字或图标 |
| `neutral` | 边界、分割线、弱色块来源 |
| `neutral-content` | 辅助文字、时间、客户端名、说明文字 |
| `info` | 信息状态，也用于部分工具入口 |
| `success` | 成功、已连接、在线状态 |
| `warning` | 警告、正在重连、需要注意的状态 |
| `error` | 错误、危险操作、红包业务强调 |
| `message-outgoing` | 自己发送的消息气泡 |

建议：

- `base-content` 和 `base-100/base-200` 要有足够对比度，否则正文会难读。
- `primary` 不要太亮或太刺眼，它会出现在关键操作和选中态。
- `success/warning/error` 是语义色，不建议为了配色统一而改成同一种颜色。
- 红包会保留一部分业务红色，但会读取 `error` 作为危险和红包相关强调色。

#### radius

| 字段 | 范围 | 用途 |
|------|------|------|
| `radius-selector` | `0` - `40` | 胶囊、状态标签、选择器 |
| `radius-field` | `0` - `40` | 输入框、按钮、控制条 |
| `radius-box` | `0` - `40` | 卡片、消息气泡、浮层容器 |

单位是 dp。想要接近胶囊效果时，把 `radius-selector` 调到 `40` 即可。

#### spacing

| 字段 | 范围 | 用途 |
|------|------|------|
| `page` | `8` - `28` | 页面左右边距 |
| `section` | `6` - `28` | 大区块之间的距离和主要容器内距 |
| `item` | `4` - `20` | 图标、文字、列表项之间的普通间距 |
| `control` | `4` - `20` | 按钮、输入框、chip 内部留白 |

单位是 dp。想让 App 更松弛，可以先增加 `page` 和 `section`；觉得按钮或输入框太肥，可以降低 `control`。

#### border 与 depth

| 字段 | 范围 | 用途 |
|------|------|------|
| `border.border` | `0` - `3` | 描边粗细，单位 dp |
| `border.opacity` | `0` - `1` | 描边可见程度 |
| `depth.depth` | `0` - `1` | 层级强度，影响部分描边和轻层级表现 |

FishPi Android 尽量少用厚重阴影，所以层级主要通过底色、描边和透明度表达。觉得界面「框太多」时，可以降低 `border.opacity` 和 `depth`。

#### 预览图

主题包可以放 5 张预览图：

| 文件 | 用途 |
|------|------|
| `previews/chat.png` | 聊天入口预览 |
| `previews/chatroom.png` | 聊天室详情预览 |
| `previews/home.png` | 首页预览 |
| `previews/article.png` | 帖子预览 |
| `previews/profile.png` | 我的页预览 |

建议预览图使用同一尺寸，例如 `1080x1920` 或 `720x1280`。后续如果接入主题上传接口，服务端也会按同一套模板生成这些预览图。

### 制作建议

1. 先确定 `base-100/base-200/base-300/base-content`，保证页面和文字可读。
2. 再设置 `primary/secondary/accent`，控制主操作、链接和强调点。
3. 最后设置 `success/warning/error`，不要破坏连接状态、错误状态和红包提示的语义。
4. 圆角不要全部拉满。通常 `radius-box` 比 `radius-field` 小一点会更稳。
5. 如果界面显得拥挤，优先增加 `page` 和 `section`；如果控件显得肥大，降低 `control`。
