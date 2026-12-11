mod feed;
mod publish;

pub use crate::community::PageRequest;
use crate::{FishPi, Session, resource::Reader};
pub use feed::{Breezemoon, BreezemoonPage};
pub use publish::PreparedBreezemoon;

pub struct Breezemoons<'a>(Reader<'a>);
pub struct MyBreezemoons<'a>(&'a Session);

scoped!(FishPi, Breezemoons, breezemoons, guest);

scoped!(Session, MyBreezemoons, my_breezemoons, self);
impl Session {
    pub fn breezemoons(&self) -> Breezemoons<'_> {
        Breezemoons(Reader::Account(self))
    }

}
