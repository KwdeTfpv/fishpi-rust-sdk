use crate::accounts::{account_reply, api};
use fishpi_sdk::{CaptchaFuture, CaptchaHandler, CaptchaSolution, Error};
use jni::{
    JavaVM,
    objects::{GlobalRef, JObject, JString},
    sys::jstring,
};
use serde_json::json;
use std::sync::{Arc, Mutex, OnceLock};

static JVM: OnceLock<JavaVM> = OnceLock::new();
static HANDLER: Mutex<Option<GlobalRef>> = Mutex::new(None);

struct NativeCaptchaHandler;

impl CaptchaHandler for NativeCaptchaHandler {
    fn solve(&self) -> CaptchaFuture<'_> {
        Box::pin(async move {
            tokio::task::spawn_blocking(ask_kotlin)
                .await
                .ok()
                .flatten()
        })
    }
}

fn ask_kotlin() -> Option<CaptchaSolution> {
    let vm = JVM.get()?;
    let mut env = vm.attach_current_thread().ok()?;
    let handler = HANDLER.lock().ok()?.clone()?;
    let result = match env.call_method(handler.as_obj(), "solve", "()Ljava/lang/String;", &[]) {
        Ok(result) => result,
        Err(_) => {
            let _ = env.exception_clear();
            return None;
        }
    };
    let object = result.l().ok()?;
    if object.is_null() {
        return None;
    }
    let text: String = match env.get_string(&JString::from(object)) {
        Ok(value) => value.into(),
        Err(_) => {
            let _ = env.exception_clear();
            return None;
        }
    };
    CaptchaSolution::parse(&text).ok()
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_fishpi_mobile_data_account_CaptchaNative_install(
    mut env: jni::JNIEnv,
    _object: JObject,
    handler: JObject,
) -> jstring {
    account_reply(&mut env, |env| {
        let global = env
            .new_global_ref(handler)
            .map_err(|_| Error::Protocol("captcha callback unavailable"))?;
        let vm = env
            .get_java_vm()
            .map_err(|_| Error::Protocol("captcha callback unavailable"))?;
        let _ = JVM.set(vm);
        *HANDLER
            .lock()
            .map_err(|_| Error::Protocol("captcha callback unavailable"))? = Some(global);
        api()?.set_captcha_handler(Arc::new(NativeCaptchaHandler))?;
        Ok(json!({}))
    })
}
