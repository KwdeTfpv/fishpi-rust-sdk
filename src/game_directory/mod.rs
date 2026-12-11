mod catalog;
mod comments;
mod submission;
mod votes;

pub use crate::community::{Listing, PageRequest, PublicAuthor};
pub use catalog::{Game, GameOrder};
pub use comments::GameComment;
pub use submission::{GameProposal, ProposalReceipt, ReviewStatus};
pub use votes::{Ballot, ViewerVote, VoteReceipt};

use crate::{Error, FishPi, Session, resource::Reader};
use crate::validation::chars_within;

pub struct GameDirectory<'a>(Reader<'a>);
pub struct GameDirectoryActions<'a>(&'a Session);

scoped!(FishPi, GameDirectory, game_directory, guest);
scoped!(Session, GameDirectoryActions, game_directory_actions, self);
impl Session {
    pub fn game_directory(&self) -> GameDirectory<'_> {
        GameDirectory(Reader::Account(self))
    }
}

fn validate_text(value: &str, max: usize, error: &'static str) -> Result<(), Error> {
    let mut rest = value;
    let mut text = String::new();
    while let Some((before, after)) = rest.split_once('<') {
        text.push_str(before);
        if let Some(comment) = after.strip_prefix("!--") {
            rest = comment.split_once("-->").map_or("", |(_, tail)| tail);
            continue;
        }
        let name = after.strip_prefix('/').unwrap_or(after);
        if name.starts_with(|c: char| c.is_ascii_alphabetic()) {
            let mut quote = None;
            if let Some(end) = after.char_indices().find_map(|(i, c)| {
                match quote {
                    Some(q) if q == c => quote = None,
                    None if matches!(c, '\'' | '"') => quote = Some(c),
                    None if c == '>' => return Some(i + 1),
                    _ => (),
                }
                None
            }) {
                rest = &after[end..];
                continue;
            }
            text.push('<');
            text.push_str(after);
            rest = "";
            break;
        }
        text.push('<');
        rest = after;
    }
    text.push_str(rest);
    let text = text.trim();
    if text.is_empty() || !chars_within(text, 0..=max) {
        return Err(Error::InvalidInput(error));
    }
    Ok(())
}
