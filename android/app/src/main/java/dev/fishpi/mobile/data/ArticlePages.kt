package dev.fishpi.mobile.data

internal object ArticlePages {
    init { System.loadLibrary("fishpi_sdk") }
    external fun feed(owner: Long, filter: String, tag: String, page: Int): String
    external fun tags(owner: Long, page: Int): String
    external fun voteTally(owner: Long, id: String): String
    external fun detail(owner: Long, id: String): String
    external fun comments(owner: Long, id: String, page: Int, oldest: Boolean): String
    external fun locateComment(owner: Long, id: String, comment: String): String
    external fun heat(owner: Long, id: String): String
    external fun recordDisplayed(owner: Long, id: String): String
    external fun vote(owner: Long, id: String, comment: Boolean, direction: Int, key: String): String
    external fun collection(owner: Long, id: String, wanted: Boolean, key: String): String
    external fun subscription(owner: Long, id: String, wanted: Boolean, key: String): String
    external fun thanksQuote(owner: Long, id: String, comment: Boolean): String
    external fun confirmThanks(owner: Long, id: String, comment: Boolean, key: String): String
    external fun confirmReward(owner: Long, id: String, key: String): String
    external fun postComment(owner: Long, id: String, parent: String, anchor:String, anonymous:Boolean, privateBody:Boolean, body: String, key: String): String
    external fun paragraphs(owner:Long,id:String,page:Int):String
    external fun paragraphComments(owner:Long,id:String,anchor:String,page:Int,oldest:Boolean):String
    external fun editComment(owner:Long,id:String,body:String,key:String):String
    external fun deleteComment(owner:Long,id:String,key:String):String
    external fun reactionChoices(owner:Long,id:String,comment:Boolean):String
    external fun setReaction(owner:Long,id:String,comment:Boolean,value:String,key:String):String
    external fun drafts(owner: Long, page: Int): String
    external fun openDraft(owner: Long, id: String): String
    external fun saveDraft(owner: Long, id: String, form: String, key: String): String
    external fun deleteDraft(owner: Long, id: String, key: String): String
    external fun source(owner: Long, id: String): String
    external fun publish(owner: Long, draft: String, form: String, good: Boolean, key: String): String
    external fun edit(owner: Long, id: String, changes: String, key: String): String
}
