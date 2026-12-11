# FishPi Rust SDK

本分支面向摸鱼派 V3 API。它是 `fishpi-sdk` 1.x 的不兼容重写：`FishPi` 持有站点与连接池，登录得到的 `Session` 才代表账号。两个账号用两个会话；不要在全局变量里切换 token。这里的调用方式适用于本地重写分支，不表示 crates.io 已发布这个版本。

## 在本地使用

```toml
[dependencies]
fishpi-sdk = { path = "../rust-sdk" }
```

将路径改为本机仓库根目录。在 Tokio 异步运行时内调用。下面的函数接收登录表单输入，读取当前账号名称，不保存密码或输出凭据：

```rust
use fishpi_sdk::{Error, FishPi, LoginOutcome, PasswordLogin};

async fn load_account_name(
    site: &FishPi,
    name_or_email: &str,
    password: &str,
    mfa_code: Option<&str>,
) -> Result<LoginOutcome, Error> {
    let outcome = site.login(PasswordLogin {
        name_or_email,
        password,
        mfa_code,
        device_id: None,
    }).await?;
    if let LoginOutcome::Authenticated(session) = &outcome {
        let me = session.profile().current().await?;
        println!("已登录：{}", me.user_name);
    }
    Ok(outcome)
}
```

用 `FishPi::new()?` 创建站点。第一次提交时令 `mfa_code` 为 `None`；若得到 `LoginOutcome::MfaRequired`，向本人请求验证码，再随表单提交。OAuth/PKCE 与官方扫码是另外两种授权流程，不是密码登录的前置步骤。

## 按用户动作调用

```rust
use fishpi_sdk::{Error, Session, notifications::{NotificationQuery, ReadStatus}};

async fn inbox(session: &Session) -> Result<(), Error> {
    let mut query = NotificationQuery::default().with_page(1, 20)?;
    query.status = ReadStatus::Unread;
    let page = session.notifications().list(query).await?;
    let counts = session.notifications().unread_count().await?;
    println!("本页 {} 条，未读共 {} 条", page.list.len(), counts.total);
    Ok(())
}
```

读取通知不会标为已读。其他领域同理：读取聊天室历史、获取文章内容、保存草稿和发布文章是不同的操作。SDK 不提供可以任意指定 URL、凭据及 JSON 的业务代理。

- **续期与退出**：`Session` 的克隆共享同一份轮换状态。只在当前进程使用时无需存储；要支持重启，宿主须提供支持原子比较交换、安全加密的 `WebsiteSessionStore` 或 `DelegatedSessionStore`。两类记录不能混存。不要把记录写入日志、普通偏好或配置文件。
- **写操作**：需要幂等键的动作显式接收 `IdempotencyKey`。一笔逻辑操作保留原键和相同参数；遇到超时、确认提示或状态冲突，不要自动换键重发。与积分有关的业务尤其应区分原交易回执与当前状态。
- **实时**：`session.subscribe(Channel::…)` 订阅一个频道。`Ready`、`Reconnecting`、`Reconcile` 和领域事件含义不同。连接恢复或事件溢出时，用同账号的 `Subscription::reconcile` 读取当前视图；WebSocket 不是历史数据库。离开场景时取消或释放订阅。
- **权限与错误**：以服务器的实际授权为准。`Error::Api` 携带状态、业务码和可用的重试时间；`SessionExpired`、网络失败、协议错误和凭据存储失败应分别处理。管理权限快照不代替鉴权。

协议说明：[摸鱼派 V3 中文参考](https://fishpi.cn/api-docs/v3-reference)。该页面可能需要登录。

本项目采用 [MIT 许可证](LICENSE)。
