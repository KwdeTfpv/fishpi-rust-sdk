package dev.fishpi.mobile.domain.article

import androidx.compose.runtime.*
import dev.fishpi.mobile.data.ArticlePages
import kotlinx.coroutines.*

internal data class ParagraphOption(val id:String,val text:String,val index:Long,val count:Long)
internal data class ReactionOption(val value:String,val label:String,val count:Long)
internal data class ReactionMenu(val id:String,val comment:Boolean,val current:String="",val options:List<ReactionOption> = emptyList(),val loading:Boolean=true,val error:String?=null)
internal class Discussion(private val owner:Long,private val article:String,private val scope:CoroutineScope) {
    var anchor by mutableStateOf("");private set
    var name by mutableStateOf("");private set
    var paragraphs by mutableStateOf<List<ParagraphOption>>(emptyList());private set
    var more by mutableStateOf(false);private set
    var loading by mutableStateOf(false);private set
    var error by mutableStateOf<String?>(null);private set
    var reaction by mutableStateOf<ReactionMenu?>(null);private set
    private var page=0;private var paraJob:Job?=null;private var reactionJob:Job?=null
    fun select(id:String,label:String){anchor=id;name=label}
    fun stop(){paraJob?.cancel();loading=false;closeReaction();paragraphs=emptyList();page=0;more=false;error=null}
    fun load(append:Boolean){if(append && (loading || !more))return;val n=if(append)page+1 else 1;paraJob?.cancel();loading=true;error=null;paraJob=scope.launch{try{val r=articleRead{ArticlePages.paragraphs(owner,article,n)};val rows=r.rows().map{ParagraphOption(it.getString("id"),it.getString("text"),it.getLong("index"),it.getLong("count"))};paragraphs=((if(append)paragraphs else emptyList())+rows).distinctBy{it.id};page=n;more=r.getBoolean("more")}catch(e:CancellationException){throw e}catch(e:Exception){error=e.articleError();if(!append){paragraphs=emptyList();page=0;more=false}}finally{if(isActive)loading=false}}}
    fun closeReaction(){reactionJob?.cancel();reaction=null}
}
