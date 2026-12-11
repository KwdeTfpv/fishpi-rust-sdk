use super::MemberPages;
use crate::{
    Error,
    community::{Listing, PageRequest, PublicAuthor, Tag},
};

impl MemberPages<'_> {
    pub async fn followers(
        &self,
        name: &str,
        page: PageRequest,
    ) -> Result<Listing<PublicAuthor>, Error> {
        self.0
            .get(&["users", name, "followers"], &page.query())
            .await
    }
    pub async fn followed_users(
        &self,
        name: &str,
        page: PageRequest,
    ) -> Result<Listing<PublicAuthor>, Error> {
        self.0
            .get(&["users", name, "following", "users"], &page.query())
            .await
    }
    pub async fn followed_tags(
        &self,
        name: &str,
        page: PageRequest,
    ) -> Result<Listing<Tag>, Error> {
        self.0
            .get(&["users", name, "following", "tags"], &page.query())
            .await
    }
}
