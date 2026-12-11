use std::sync::OnceLock;

pub(crate) static SHARED_RUNTIME: OnceLock<tokio::runtime::Runtime> = OnceLock::new();

pub(crate) fn shared_runtime() -> Result<&'static tokio::runtime::Runtime, String> {
    if let Some(rt) = SHARED_RUNTIME.get() {
        return Ok(rt);
    }
    let runtime = tokio::runtime::Builder::new_multi_thread()
        .enable_all()
        .thread_name("fishpi-native-rt")
        .build()
        .map_err(|err| format!("Rust runtime init failed: {err}"))?;
    match SHARED_RUNTIME.set(runtime) {
        Ok(()) | Err(_) => SHARED_RUNTIME
            .get()
            .ok_or_else(|| "shared runtime missing after initialization".to_string()),
    }
}
