use crate::Error;
use serde::{Deserialize, Serialize};

#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Serialize, Deserialize)]
#[serde(try_from = "String")]
pub struct CalendarDate(String);
impl CalendarDate {
    pub fn parse(value: &str) -> Result<Self, Error> {
        Self::try_from(value.to_owned()).map_err(Error::InvalidInput)
    }
    pub fn as_str(&self) -> &str {
        &self.0
    }
}
impl TryFrom<String> for CalendarDate {
    type Error = &'static str;
    fn try_from(s: String) -> Result<Self, Self::Error> {
        const INVALID: &str = "expected a calendar date in YYYY-MM-DD format";
        let b = s.as_bytes();
        if b.len() != 10
            || b[4] != b'-'
            || b[7] != b'-'
            || !b
                .iter()
                .enumerate()
                .all(|(i, c)| matches!(i, 4 | 7) || c.is_ascii_digit())
        {
            return Err(INVALID);
        }
        let year: u32 = s[..4].parse().map_err(|_| INVALID)?;
        let month: u8 = s[5..7].parse().map_err(|_| INVALID)?;
        let day: u8 = s[8..].parse().map_err(|_| INVALID)?;
        let days = match month {
            1 | 3 | 5 | 7 | 8 | 10 | 12 => 31,
            4 | 6 | 9 | 11 => 30,
            2 if year % 4 == 0 && (year % 100 != 0 || year % 400 == 0) => 29,
            2 => 28,
            _ => 0,
        };
        if year == 0 || day == 0 || day > days {
            return Err(INVALID);
        }
        Ok(Self(s))
    }
}
pub(super) fn optional<'de, D: serde::Deserializer<'de>>(
    d: D,
) -> Result<Option<CalendarDate>, D::Error> {
    use serde::de::Error as _;
    Option::<String>::deserialize(d)?
        .filter(|v| !v.is_empty())
        .map(CalendarDate::try_from)
        .transpose()
        .map_err(D::Error::custom)
}
