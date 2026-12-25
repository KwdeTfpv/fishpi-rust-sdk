use crate::accounts::{NativeError, NativeResult};
use fishpi_sdk::{IdempotencyKey, Pagination, Session, community::PageRequest};
use serde_json::{Value, json};

fn page(n: i32) -> NativeResult<PageRequest> {
    Ok(PageRequest::new(
        n.try_into().map_err(|_| NativeError::invalid("页码无效"))?,
        20,
    )?)
}
fn listing(n: i32, p: Pagination, rows: Vec<Value>) -> NativeResult<Value> {
    if p.p != n as u64 || p.size != 20 {
        return Err(NativeError::protocol("分页响应不匹配"));
    }
    Ok(json!({"rows":rows,"page":n,"more":p.p<p.page_count && n<42_949_672}))
}
fn key(s: &str) -> NativeResult<IdempotencyKey> {
    Ok(IdempotencyKey::new(s)?)
}
fn target(s: &str) -> NativeResult<()> {
    if s.is_empty() || s.len() > 32 || !s.bytes().all(|b| b.is_ascii_digit()) {
        Err(NativeError::invalid("资源编号无效"))
    } else {
        Ok(())
    }
}
fn same(expected: &str, actual: &str) -> NativeResult<()> {
    if expected == actual {
        Ok(())
    } else {
        Err(NativeError::protocol("服务返回的目标不符"))
    }
}

mod discussion;
mod feeds;
mod interactions;
mod reader;
mod writing;

call_session!(Java_dev_fishpi_mobile_data_ArticlePages_feed, e, owner, s, filter: str, tag: str, n: int => { feeds::articles(s, filter, tag, n).await });
call_session!(Java_dev_fishpi_mobile_data_ArticlePages_tags, _e, owner, s, n: int => { feeds::tags(s, n).await });
call_session!(Java_dev_fishpi_mobile_data_ArticlePages_voteTally, e, owner, s, id: str => { feeds::vote_tally(s, id).await });
call_session!(Java_dev_fishpi_mobile_data_ArticlePages_detail, e, owner, s, id: str => { reader::detail(s, id).await });
call_session!(Java_dev_fishpi_mobile_data_ArticlePages_comments, e, owner, s, id: str, n: int, oldest: bool => { reader::comments(s, id, n, oldest).await });
call_session!(Java_dev_fishpi_mobile_data_ArticlePages_locateComment, e, owner, s, id: str, comment: str => { reader::locate_comment(s, id, comment).await });
call_session!(Java_dev_fishpi_mobile_data_ArticlePages_heat, e, owner, s, id: str => { reader::heat(s, id).await });
call_session!(Java_dev_fishpi_mobile_data_ArticlePages_recordDisplayed, e, owner, s, id: str => { reader::record_displayed(s, id).await });
call_session!(Java_dev_fishpi_mobile_data_ArticlePages_vote, e, owner, s, id: str, comment: bool, direction: int, k: str => { interactions::vote(s, id, comment, direction, k).await });
call_session!(Java_dev_fishpi_mobile_data_ArticlePages_collection, e, owner, s, id: str, wanted: bool, k: str => { interactions::collection(s, id, wanted, k).await });
call_session!(Java_dev_fishpi_mobile_data_ArticlePages_subscription, e, owner, s, id: str, wanted: bool, k: str => { interactions::subscription(s, id, wanted, k).await });
call_session!(Java_dev_fishpi_mobile_data_ArticlePages_thanksQuote, e, owner, s, id: str, comment: bool => { interactions::thanks_quote(s, id, comment).await });
call_session!(Java_dev_fishpi_mobile_data_ArticlePages_confirmThanks, e, owner, s, id: str, comment: bool, k: str => { interactions::thanks(s, id, comment, k).await });
call_session!(Java_dev_fishpi_mobile_data_ArticlePages_confirmReward, e, owner, s, id: str, k: str => { interactions::reward(s, id, k).await });
call_session!(Java_dev_fishpi_mobile_data_ArticlePages_postComment, e, owner, s, id: str, parent: str, anchor: str, anonymous: bool, private: bool, body: str, k: str => { interactions::post_comment(s, id, parent, anchor, anonymous, private, body, k).await });
call_session!(Java_dev_fishpi_mobile_data_ArticlePages_drafts, _e, owner, s, n: int => { writing::drafts(s, n).await });
call_session!(Java_dev_fishpi_mobile_data_ArticlePages_openDraft, e, owner, s, id: str => { writing::open_draft(s, id).await });
call_session!(Java_dev_fishpi_mobile_data_ArticlePages_saveDraft, e, owner, s, id: str, form: str, k: str => { writing::save_draft(s, id, form, k).await });
call_session!(Java_dev_fishpi_mobile_data_ArticlePages_deleteDraft, e, owner, s, id: str, k: str => { writing::delete_draft(s, id, k).await });
call_session!(Java_dev_fishpi_mobile_data_ArticlePages_source, e, owner, s, id: str => { writing::source(s, id).await });
call_session!(Java_dev_fishpi_mobile_data_ArticlePages_publish, e, owner, s, draft: str, form: str, good: bool, k: str => { writing::publish(s, draft, form, good, k).await });
call_session!(Java_dev_fishpi_mobile_data_ArticlePages_edit, e, owner, s, id: str, changes: str, k: str => { writing::edit(s, id, changes, k).await });
call_session!(Java_dev_fishpi_mobile_data_ArticlePages_paragraphs, e, owner, s, id: str, n: int => { discussion::paragraphs(s, id, n).await });
call_session!(Java_dev_fishpi_mobile_data_ArticlePages_paragraphComments, e, owner, s, id: str, anchor: str, n: int, oldest: bool => { discussion::paragraph_comments(s, id, anchor, n, oldest).await });
call_session!(Java_dev_fishpi_mobile_data_ArticlePages_editComment, e, owner, s, id: str, body: str, k: str => { discussion::edit(s, id, body, k).await });
call_session!(Java_dev_fishpi_mobile_data_ArticlePages_deleteComment, e, owner, s, id: str, k: str => { discussion::delete(s, id, k).await });
call_session!(Java_dev_fishpi_mobile_data_ArticlePages_acceptanceQuote, e, owner, s, id: str => { discussion::acceptance(s, id).await });
call_session!(Java_dev_fishpi_mobile_data_ArticlePages_confirmAcceptance, e, owner, s, id: str, k: str => { discussion::accept(s, id, k).await });
call_session!(Java_dev_fishpi_mobile_data_ArticlePages_confirmStick, e, owner, s, id: str, k: str => { discussion::stick(s, id, k).await });
call_session!(Java_dev_fishpi_mobile_data_ArticlePages_reactionChoices, e, owner, s, id: str, comment: bool => { discussion::choices(s, id, comment).await });
call_session!(Java_dev_fishpi_mobile_data_ArticlePages_setReaction, e, owner, s, id: str, comment: bool, value: str, k: str => { discussion::reaction(s, id, comment, value, k).await });
