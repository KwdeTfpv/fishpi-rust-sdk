use serde_json::json;

call_session!(
    Java_dev_fishpi_mobile_data_ExtensionStoreNative_accessToken,
    _e,
    owner,
    session => {
        Ok(json!({ "accessToken": session.access_token().await? }))
    }
);
