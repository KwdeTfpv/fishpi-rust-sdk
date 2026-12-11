use reqwest::Url;
use std::ops::RangeInclusive;

pub(crate) fn has_control(value: &str) -> bool {
    value.chars().any(char::is_control)
}

pub(crate) fn has_control_or_whitespace(value: &str) -> bool {
    value.chars().any(|c| c.is_control() || c.is_whitespace())
}

pub(crate) fn is_ascii_digits(value: &str) -> bool {
    value.bytes().all(|b| b.is_ascii_digit())
}

pub(crate) fn is_http_url(value: &str) -> bool {
    Url::parse(value).is_ok_and(|url| matches!(url.scheme(), "http" | "https") && url.has_host())
}

pub(crate) fn chars_within(value: &str, length: RangeInclusive<usize>) -> bool {
    length.contains(&value.chars().count())
}

pub(crate) fn utf16_within(value: &str, length: RangeInclusive<usize>) -> bool {
    length.contains(&value.encode_utf16().count())
}
