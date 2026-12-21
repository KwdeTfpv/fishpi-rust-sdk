'use strict';
var __handlers = Object.create(null), __requests = [], __pending = new Map(), __sequence = 0;
function on(event, fn) {
    if (!['message','toolbarAction','menuAction','uiAction','httpStream'].includes(event)) throw Error('不支持此插件事件：' + event);
    if (typeof fn !== 'function') throw Error('事件处理器必须是函数');
    (__handlers[event] || (__handlers[event] = [])).push(fn);
}
function off(event, fn) { if (__handlers[event]) __handlers[event] = __handlers[event].filter(f => f !== fn); }
function __emit(event, payload) { (__handlers[event] || []).forEach(fn => fn(payload)); }
function __drain() { return JSON.stringify(__requests.splice(0)); }
function __reply(id, value) { const fn = __pending.get(id); __pending.delete(id); if (fn) fn(value); }
var fishpi = {call(method, args) {
    if (__pending.size >= 16) return Promise.resolve({ok:false,code:'busy',error:'插件请求过多'});
    const id = ++__sequence;
    __requests.push({id, method, args: args || {}});
    return new Promise(resolve => __pending.set(id, resolve));
}, hook() { throw Error('不允许修改待发送消息'); }};
for (const group of ['toolbar', 'menu']) fishpi[group] = {
    register: entry => fishpi.call(group + '.register', entry),
    unregister: id => fishpi.call(group + '.unregister', {id}),
    clear: () => fishpi.call(group + '.clear')
};
var ui = {
    toast: text => fishpi.call('systemMessage', {text}),
    notify: value => fishpi.call('app.notify', typeof value === 'object' ? value : {text:String(value)}),
    copy: text => fishpi.call('ui.copy', {text:String(text || '')}),
    exportCard: opts => fishpi.call('ui.exportCard', opts || {})
};
var storage = {
    get: (key, fallback) => fishpi.call('storage.get', {key}).then(r => {
        if (!r.ok) throw Error(r.error); return r.value == null ? fallback : JSON.parse(r.value);
    }),
    set: (key, value) => fishpi.call('storage.set', {key, value:JSON.stringify(value)})
};
fishpi.ui=(function(){
    var callbacks={};
    function call(action,args){return fishpi.call(action,args||{});}
    function bindAction(action){
        action=action||{};
        if(typeof action.onClick==='function'){
            var id=action.actionId||action.id||('action-'+Math.random().toString(36).slice(2));
            callbacks[id]=action.onClick;
            action.actionId=id;
            delete action.onClick;
        }
        return action;
    }
    function bindNode(node){
        if(!node||typeof node!=='object')return node;
        if(Array.isArray(node)){node.forEach(bindNode);return node;}
        bindAction(node);
        if(node.children)bindNode(node.children);
        if(node.tabs)node.tabs.forEach(function(tab){if(tab)bindNode(tab.children);});
        if(node.actions)node.actions.forEach(bindAction);
        if(node.items)node.items.forEach(bindAction);
        if(node.stats)bindNode(node.stats);
        return node;
    }
    function bindNodes(nodes){if(nodes)bindNode(nodes);}
    function page(container,title){
        var nodes=[],headerActions=[];
        var api={
            id:'ui-'+Math.random().toString(36).slice(2),
            container:container,
            title:title||'插件',
            nodes:nodes,
            open:function(){bindNodes(this.nodes);bindNodes(headerActions);return call('ui.open',{id:this.id,container:this.container,title:this.title,nodes:this.nodes,actions:headerActions});},
            close:function(){return call('ui.close',{});},
            clear:function(){nodes.length=0;return call('ui.clear',{});},
            update:function(){bindNodes(this.nodes);bindNodes(headerActions);return call('ui.update',{id:this.id,container:this.container,title:this.title,nodes:this.nodes,actions:headerActions});},
            push:function(n){nodes.push(n);return this;},
            headerAction:function(label,fn,opts){opts=opts||{};headerActions.push(bindAction({id:opts.id,label:label||'',icon:opts.icon||'',onClick:fn}));return this;},
            text:function(text,opts){opts=opts||{};return this.push(Object.assign({type:'text',text:String(text||'')},opts));},
            markdown:function(text,opts){return this.push(Object.assign({type:'markdown',text:String(text||'')},opts||{}));},
            image:function(url,opts){return this.push(Object.assign({type:'image',url:String(url||'')},opts||{}));},
            divider:function(){return this.push({type:'divider'});},
            space:function(height){return this.push({type:'space',height:height||12});},
            json:function(data){return this.push({type:'json',data:data});},
            card:function(opts){return this.push(Object.assign({type:'card'},opts||{}));},
            section:function(title,children,opts){return this.push(Object.assign({type:'section',title:title||'',children:children||[]},opts||{}));},
            row:function(children,opts){return this.push(Object.assign({type:'row',children:children||[]},opts||{}));},
            columns:function(children,opts){return this.push(Object.assign({type:'columns',children:children||[]},opts||{}));},
            tabs:function(tabs,opts){return this.push(Object.assign({type:'tabs',tabs:tabs||[]},opts||{}));},
            input:function(name,label,opts){return this.push(Object.assign({type:'input',name:name,label:label},opts||{}));},
            textarea:function(name,label,opts){return this.push(Object.assign({type:'textarea',name:name,label:label},opts||{}));},
            number:function(name,label,opts){return this.push(Object.assign({type:'number',name:name,label:label},opts||{}));},
            switch:function(name,label,opts){return this.push(Object.assign({type:'switch',name:name,label:label},opts||{}));},
            select:function(name,label,options,opts){return this.push(Object.assign({type:'select',name:name,label:label,options:options||[]},opts||{}));},
            chips:function(name,options,opts){return this.push(Object.assign({type:'chips',name:name,options:options||[]},opts||{}));},
            slider:function(name,label,opts){return this.push(Object.assign({type:'slider',name:name,label:label},opts||{}));},
            loading:function(text){return this.push({type:'loading',text:text||'加载中...'});},
            error:function(text){return this.push({type:'error',text:text||'加载失败'});},
            empty:function(text){return this.push({type:'empty',text:text||'暂无内容'});},
            list:function(items){return this.push({type:'list',items:items||[]});},
            table:function(headers,rows){return this.push({type:'table',headers:headers||[],rows:rows||[]});},
            stat:function(label,value,detail,icon){return this.push({type:'stat',label:label,value:String(value||''),detail:detail||'',icon:icon||''});},
            statGroup:function(stats,opts){return this.push(Object.assign({type:'statGroup',stats:stats||[]},opts||{}));},
            userCard:function(opts){return this.push(Object.assign({type:'userCard'},opts||{}));},
            articleCard:function(opts){return this.push(Object.assign({type:'articleCard'},opts||{}));},
            actionBar:function(actions){return this.push({type:'actionBar',actions:(actions||[]).map(bindAction)});},
            button:function(label,fn,opts){opts=opts||{};var id=opts.id||('action-'+Math.random().toString(36).slice(2));if(fn)callbacks[id]=fn;return this.push(Object.assign({type:'button',label:label,actionId:id},opts));},
            stream:function(opts){
                opts=opts||{};
                var sid=opts.streamId||('stream-'+Math.random().toString(36).slice(2));
                this.push({type:'stream',id:sid,streamId:sid,markdown:opts.markdown!==false,style:opts.style||'body'});
                return {
                    streamId:sid,
                    push:function(delta){return fishpi.call('ui.streamPush',{streamId:sid,delta:String(delta||'')});},
                    set:function(text){return fishpi.call('ui.streamPush',{streamId:sid,delta:String(text||''),replace:true});},
                    done:function(finalText){var p={streamId:sid};if(finalText!==undefined&&finalText!==null)p.finalText=String(finalText);return fishpi.call('ui.streamEnd',p);}
                };
            }
        };
        return api;
    }
    on('uiAction',function(e){var fn=callbacks[e&&e.actionId];if(fn)try{fn(e.values||{},e);}catch(err){throw err;}});
    return {dialog:function(title){return page('dialog',title);},page:function(title){return page('page',title);},_callbacks:callbacks};
})();
ui.dialog=fishpi.ui.dialog;
ui.page=fishpi.ui.page;
