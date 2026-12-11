#[macro_export]
macro_rules! param_type {
    (str) => {
        ::jni::objects::JString
    };
    (jstr) => {
        ::jni::objects::JString
    };
    (obj) => {
        ::jni::objects::JObject
    };
    (int) => {
        ::jni::sys::jint
    };
    (long) => {
        ::jni::sys::jlong
    };
    (flag) => {
        ::jni::sys::jboolean
    };
    (bool) => {
        ::jni::sys::jboolean
    };
}

#[macro_export]
macro_rules! param_value {
    ($env:ident, $value:ident, str) => {
        $crate::accounts::text($env, &$value)?
    };
    ($env:ident, $value:ident, jstr) => {
        $value
    };
    ($env:ident, $value:ident, obj) => {
        $value
    };
    ($env:ident, $value:ident, int) => {
        $value
    };
    ($env:ident, $value:ident, long) => {
        $value
    };
    ($env:ident, $value:ident, flag) => {
        $value
    };
    ($env:ident, $value:ident, bool) => {
        $value != 0
    };
}

macro_rules! call_args {
    ($name:ident, $env:ident $(, $arg:ident : $tag:ident)* => $body:block) => {
        #[unsafe(no_mangle)]
        pub extern "system" fn $name(
            mut env: ::jni::JNIEnv,
            _: ::jni::objects::JObject
            $(, $arg: param_type!($tag))*
        ) -> ::jni::sys::jstring {
            $crate::accounts::reply(&mut env, |$env| {
                $(let $arg = param_value!($env, $arg, $tag);)*
                $body
            })
        }
    };
}

macro_rules! call_session {
    ($name:ident, $env:ident, $owner:ident, $session:ident $(, $arg:ident : $tag:ident)* => $body:block) => {
        #[unsafe(no_mangle)]
        pub extern "system" fn $name(
            mut env: ::jni::JNIEnv,
            _: ::jni::objects::JObject,
            $owner: ::jni::sys::jlong,
            $($arg: param_type!($tag)),*
        ) -> ::jni::sys::jstring {
            $crate::accounts::reply(&mut env, |$env| {
                $(let $arg = param_value!($env, $arg, $tag);)*
                $crate::accounts::run($crate::accounts::with_session($owner, |$session| async move $body))
            })
        }
    };
}

macro_rules! call_raw {
    ($name:ident, $env:ident, $owner:ident $(, $arg:ident : $ty:ty)* => $body:block) => {
        #[unsafe(no_mangle)]
        pub extern "system" fn $name(
            mut env: ::jni::JNIEnv,
            _: ::jni::objects::JObject,
            $owner: ::jni::sys::jlong
            $(, $arg: $ty)*
        ) -> ::jni::sys::jstring {
            $crate::accounts::reply(&mut env, |$env| $body)
        }
    };
}

macro_rules! call {
    ($name:ident, $env:ident, $owner:ident $(, $arg:ident : $tag:ident)* => $body:block) => {
        #[unsafe(no_mangle)]
        pub extern "system" fn $name(
            mut env: ::jni::JNIEnv,
            _: ::jni::objects::JObject,
            $owner: ::jni::sys::jlong,
            $($arg: param_type!($tag)),*
        ) -> ::jni::sys::jstring {
            $crate::accounts::reply(&mut env, |$env| {
                $(let $arg = param_value!($env, $arg, $tag);)*
                $body
            })
        }
    };
}


