use crate::accounts::{NativeError, NativeResult, api, run};
use fishpi_sdk::enrollment::{
    AppRole, CaptchaProof, RegistrationForm, RegistrationMode, RegistrationRequest,
};
use serde_json::{Value, json};

fn optional(value: &str) -> Option<&str> {
    (!value.is_empty()).then_some(value)
}

fn proof_field<'a>(value: &'a Value, field: &str) -> NativeResult<&'a str> {
    value
        .get(field)
        .and_then(Value::as_str)
        .filter(|s| !s.is_empty())
        .ok_or_else(|| NativeError::invalid("人机验证结果不完整"))
}

call_args!(Java_dev_fishpi_mobile_data_account_EnrollmentNative_captchaOptions, _e => {
    run(async {
        let options = api()?.enrollment().captcha_options().await?;
        Ok(json!({"provider": options.provider, "captchaId": options.captcha_id}))
    })
});

call_args!(Java_dev_fishpi_mobile_data_account_EnrollmentNative_options, _e, referral: str => {
    run(async {
        let options = api()?
            .enrollment()
            .registration_options(optional(&referral))
            .await?;
        let mode = match options.mode {
            RegistrationMode::Open => "open",
            RegistrationMode::Invitation => "invitation",
            RegistrationMode::Closed => "closed",
        };
        let roles: Vec<_> = options
            .app_roles
            .iter()
            .map(|r| json!({"value": r.value, "label": r.label}))
            .collect();
        Ok(json!({"mode": mode, "enabled": options.enabled,
            "inviteCodeRequired": options.invite_code_required, "referralAccepted": options.referral_accepted,
            "username": {"minLength": options.username.min_length, "maxLength": options.username.max_length},
            "appRoles": roles}))
    })
});

call_args!(Java_dev_fishpi_mobile_data_account_EnrollmentNative_requestSms, _e, name: str, phone: str, invite: str, referral: str, proof: str => {
    let proof: Value =
        serde_json::from_str(&proof).map_err(|_| NativeError::invalid("人机验证结果无效"))?;
    run(async {
        let accepted = api()?
            .enrollment()
            .request_registration_sms(RegistrationRequest {
                username: &name,
                phone: &phone,
                invite_code: optional(&invite),
                referral: optional(&referral),
                captcha: CaptchaProof {
                    lot_number: proof_field(&proof, "lot_number")?,
                    captcha_output: proof_field(&proof, "captcha_output")?,
                    pass_token: proof_field(&proof, "pass_token")?,
                    gen_time: proof_field(&proof, "gen_time")?,
                },
            })
            .await?;
        Ok(json!({"accepted": accepted.accepted}))
    })
});

call_args!(Java_dev_fishpi_mobile_data_account_EnrollmentNative_complete, _e, phone: str, code: str, password: str, role: int, mbti: str, referral: str => {
    let role = match role {
        -1 => None,
        0 => Some(AppRole::Programmer),
        1 => Some(AppRole::Designer),
        _ => return Err(NativeError::invalid("不支持的注册角色")),
    };
    run(async {
        let receipt = api()?
            .enrollment()
            .complete_registration(RegistrationForm {
                phone: &phone,
                sms_code: &code,
                password: &password,
                role,
                mbti: optional(&mbti),
                referral: optional(&referral),
            })
            .await?;
        Ok(json!({"registered": receipt.registered, "userId": receipt.user_id}))
    })
});
