// ==FishPiPlugin==
// @name         小尾巴
// @author       只有午安(Kirito)
// @version      3.0.0
// @scenes       chatRoom
// ==/FishPiPlugin==

fishpi.toolbar.register({id: 'tail', title: '小尾巴', actions: [{id: 'preview', label: '查看签名文本'}]});
on('toolbarAction', function (e) {
    if (e.entryId !== 'tail' || e.actionId !== 'preview') return;
    ui.dialog('签名预览').text('插件不能修改待发送消息。需使用签名时，可长按下方文本复制并自行粘贴。')
        .json('来自安卓客户端 · https://github.com/KwdeTfpv/fishpi-rust-sdk/releases/latest').open();
});
