use std::borrow::Cow;

use fishpi_sdk::Error;
use serde_json::{Value, json};

pub(crate) type NativeResult<T> = Result<T, NativeError>;

pub(crate) struct NativeError {
    kind: &'static str,
    message: Cow<'static, str>,
    code: Option<&'static str>,
    status: Option<u16>,
    retry_after: Option<u64>,
    session_retained: Option<bool>,
}

impl NativeError {
    fn new(kind: &'static str, message: impl Into<Cow<'static, str>>) -> Self {
        Self {
            kind,
            message: message.into(),
            code: None,
            status: None,
            retry_after: None,
            session_retained: None,
        }
    }

    pub(crate) fn invalid(message: &'static str) -> Self {
        Self::new("invalid", message)
    }

    pub(crate) fn protocol(message: &'static str) -> Self {
        Self::new("protocol", message)
    }

    pub(crate) fn internal() -> Self {
        Self::new("internal", "本地服务不可用")
    }

    pub(crate) fn expired() -> Self {
        Self::new("expired", "会话已失效，请重新登录")
    }

    pub(super) fn mfa() -> Self {
        Self::new("mfa_required", "请输入两步验证码").with_code("mfa_required")
    }

    pub(crate) fn with_code(mut self, code: &'static str) -> Self {
        self.code = Some(code);
        self
    }

    pub(super) fn logout_outcome(mut self, retained: bool, message: &'static str) -> Self {
        self.session_retained = Some(retained);
        self.message = Cow::Borrowed(message);
        self
    }

    pub(crate) fn json(self) -> Value {
        let mut error = json!({"kind": self.kind, "message": self.message});
        if let Some(v) = self.code {
            error["code"] = v.into();
        }
        if let Some(v) = self.status {
            error["status"] = v.into();
        }
        if let Some(v) = self.retry_after {
            error["retryAfter"] = v.into();
        }
        if let Some(v) = self.session_retained {
            error["sessionRetained"] = v.into();
        }
        error
    }
}

impl From<Error> for NativeError {
    fn from(error: Error) -> Self {
        match error {
            Error::SessionExpired => Self {
                status: Some(401),
                ..Self::expired()
            },
            Error::CredentialStore(_) => Self::new("storage", "无法安全读写账号凭据"),
            Error::Protocol(_) => Self::protocol("服务响应不符合协议"),
            Error::Realtime(_) | Error::Transport(_) => Self::new("network", "网络请求未获确认"),
            Error::MissingScope(_) => {
                Self::new("api", "当前会话缺少所需权限").with_code("insufficient_scope")
            }
            Error::InvalidInput(_) => Self::invalid("请求参数或当前操作状态无效"),
            Error::ExportSink(_) => Self::new("storage", "无法写入本地数据"),
            Error::Api {
                status,
                code,
                message,
                retry_after,
            } => {
                const KNOWN: &[&str] = &[
                    "-1",
                    "400",
                    "401",
                    "403",
                    "404",
                    "409",
                    "410",
                    "413",
                    "415",
                    "422",
                    "429",
                    "500",
                    "503",
                    "mfa_required",
                    "invalid_mfa_code",
                    "invalid_credentials",
                    "invalid_request",
                    "invalid_grant",
                    "invalid_client",
                    "invalid_scope",
                    "insufficient_scope",
                    "access_denied",
                    "invalid_token",
                    "unauthorized",
                    "forbidden",
                    "rate_limited",
                    "temporarily_unavailable",
                    "server_error",
                    "appearance_included_in_vip",
                    "duration_unavailable",
                    "insufficient_points",
                    "idempotency_conflict",
                    "confirmation_required",
                ];
                let fallback = match status {
                    401 => "身份验证未通过",
                    403 => "服务拒绝了此操作",
                    409 => "操作与当前状态冲突",
                    429 => "请求过于频繁，请稍后再试",
                    503 => "服务暂时不可用",
                    _ => "服务未接受此请求",
                };
                let message = match message.trim() {
                    "" | "request rejected" => Cow::Borrowed(fallback),
                    text => Cow::Owned(text.to_owned()),
                };
                Self {
                    code: KNOWN
                        .iter()
                        .copied()
                        .find(|&key| Some(key) == code.as_deref()),
                    status: Some(status),
                    retry_after: retry_after.map(|v| v.as_secs().min(i64::MAX as u64)),
                    ..Self::new("api", message)
                }
            }
        }
    }
}
