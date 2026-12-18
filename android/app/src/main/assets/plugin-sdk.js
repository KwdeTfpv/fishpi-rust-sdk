'use strict';
var FishPi = (function () {
    function FishPiError(message, code, status, retryAfter, method) {
        this.name = 'FishPiError';
        this.message = message || '插件调用失败';
        this.code = code || 'plugin_error';
        this.status = status === undefined ? null : status;
        this.retryAfter = retryAfter === undefined ? null : retryAfter;
        this.method = method || '';
    }
    FishPiError.prototype = Object.create(Error.prototype);
    FishPiError.prototype.constructor = FishPiError;

    function raw(method, args) { return fishpi.call(method, args || {}); }
    function failure(method, response) {
        return new FishPiError(
            response && (response.error || response.message) || '插件调用失败',
            response && response.code,
            response && response.status,
            response && response.retryAfter,
            method
        );
    }
    function unwrap(method, response) {
        if (!response || response.ok !== true) throw failure(method, response);
        if (response.data !== undefined) return response.data;
        if (response.value !== undefined) return response.value;
        return null;
    }
    function call(method, args) { return raw(method, args).then(function (response) { return unwrap(method, response); }); }
    function pick(source, keys) {
        var out = {};
        if (!source) return out;
        keys.forEach(function (key) { if (source[key] !== undefined) out[key] = source[key]; });
        return out;
    }
    function id(value) { return String(value); }
    function nameArg(name) { return name === undefined || name === null || name === '' ? {} : { username: String(name) }; }
    function userRef(value) {
        var text = String(value);
        return /^[0-9]{1,19}$/.test(text) ? { userId: text } : { username: text };
    }
    function vote(type) {
        if (type === true || type === undefined || type === null || type === 'up' || type === 'like') return { type: 'up' };
        if (type === false || type === 'down' || type === 'dislike') return { type: 'down' };
        if (type === 'clear' || type === 'none' || type === 'cancel') return { type: 'clear' };
        return { type: String(type) };
    }
    function subscribe(event, handler) {
        if (typeof handler !== 'function') throw new FishPiError('事件处理器必须是函数', 'invalid_argument');
        on(event, handler);
        var active = true;
        return function () { if (!active) return; active = false; off(event, handler); };
    }

    var account = {
        me: function () { return call('getUser', {}); },
        get: function (username) { return call('getUser', nameArg(username)); },
        profile: function (username) { return call('getUserProfile', nameArg(username)); },
        articles: function (username, page) { return call('getUserArticles', { username: String(username), page: page || 1 }); },
        breezemoons: function (username, page) { return call('getUserBreezemoons', { username: String(username), page: page || 1 }); },
        medals: function (username, page) { return call('getUserMedals', { username: String(username), page: page || 1 }); },
        points: function (username) { return call('getUserPoints', { username: String(username) }); },
        activity: function (username) { return call('getUserActivity', nameArg(username)); },
        dailyState: function (username) { return call('getUserDailyState', nameArg(username)); },
        profession: function (username) { return call('getUserProfession', { username: String(username) }); },
        membership: function () { return call('getMembership', {}); },
        searchAt: function (keyword) { return call('searchAtUsers', { keyword: String(keyword || '') }); },
        follow: function (who, follow) {
            var args = userRef(who);
            args.follow = follow !== false;
            return call('followUser', args);
        },
        unfollow: function (who) { return call('unfollowUser', userRef(who)); }
    };

    var emoji = {
        groups: function (page) { return call('getEmojiGroups', { page: page || 1 }); },
        items: function (group, page) { return call('getEmojiGroupItems', pick({ group: group, page: page || 1 }, ['group', 'page'])); },
        createGroup: function (name, sort) { return call('createEmojiGroup', pick({ name: name, sort: sort }, ['name', 'sort'])); },
        updateGroup: function (groupId, changes) { return call('updateEmojiGroup', Object.assign({ groupId: id(groupId) }, changes || {})); },
        deleteGroup: function (groupId) { return call('deleteEmojiGroup', { groupId: id(groupId) }); },
        addExisting: function (groupId, emojiId, opts) { return call('addEmojiToGroup', Object.assign({ groupId: id(groupId), emojiId: id(emojiId) }, opts || {})); },
        addUrl: function (groupId, url, opts) { return call('addEmojiUrlToGroup', Object.assign({ groupId: id(groupId), url: String(url) }, opts || {})); },
        updateItem: function (groupId, itemId, changes) { return call('updateEmojiItem', Object.assign({ groupId: id(groupId), emojiId: id(itemId) }, changes || {})); },
        removeItem: function (groupId, itemId) { return call('removeEmojiFromGroup', { groupId: id(groupId), emojiId: id(itemId) }); },
        uploadUrl: function (url, opts) { return call('uploadEmojiUrl', Object.assign({ url: String(url) }, opts || {})); }
    };

    var appearance = {
        items: function () { return call('getAppearanceItems', {}); },
        shop: function () { return call('getAppearanceShop', {}); },
        purchase: function (productId, days) { return call('purchaseAppearanceItem', pick({ productId: id(productId), days: days || 30 }, ['productId', 'days'])); }
    };

    var profession = {
        me: function () { return call('getProfessionMe', {}); },
        detail: function (professionId) { return call('getProfessionDetail', { id: id(professionId) }); },
        records: function (professionId, page, size) { return call('getProfessionRecords', { id: id(professionId), page: page || 1, size: size || 20 }); },
        ranking: function (professionId, page, size) { return call('getProfessionRanking', { id: id(professionId), page: page || 1, size: size || 20 }); },
        progress: function (page, size) { return call('profession.progress', { page: page || 1, size: size || 20 }); },
        levels: function (professionId) { return call('profession.levels', { id: id(professionId) }); }
    };

    var article = {
        list: function (opts) { return call('getArticles', pick(opts, ['page', 'size', 'tag', 'sort', 'type'])); },
        detail: function (articleId) { return call('getArticleDetail', { id: id(articleId) }); },
        heat: function (articleId) { return call('getArticleHeat', { id: id(articleId) }); },
        drafts: function (page, size) { return call('getArticleDrafts', { page: page || 1, size: size || 20 }); },
        draft: function (draftId) { return call('getArticleDraftDetail', { draftId: id(draftId) }); },
        publish: function (value) { return call('publishArticle', value || {}); },
        saveDraft: function (value) { return call('saveArticleDraft', value || {}); },
        deleteDraft: function (draftId) { return call('deleteArticleDraft', { draftId: id(draftId) }); },
        comment: function (articleId, content, opts) { return call('sendArticleComment', Object.assign({ articleId: id(articleId), content: String(content) }, opts || {})); },
        follow: function (articleId) { return call('followArticle', { articleId: id(articleId) }); },
        unfollow: function (articleId) { return call('unfollowArticle', { articleId: id(articleId) }); },
        watch: function (articleId, watch) { return call('watchArticle', { articleId: id(articleId), watch: watch !== false }); },
        vote: function (articleId, direction) { return call('voteArticle', Object.assign({ articleId: id(articleId) }, vote(direction))); },
        voteComment: function (commentId, direction) { return call('voteComment', Object.assign({ commentId: id(commentId) }, vote(direction))); },
        thank: function (articleId) { return call('thankArticle', { articleId: id(articleId) }); },
        thankComment: function (commentId) { return call('thankComment', { commentId: id(commentId) }); },
        reward: function (articleId, points) { return call('rewardArticle', { articleId: id(articleId), points: points }); }
    };

    var breeze = {
        list: function (page, size) { return call('getBreezemoons', { page: page || 1, size: size || 20 }); },
        send: function (content) { return call('sendBreezemoon', { content: String(content) }); }
    };

    var notice = {
        list: function (opts) { return call('getNotices', pick(opts, ['page', 'size', 'type', 'status'])); },
        unread: function () { return call('getNoticeUnreadCount', {}); },
        markAllRead: function () { return call('markAllNoticesRead', {}); }
    };

    var chat = {
        history: function (opts) { return call('getChatRoomHistory', pick(opts, ['size', 'before'])); },
        around: function (messageId, size) { return call('getChatRoomMessagesAround', pick({ messageId: id(messageId), size: size }, ['messageId', 'size'])); },
        send: function (content) { return call('sendChatRoomMessage', { content: String(content) }); },
        sendWithClient: function (content, client, version) { return call('sendChatRoomMessageWithClientType', { content: String(content), client: String(client), version: String(version) }); },
        react: function (messageId, emoji) { return call('reactChatRoomMessage', { messageId: id(messageId), emoji: String(emoji) }); },
        revoke: function (messageId) { return call('revokeChatRoomMessage', { messageId: id(messageId) }); },
        discuss: function (content) { return call('setChatRoomDiscuss', { content: String(content) }); },
        barrage: function (content, color, cost) { return call('sendChatRoomBarrager', pick({ content: String(content), color: color, cost: cost }, ['content', 'color', 'cost'])); },
        barragePrice: function () { return call('getChatRoomBarragerCost', {}); },
        appearance: function () { return call('getChatAppearance', {}); },
        setAppearance: function (opts) { return call('setChatAppearance', pick(opts, ['bubbleId', 'frameId', 'redPacketSkinId'])); },
        upload: function (name, dataBase64, mediaType) { return call('uploadChatFile', pick({ name: name, dataBase64: dataBase64, mediaType: mediaType }, ['name', 'dataBase64', 'mediaType'])); },
        sendRedPacket: function (opts) { return call('sendRedPacket', pick(opts, ['type', 'money', 'count', 'content'])); },
        openRedPacket: function (messageId) { return call('openRedPacket', { messageId: id(messageId) }); },
        setClientType: function (client, version) { return call('chat.setClientType', pick({ client: client, version: version }, ['client', 'version'])); },
        clearClientType: function () { return call('chat.clearClientType', {}); },
        onMessage: function (handler) { return subscribe('chatMessage', handler); },
        onEvent: function (handler) { return subscribe('chatEvent', handler); }
    };

    var privateChat = {
        sessions: function (page) { return call('getPrivateChatSessions', { page: page || 1 }); },
        history: function (peer, opts) { return call('getPrivateChatHistory', pick(Object.assign({ peer: peer }, opts || {}), ['peer', 'size', 'before'])); },
        send: function (peer, content) { return call('sendPrivateChatMessage', { peer: peer, content: String(content) }); },
        revoke: function (messageId) { return call('revokePrivateChatMessage', { messageId: id(messageId) }); },
        markRead: function (peer) { return call('markPrivateChatRead', { peer: peer }); },
        onMessage: function (handler) { return subscribe('privateMessage', handler); }
    };

    var points = {
        transfer: function (username, amount, memo) { return call('transferPoint', pick({ username: String(username), amount: amount, memo: memo }, ['username', 'amount', 'memo'])); },
        purchaseAppearance: function (productId, days) { return call('purchaseAppearanceItem', pick({ productId: id(productId), days: days || 30 }, ['productId', 'days'])); }
    };

    function httpPart(response) {
        if (response && typeof response.status === 'number' && typeof response.body === 'string') {
            return { ok: response.ok !== false, status: response.status, body: response.body };
        }
        if (!response || response.ok !== true) throw failure('http.request', response);
        return { ok: true, status: response.status, body: response.body || '' };
    }
    function httpRequest(opts) {
        return raw('http.request', pick(opts, ['url', 'method', 'headers', 'body', 'timeoutMs'])).then(httpPart);
    }
    function httpStream(opts, handlers) {
        handlers = typeof handlers === 'function' ? { chunk: handlers } : (handlers || {});
        var streamId = opts.streamId || ('stream-' + Math.random().toString(36).slice(2));
        var unsubscribe = subscribe('httpStream', function (event) {
            if (!event || event.streamId !== streamId) return;
            if (event.type === 'chunk') { if (handlers.chunk) handlers.chunk(event.data); }
            else if (event.type === 'done') { unsubscribe(); if (handlers.done) handlers.done(); }
            else if (event.type === 'error') { unsubscribe(); if (handlers.error) handlers.error(event.error || '流式接收失败'); }
        });
        return raw('http.stream.start', pick(Object.assign({}, opts, { streamId: streamId }), ['streamId', 'url', 'method', 'headers', 'body', 'timeoutMs']))
            .then(function (response) {
                if (!response || response.ok !== true) { unsubscribe(); throw failure('http.stream.start', response); }
                return {
                    streamId: streamId,
                    abort: function () { unsubscribe(); return call('http.stream.abort', { streamId: streamId }); }
                };
            }, function (error) { unsubscribe(); throw error; });
    }
    var http = {
        request: httpRequest,
        get: function (url, opts) {
            return httpRequest(Object.assign({ method: 'GET' }, opts || {}, { url: url })).then(function (result) {
                if (!result.ok) throw new FishPiError('HTTP ' + result.status, 'http_status', result.status);
                return result.body;
            });
        },
        post: function (url, body, opts) {
            return httpRequest(Object.assign({ method: 'POST', body: body }, opts || {}, { url: url })).then(function (result) {
                if (!result.ok) throw new FishPiError('HTTP ' + result.status, 'http_status', result.status);
                return result.body;
            });
        },
        stream: httpStream,
        abortStream: function (streamId) { return call('http.stream.abort', { streamId: String(streamId) }); }
    };

    function v3Request(opts) {
        return raw('v3.request', pick(opts, ['path', 'method', 'body', 'idempotencyKey', 'timeoutMs'])).then(function (response) {
            if (response && typeof response.status === 'number' && typeof response.body === 'string') {
                return { ok: response.ok !== false, status: response.status, body: response.body };
            }
            if (!response || response.ok !== true) throw failure('v3.request', response);
            return { ok: true, status: response.status, body: response.body || '' };
        });
    }
    var v3 = {
        request: v3Request,
        get: function (path, opts) { return v3Request(Object.assign({ method: 'GET' }, opts || {}, { path: path })); },
        post: function (path, body, opts) { return v3Request(Object.assign({ method: 'POST', body: body }, opts || {}, { path: path })); },
        put: function (path, body, opts) { return v3Request(Object.assign({ method: 'PUT', body: body }, opts || {}, { path: path })); },
        patch: function (path, body, opts) { return v3Request(Object.assign({ method: 'PATCH', body: body }, opts || {}, { path: path })); },
        delete: function (path, body, opts) { return v3Request(Object.assign({ method: 'DELETE', body: body }, opts || {}, { path: path })); }
    };

    var storage = {
        get: function (key, fallback) {
            return raw('storage.get', { key: String(key) }).then(function (response) {
                if (!response || response.ok !== true) throw failure('storage.get', response);
                if (response.value === null || response.value === undefined) return fallback;
                if (typeof response.value !== 'string') return response.value;
                try { return JSON.parse(response.value); } catch (error) { return fallback; }
            });
        },
        set: function (key, value) {
            return call('storage.set', { key: String(key), value: JSON.stringify(value === undefined ? null : value) }).then(function () { return value; });
        },
        remove: function (key) { return call('storage.remove', { key: String(key) }); }
    };

    function uiDoc(dialog, title, builder) {
        var doc = dialog ? fishpi.ui.dialog(title || '插件') : fishpi.ui.page(title || '插件');
        if (typeof builder === 'function') builder(doc);
        return doc;
    }
    var ui = {
        page: function (title, builder) { return uiDoc(false, title, builder); },
        dialog: function (title, builder) { return uiDoc(true, title, builder); },
        show: function (title, builder) {
            var doc = uiDoc(false, title, builder);
            return doc.open().then(function () { return doc; });
        },
        showDialog: function (title, builder) {
            var doc = uiDoc(true, title, builder);
            return doc.open().then(function () { return doc; });
        },
        toast: function (text) { return call('systemMessage', { text: String(text) }); },
        notify: function (value) { return call('app.notify', typeof value === 'object' && value !== null ? value : { text: String(value) }); },
        copy: function (text) { return call('ui.copy', { text: String(text === undefined || text === null ? '' : text) }); },
        exportCard: function (opts) { return call('ui.exportCard', opts || {}); }
    };

    var toolbarBindings = [];
    function toolbarOne(entry) {
        entry = entry || {};
        var entryId = String(entry.id);
        var handlers = {};
        var actions = (entry.actions || []).map(function (action) {
            action = action || {};
            if (typeof action.onClick === 'function') handlers[String(action.id)] = action.onClick;
            return { id: action.id, label: action.label, subtitle: action.subtitle, icon: action.icon, enabled: action.enabled !== false };
        });
        var unsubscribe = subscribe('toolbarAction', function (event) {
            if (!event || event.entryId !== entryId) return;
            var handler = handlers[event.actionId];
            if (handler) handler(event);
        });
        var binding = { entryId: entryId, unsubscribe: unsubscribe };
        toolbarBindings.push(binding);
        return call('toolbar.register', { id: entryId, title: entry.title, icon: entry.icon, actions: actions }).then(function () {
            return {
                id: entryId,
                unregister: function () {
                    var index = toolbarBindings.indexOf(binding);
                    if (index >= 0) toolbarBindings.splice(index, 1);
                    unsubscribe();
                    return call('toolbar.unregister', { id: entryId });
                }
            };
        }, function (error) {
            var index = toolbarBindings.indexOf(binding);
            if (index >= 0) toolbarBindings.splice(index, 1);
            unsubscribe();
            throw error;
        });
    }
    function toolbar(entries) {
        return Array.isArray(entries) ? Promise.all(entries.map(toolbarOne)) : toolbarOne(entries);
    }
    toolbar.clear = function () {
        toolbarBindings.forEach(function (binding) { binding.unsubscribe(); });
        toolbarBindings = [];
        return call('toolbar.clear', {});
    };
    toolbar.unregister = function (entryId) {
        var target = String(entryId);
        toolbarBindings = toolbarBindings.filter(function (binding) {
            if (binding.entryId !== target) return true;
            binding.unsubscribe();
            return false;
        });
        return call('toolbar.unregister', { id: target });
    };

    var menuBindings = [];
    function menuOne(entry) {
        entry = entry || {};
        var menuId = String(entry.id);
        var unsubscribe = subscribe('menuAction', function (event) {
            if (!event || event.actionId !== menuId) return;
            if (typeof entry.onClick === 'function') entry.onClick(event);
        });
        var binding = { id: menuId, unsubscribe: unsubscribe };
        menuBindings.push(binding);
        return call('menu.register', pick({ id: entry.id, label: entry.label, scene: entry.scene || 'chatRoom' }, ['id', 'label', 'scene'])).then(function () {
            return {
                id: menuId,
                unregister: function () {
                    var index = menuBindings.indexOf(binding);
                    if (index >= 0) menuBindings.splice(index, 1);
                    unsubscribe();
                    return call('menu.unregister', { id: menuId });
                }
            };
        }, function (error) {
            var index = menuBindings.indexOf(binding);
            if (index >= 0) menuBindings.splice(index, 1);
            unsubscribe();
            throw error;
        });
    }
    function menu(entries) {
        return Array.isArray(entries) ? Promise.all(entries.map(menuOne)) : menuOne(entries);
    }
    menu.clear = function () {
        menuBindings.forEach(function (binding) { binding.unsubscribe(); });
        menuBindings = [];
        return call('menu.clear', {});
    };
    menu.unregister = function (menuId) {
        var target = String(menuId);
        menuBindings = menuBindings.filter(function (binding) {
            if (binding.id !== target) return true;
            binding.unsubscribe();
            return false;
        });
        return call('menu.unregister', { id: target });
    };

    function report(error) {
        try {
            var text = error && error.message ? error.message : String(error);
            fishpi.call('app.notify', { title: '插件出错', text: text.slice(0, 300) });
        } catch (ignored) {}
    }
    function run(fn) {
        try {
            var result = fn();
            if (result && typeof result.then === 'function') {
                return result.then(function (value) { return value; }, function (error) { report(error); return undefined; });
            }
            return result;
        } catch (error) {
            report(error);
            return undefined;
        }
    }

    return {
        version: '3.1.0',
        call: call,
        raw: raw,
        on: subscribe,
        off: off,
        error: FishPiError,
        run: run,
        events: {
            on: subscribe,
            chatMessage: function (handler) { return subscribe('chatMessage', handler); },
            chatEvent: function (handler) { return subscribe('chatEvent', handler); },
            privateMessage: function (handler) { return subscribe('privateMessage', handler); },
            toolbar: function (handler) { return subscribe('toolbarAction', handler); },
            menu: function (handler) { return subscribe('menuAction', handler); },
            uiAction: function (handler) { return subscribe('uiAction', handler); },
            stream: function (handler) { return subscribe('httpStream', handler); }
        },
        account: account,
        emoji: emoji,
        appearance: appearance,
        profession: profession,
        article: article,
        breeze: breeze,
        notice: notice,
        chat: chat,
        privateChat: privateChat,
        points: points,
        http: http,
        v3: v3,
        storage: storage,
        ui: ui,
        toolbar: toolbar,
        menu: menu
    };
})();
