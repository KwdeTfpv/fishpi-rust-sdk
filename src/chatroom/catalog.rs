use super::{BubbleStyle, Chatroom};
use crate::Error;
use serde::Deserialize;
use crate::validation::is_ascii_digits;

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ChatBubble {
    pub id: String,
    pub name: String,
    pub access: String,
    pub style: BubbleStyle,
    pub bubble_revision: i64,
}

macro_rules! choices {
    ($name:ident { $($variant:ident),+ }) => {
        #[derive(Clone, Copy, Debug, Deserialize, PartialEq, Eq)]
        #[serde(rename_all = "lowercase")]
        pub enum $name { $($variant),+ }
    };
}
choices!(GameDisplay {
    Pet,
    Cultivation,
    Parking,
    Partner
});
choices!(PetSpecies {
    Momota,
    Hexiaotun,
    Yubingmiao,
    Paixiaoyu
});
choices!(CurrentPetState {
    Idle,
    Rest,
    Outing,
    Course,
    Work,
    Claimable
});
choices!(CultivationActivity {
    Idle,
    Meditate,
    Hunt,
    Boss
});
choices!(PortraitVariant { Male, Female });
choices!(FaceShape {
    Oval,
    Square,
    Round,
    Heart
});
choices!(SkinTone {
    Wheat,
    Fair,
    Umber,
    Honey,
    Rose
});
choices!(HairStyle {
    Knot,
    Short,
    Silver,
    Twin,
    Braid,
    Pony,
    Wave
});
choices!(EyeStyle {
    Calm,
    Keen,
    Apricot,
    Smile,
    Peach
});

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CurrentPetStatus {
    pub name: String,
    pub state: CurrentPetState,
    pub pet_id: String,
    pub level: u64,
    pub species_id: PetSpecies,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PartnerStatus {
    pub display_value: String,
    pub full: bool,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CultivationFace {
    pub shape: FaceShape,
    pub skin: SkinTone,
    pub hair: HairStyle,
    pub eyes: EyeStyle,
    pub hair_color: Option<String>,
    pub iris_color: Option<String>,
}

#[derive(Clone, Debug, Deserialize)]
pub struct CultivationLook {
    pub robe: bool,
    pub hat: bool,
    pub basket: bool,
    pub sword: bool,
    pub outfit: Option<String>,
    pub face: Option<CultivationFace>,
}

#[derive(Clone, Debug, Deserialize)]
pub struct CultivationCompanion {
    pub species: PetSpecies,
    pub name: String,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CultivationStatus {
    pub realm: u8,
    pub ascended: bool,
    pub realm_name: String,
    pub stage_name: String,
    pub activity: CultivationActivity,
    pub region: Option<u8>,
    pub map_name: Option<String>,
    pub portrait_variant: Option<PortraitVariant>,
    pub look: CultivationLook,
    pub relic: Option<String>,
    pub dye_color: Option<String>,
    pub companion: Option<CultivationCompanion>,
}

#[derive(Clone, Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct AuthorGameStatus {
    pub user_id: String,
    pub game_display: Option<GameDisplay>,
    pub pet_status: Option<CurrentPetStatus>,
    pub parking_free: Option<bool>,
    pub partner: Option<PartnerStatus>,
    pub cultivation: Option<CultivationStatus>,
}

#[derive(Deserialize)]
struct Listing<T> {
    list: Vec<T>,
}

impl Chatroom<'_> {
    pub async fn bubbles(&self) -> Result<Vec<ChatBubble>, Error> {
        let data: Listing<ChatBubble> = self.session.api_get(&["chat", "bubbles"], &[]).await?;
        Ok(data.list)
    }

    pub async fn game_status(&self, user_ids: &[&str]) -> Result<Vec<AuthorGameStatus>, Error> {
        if !(1..=50).contains(&user_ids.len())
            || user_ids
                .iter()
                .any(|id| id.is_empty() || !is_ascii_digits(id))
        {
            return Err(Error::InvalidInput(
                "game status requires 1 to 50 decimal user IDs",
            ));
        }
        let data: Listing<AuthorGameStatus> = self
            .session
            .api_get(&["chat", "game-status"], &[("userIds", user_ids.join(","))])
            .await?;
        Ok(data.list)
    }
}
