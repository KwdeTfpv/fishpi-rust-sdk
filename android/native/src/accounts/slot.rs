use super::{NativeError, NativeResult};
use fishpi_sdk::{DelegatedSessionStore, Error, WebsiteSessionStore};
use jni::{
    JNIEnv, JavaVM,
    errors::Result as JniResult,
    objects::{GlobalRef, JByteArray, JObject, JValue},
};
use std::sync::Arc;
use tokio::sync::watch;

pub(crate) struct NativeStore {
    vm: JavaVM,
    slot: GlobalRef,
    lifetime: watch::Sender<()>,
}

impl NativeStore {
    pub(crate) fn new(env: &mut JNIEnv, slot: &JObject) -> NativeResult<Arc<Self>> {
        if slot.is_null() {
            return Err(NativeError::invalid("缺少凭据存储槽"));
        }
        let vm = env.get_java_vm().map_err(|_| NativeError::internal())?;
        let slot = env.new_global_ref(slot).map_err(|_| Self::failure())?;
        if slot.as_obj().is_null() {
            return Err(Self::failure().into());
        }
        Ok(Arc::new(Self {
            vm,
            slot,
            lifetime: watch::channel(()).0,
        }))
    }

    fn failure() -> Error {
        Error::CredentialStore("credential slot unavailable")
    }

    pub(super) fn lifetime(&self) -> watch::Receiver<()> {
        self.lifetime.subscribe()
    }

    fn call<T>(&self, f: impl FnOnce(&mut JNIEnv) -> JniResult<T>) -> Result<T, Error> {
        let mut env = self
            .vm
            .attach_current_thread()
            .map_err(|_| Self::failure())?;
        let result = env.with_local_frame(16, f);
        if env.exception_check().unwrap_or(true) {
            let _ = env.exception_clear();
            return Err(Self::failure());
        }
        result.map_err(|_| Self::failure())
    }

    fn read_record(&self) -> Result<Option<Vec<u8>>, Error> {
        self.call(|env| {
            let obj = env
                .call_method(self.slot.as_obj(), "load", "()[B", &[])?
                .l()?;
            if obj.is_null() {
                return Ok(None);
            }
            env.convert_byte_array(JByteArray::from(obj)).map(Some)
        })
    }

    fn bytes<'a>(env: &JNIEnv<'a>, value: Option<&[u8]>) -> JniResult<JObject<'a>> {
        match value {
            None => Ok(JObject::null()),
            Some(bytes) => env.byte_array_from_slice(bytes).map(JObject::from),
        }
    }

    fn exchange_record(
        &self,
        expected: Option<&[u8]>,
        replacement: Option<&[u8]>,
    ) -> Result<bool, Error> {
        self.call(|env| {
            let before = Self::bytes(env, expected)?;
            let after = Self::bytes(env, replacement)?;
            env.call_method(
                self.slot.as_obj(),
                "compareExchange",
                "([B[B)Z",
                &[JValue::Object(&before), JValue::Object(&after)],
            )?
            .z()
        })
    }
}

impl WebsiteSessionStore for NativeStore {
    fn load(&self) -> Result<Option<Vec<u8>>, Error> {
        self.read_record()
    }
    fn compare_exchange(
        &self,
        expected: Option<&[u8]>,
        replacement: Option<&[u8]>,
    ) -> Result<bool, Error> {
        self.exchange_record(expected, replacement)
    }
}

impl DelegatedSessionStore for NativeStore {
    fn load(&self) -> Result<Option<Vec<u8>>, Error> {
        self.read_record()
    }
    fn compare_exchange(
        &self,
        expected: Option<&[u8]>,
        replacement: Option<&[u8]>,
    ) -> Result<bool, Error> {
        self.exchange_record(expected, replacement)
    }
}
