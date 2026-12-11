use super::{Community, PublicAuthor, RankedPet};
use crate::Error;
use serde::Deserialize;

#[derive(Clone, Debug, Deserialize)]
pub struct Proficiency {
    pub id: String,
    pub name: String,
    pub level: u64,
}
#[derive(Clone, Debug, Deserialize)]
pub struct PetProfile {
    #[serde(flatten)]
    pub pet: RankedPet,
    pub user: PublicAuthor,
    pub learning: Vec<Proficiency>,
    pub career: Vec<Proficiency>,
    #[serde(default)]
    pub archived: bool,
}
impl Community<'_> {
    pub async fn pet(&self, id: &str) -> Result<PetProfile, Error> {
        let data: PetProfile = self.0.get(&["pets", id, "profile"], &[]).await?;
        if data.pet.id != id {
            return Err(Error::Protocol("unexpected pet profile ID"));
        }
        Ok(data)
    }
}
