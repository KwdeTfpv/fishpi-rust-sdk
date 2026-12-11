use crate::accounts::{NativeError, NativeResult, text};
use fishpi_sdk::{enrollment::CaptchaProof, security::CurrentProof};
use jni::{
    JNIEnv,
    objects::JString,
};
use serde_json::{Value, json};

fn optional_totp(env: &mut JNIEnv, value: &JString) -> NativeResult<Option<String>> {
    let totp = text(env, value)?;
    if totp.is_empty() {
        return Ok(None);
    }
    if totp.len() != 6 || !totp.bytes().all(|b| b.is_ascii_digit()) {
        return Err(NativeError::invalid("动态验证码必须是 6 位数字"));
    }
    Ok(Some(totp))
}

fn parsed_captcha(value: &str) -> NativeResult<Value> {
    serde_json::from_str(value)
        .map_err(|_| NativeError::invalid("人机验证结果无法识别，请重新验证"))
}

fn captcha_field<'a>(value: &'a Value, name: &str) -> NativeResult<&'a str> {
    value
        .get(name)
        .and_then(Value::as_str)
        .filter(|item| !item.is_empty())
        .ok_or_else(|| NativeError::invalid("人机验证结果不完整，请重新验证"))
}

call_session!(Java_dev_fishpi_mobile_data_AccountSettingsNative_requestEmailVerification, env, owner, session, email: str, password: str, totp: jstr, captcha: jstr => {
    let totp = optional_totp(env, &totp)?;
    let captcha = text(env, &captcha)?;
    let proof = CurrentProof::new(&password, totp.as_deref())?;
    let value = parsed_captcha(&captcha)?;
    let captcha = CaptchaProof {
        lot_number: captcha_field(&value, "lot_number")?,
        captcha_output: captcha_field(&value, "captcha_output")?,
        pass_token: captcha_field(&value, "pass_token")?,
        gen_time: captcha_field(&value, "gen_time")?,
    };
    let change = session.account_settings().change_email(&email)?;
    let target = change.target().to_owned();
    let window = change.send_verification(&proof, &captcha).await?;
    Ok(json!({"target": target, "expiresIn": window.estimated_time_remaining().as_secs()}))
});

call_session!(Java_dev_fishpi_mobile_data_AccountSettingsNative_confirmEmail, env, owner, session, email: str, password: str, totp: jstr, code: jstr => {
    let totp = optional_totp(env, &totp)?;
    let code = text(env, &code)?;
    let proof = CurrentProof::new(&password, totp.as_deref())?;
    let change = session.account_settings().change_email(&email)?;
    let target = change.target().to_owned();
    let _reauthenticated = change.confirm(&proof, &code).await?;
    Ok(json!({"changed": true, "target": target}))
});

call_session!(Java_dev_fishpi_mobile_data_AccountSettingsNative_changePassword, env, owner, session, password: str, totp: jstr, new_password: jstr => {
    let totp = optional_totp(env, &totp)?;
    let new_password = text(env, &new_password)?;
    let proof = CurrentProof::new(&password, totp.as_deref())?;
    let _reauthenticated = session
        .account_settings()
        .change_password(&proof, &new_password)
        .await?;
    Ok(json!({"changed": true}))
});
