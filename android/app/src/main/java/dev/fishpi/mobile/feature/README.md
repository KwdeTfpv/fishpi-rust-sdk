# Android 界面与能力入口

`feature` 不再按旧页签装配界面。下表从实际入口说明修改一个功能时应先看哪里。

| 问题 | 入口 | 所有权 |
|---|---|---|
| 从哪里启动、登录或切换账号？ | [RebuildApp](../apphost/RebuildApp.kt)、[身份域](../domain/session/) | 主身份、账号作用域与外观授权分离；冻结的会话存储仍是凭据来源。 |
| 一个目的地由谁显示，返回哪里？ | [AccountHost](../apphost/AccountHost.kt)、[Navigation](../ui/nav/Navigation.kt) | 首页、帖子、我的为根；聊天是压栈动作。打开详情、通知及私聊不会制造中间页面。 |
| 同一皮肤为什么有三种布局？ | [SceneHost](../apphost/SceneHost.kt)、[LayoutBindings](../apphost/LayoutBindings.kt)、[kit](../ui/kit/) | 旧皮肤控制视觉值；A/B/C 及 C 材质为独立绑定，未写入主题 JSON。 |
| 首页的工作、推荐、动态从哪里来？ | [首页](../ui/shell/Home.kt)、[摸鱼面板](../compat/routes/LegacyDashboard.kt)、[公共动态](../domain/feed/) | 首页及面板共用 `HomeController`，公共流与发布共用账号级动态域。 |
| 聊天室及私聊的连接和渲染在哪里？ | [房间](../compat/room/)、[消息呈现](../shared/message/)、[私聊](../domain/privatechat/)、[进程实时连接](../realtime/) | 进程总览与单个会话分开；聊天室和私聊只共享适用的行及媒体能力。 |
| 通知、帖子、资料和交易在哪里？ | [通知](../domain/notice/)、[阅读与发布](../domain/article/)、[资料与职业](../compat/profile/)、[集市](../compat/market/) | 界面通过各域持有的状态和动作交互，支付、授权与写入取真实服务结果。 |
| 编辑皮肤、管理插件及响应插件文档在哪里？ | [皮肤库](../compat/skins/)、[插件管理](../compat/plugins/)、[插件文档](../ui/plugins/)、[设置与关于](../compat/preferences/) | 包资源归属由应用宿主管理，插件文档桥保留引擎调用接口。 |

冻结的 [Kotlin 数据层](../data/) 和 Rust JNI 继续提供业务事实。`feature` 中保留的 controller、mapper 和引擎桥仍有生产调用，不代表对应旧页面仍在使用。新页面依赖约束由已有的 `checkUiContract` 随构建检查。
