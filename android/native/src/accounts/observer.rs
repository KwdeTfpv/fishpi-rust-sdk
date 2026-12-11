use super::registry;
use jni::{
    JNIEnv, JavaVM,
    objects::{GlobalRef, JObject, JValue},
    sys::{jboolean, jlong},
};

pub(super) struct Observer {
    vm: JavaVM,
    callback: GlobalRef,
}

impl Observer {
    fn new(env: &mut JNIEnv, callback: &JObject) -> Result<Self, ()> {
        let vm = env.get_java_vm().map_err(|_| ())?;
        let callback = env.new_global_ref(callback).map_err(|_| ())?;
        if callback.as_obj().is_null() {
            return Err(());
        }
        Ok(Self { vm, callback })
    }

    pub(super) fn notify(&self, handle: i64) {
        let Ok(mut env) = self.vm.attach_current_thread() else {
            return;
        };
        let _ = env.with_local_frame(8, |env| {
            env.call_method(
                self.callback.as_obj(),
                "onEnded",
                "(J)V",
                &[JValue::Long(handle)],
            )?
            .v()
        });
        if env.exception_check().unwrap_or(true) {
            let _ = env.exception_clear();
        }
    }
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_fishpi_mobile_data_account_AccountNative_watchEnd(
    mut env: JNIEnv,
    _object: JObject,
    handle: jlong,
    callback: JObject,
) -> jboolean {
    if callback.is_null() {
        registry::unwatch(handle);
        return true.into();
    }
    let registration = (|| {
        let runtime = crate::runtime::shared_runtime().map_err(|_| ())?;
        let observer = Observer::new(&mut env, &callback)?;
        Ok::<_, ()>(registry::watch(handle, observer, runtime))
    })();
    match registration {
        Ok(registered) => registered.into(),
        Err(_) => {
            if env.exception_check().unwrap_or(true) {
                let _ = env.exception_clear();
            }
            let _ = env.throw_new("java/lang/IllegalStateException", "无法订阅账号状态");
            false.into()
        }
    }
}
