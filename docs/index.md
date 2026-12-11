---
title: FishPi Android 扩展开发指南
description: FishPi Android 主题与插件系统开发文档
---

# FishPi Android 扩展开发指南

本文针对 V3 账号绑定插件和 `.fpt` 主题。插件不接触 App 的登录凭据，系统也不会替插件自动批准授权。

## 自定义主题

FishPi Android 的分享主题使用 `.fpt` 主题包。主题包会把颜色、圆角、边距、边框、层级、聊天背景和预览图一起交给 App，App 再映射到 Compose 原生 UI、聊天室消息、插件 UI、帖子、资料页、清风明月和红包等界面。

主题可以在 App 内进入 `我的 -> 设置 -> 主题` 后编辑或导入。导入文件必须使用 `.fpt` 后缀，不能直接导入 `.json`。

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

### 顶层字段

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

### colors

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

### radius

| 字段 | 范围 | 用途 |
|------|------|------|
| `radius-selector` | `0` - `40` | 胶囊、状态标签、选择器 |
| `radius-field` | `0` - `40` | 输入框、按钮、控制条 |
| `radius-box` | `0` - `40` | 卡片、消息气泡、浮层容器 |

单位是 dp。想要接近胶囊效果时，把 `radius-selector` 调到 `40` 即可。

### spacing

| 字段 | 范围 | 用途 |
|------|------|------|
| `page` | `8` - `28` | 页面左右边距 |
| `section` | `6` - `28` | 大区块之间的距离和主要容器内距 |
| `item` | `4` - `20` | 图标、文字、列表项之间的普通间距 |
| `control` | `4` - `20` | 按钮、输入框、chip 内部留白 |

单位是 dp。想让 App 更松弛，可以先增加 `page` 和 `section`；觉得按钮或输入框太肥，可以降低 `control`。

### border 与 depth

| 字段 | 范围 | 用途 |
|------|------|------|
| `border.border` | `0` - `3` | 描边粗细，单位 dp |
| `border.opacity` | `0` - `1` | 描边可见程度 |
| `depth.depth` | `0` - `1` | 层级强度，影响部分描边和轻层级表现 |

FishPi Android 尽量少用厚重阴影，所以层级主要通过底色、描边和透明度表达。觉得界面“框太多”时，可以降低 `border.opacity` 和 `depth`。

### 预览图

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

## V3 插件

插件运行在系统 JavaScriptSandbox 的单独 isolate 中，没有 WebView 页面、DOM、网络、宿主对象或账号凭据。系统不支持独立终止及堆限额时，插件管理页显示运行错误，不启用旧引擎。

## 从文件到第一次点击

将以下源码保存成 `.js`，在插件管理页导入。导入或从集市安装都不会启用插件。先审阅源码，再为当前账号确认能力。改源码或重新安装需要重新确认；原有版本的授权与设置不会自动迁移。

```javascript
// ==FishPiPlugin==
// @name         阅读卡片
// @version      3.0.0
// @scenes       article
// @permissions  article.visible.read
// ==/FishPiPlugin==

fishpi.toolbar.register({id: 'reader', title: '阅读卡片', actions: [{id: 'show', label: '查看正文'}]});
on('toolbarAction', e => {
    if (e.entryId !== 'reader' || e.actionId !== 'show' || !e.context) return;
    const doc = ui.page(e.context.title);
    doc.text(e.context.author).markdown(e.context.markdown).open();
});
```

`@name` 必填；`@author`、`@version`、`@scenes`、`@permissions` 可选。列表用英文逗号分隔。支持 `chatRoom` 和 `article`；场景留空表示这两种前台场景，不表示后台或全 App。未知场景或权限会阻止启用。文件名而非 `@name` 是插件标识。账号切换、进入其他场景、后台或停用时，旧 isolate、入口、文档与回调失效。不要依赖内存跨页面保留。

## 本地授权和数据范围

| `@permissions` | 对应事件或调用 | 返回数据 |
| --- | --- | --- |
| `room.message.read` | `message`、`menuAction.message` | 前台公开聊天室中新到或由用户选中的普通消息正文；不投递即时弹幕动画。含 `oId, userName, userNickname, content, contentKind, time`；不提供私聊、历史补读、撤回消息、红包、原始事件或完整账号。 |
| `article.visible.read` | 用户点击文章工具的 `toolbarAction.context` | 当前阅读的 `id, title, author, markdown`；没有任意文章查询。 |
| `profession.progress.read` | `profession.progress`、`profession.levels` | 本账号可见的职业、等级路线。 |
| `profession.records.read` | `profession.records` | 本账号的职业经验记录。 |
| `profession.ranking.read` | `profession.ranking` | 当前会话可见的职业排名，不返回头像或全部用户资料。 |

