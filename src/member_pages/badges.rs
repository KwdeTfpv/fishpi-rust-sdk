use super::MemberPages;
use crate::{
    Error,
    community::{Listing, PageRequest},
    medals::{self, Medal, MedalId, MedalImage, MedalSize},
};

impl MemberPages<'_> {
    pub async fn medals(&self, name: &str, page: PageRequest) -> Result<Listing<Medal>, Error> {
        self.0.get(&["users", name, "medals"], &page.query()).await
    }
    pub async fn medal_image(
        &self,
        name: &str,
        id: &MedalId,
        size: MedalSize,
    ) -> Result<MedalImage, Error> {
        if !(1..=64).contains(&name.len())
            || !name
                .bytes()
                .all(|c| c.is_ascii_alphanumeric() || matches!(c, b'_' | b'-'))
        {
            return Err(Error::InvalidInput(
                "expected a 1..=64 character medal user name using ASCII letters, digits, '_' or '-'",
            ));
        }
        medals::image(self.0, &["users", name, "medals", "image"], id, size).await
    }
}