这些名称是客户端自己的授权，不是服务端 scope。职业读取仍按该账号的 V3 会话执行；服务端拒绝会原样表现为失败，不会改用其他账号重试。

`await fishpi.call(method, args)` 接受上表中的明确业务名。成功返回 `{ok:true,data}`；失败返回 `{ok:false,error,code}`，可能另有 `status` 和 `retryAfter`。职业 ID 必须是 1–19 位数字字符串。`page` 为正整数，默认 1；`size` 为 1–50 的整数，默认 20。下表为全部业务调用，没有透传其他参数的入口。

| 方法 | 参数 | `data` |
| --- | --- | --- |
| `profession.progress` | `{page?,size?}` | `primaryProfessionId`, `list:[{id,name,level,experience,retired}]`, `pagination` |
| `profession.levels` | `{id}` | `name,level,levels:[{name,experience,description}]` |
| `profession.records` | `{id,page?,size?}` | `list:[{action,delta,time}]`, `pagination` |
| `profession.ranking` | `{id,page?,size?}` | `list:[{rank,userName,name,level}]`, `pagination` |

`pagination` 含 `page,size,total,pageCount`；只有 `page < pageCount` 才请求下一页，不自动重发失败操作。

## 工具、表单与本地设置

- `on(name, fn)` / `off(name, fn)`：事件为 `message`、`toolbarAction`（`entryId,actionId`）、`menuAction`（`scene,actionId,message`）及 `uiAction`（`actionId,nodeId,values`）。工具/菜单只能触发当前场景、当前插件注册且未禁用的动作。
- `fishpi.toolbar.register({id,title,actions:[{id,label,enabled?}]})`；`fishpi.menu.register({id,label,scene:'chatRoom'})` 需公开消息读取授权。两者支持 `unregister(id)` 和 `clear()`。
- `ui.dialog(title)`、`ui.page(title)` 生成原生文档。打开新文档必须响应本插件的一次新用户点击（先 `open()` 再异步加载和 `update()`）；不能由后台任务、消息到达或初始化时弹出。已关闭的文档不能用 `update()` 重新打开。
- `text/markdown/image/divider/space/json/card/section/row/columns/tabs/list/table/stat/userCard/articleCard` 构建内容；`button(label, fn)` 和 `actionBar` 接收可见点击。`input/textarea/number/select/switch/chips/slider` 提供普通表单值；不要收集密码、验证码等敏感信息。`loading/empty/error` 显示操作状态。
- `page.nodes.length = 0` 后重新构建内容，再 `await page.update()`。`page.stream({markdown:true})` 返回 `push/set/done`，仅更新该文档的本地文本，不发起网络连接。Markdown 不自动下载外链图片；图片和链接需用户确认后交给浏览器。
- `ui.toast(text)` 在聊天室显示本地插件提示；`ui.notify(text)` 显示有插件署名的 App 内提示。都不能发送服务器消息。
- `await storage.get(key, fallback)`；`await storage.set(key, jsonValue)`。按账号、文件和安装版本隔离；最多 64 个键，单值 8192 字符，总值 65536 字符。不要存放账号凭据。`storage` 不再是同步接口。
- 单脚本最大 2 MiB；每账号最多授权 8 个。过量请求、长期阻塞或不支持安全沙箱会停用当前运行实例，并在管理页留下错误。脚本应显示空态、错误与显式重试，而不是忙等、轮询或在加载时无条件弹窗。

## 不兼容项

不提供原始 `apiKey`、全局当前用户、`FishPiNative` 方法反射、任意路径/HTTP/SSE、访问令牌、上传导出、后台读通知/私信、复制剪贴板、修改待发文本、发帖/发消息、红包、隐私写入或其他 SDK 写操作。旧 `hook` 会报错；未开放的 `fishpi.call` 返回失败；被移除的全局对象或方法不存在。原生 UI 的图片、外链和敏感输入也不是隐形网络或收集通道。请按实际需要声明权限、改用只读投影，或让用户在可信的 App 原生页面完成写操作。
