(function () {
    // Read the site's rendered guest chat. Only pass visible text and its message timestamps to Android.
    var cursor = window.__yingqiChatCursor;
    if (!cursor) cursor = window.__yingqiChatCursor = {seen: Object.create(null), ids: []};
    var rows = document.querySelectorAll('[class*="message-item_chatroom-message-item-box"]');
    var messages = [];
    for (var index = Math.max(0, rows.length - 60); index < rows.length; index++) {
        var row = rows[index];
        if (row.__yingqiComment) continue;
        var key = Object.keys(row).find(function (key) {
            return key.indexOf('__reactFiber$') === 0;
        });
        var item = null;
        for (var node = row[key], depth = 0; node && depth < 5; node = node.return, depth++) {
            if (node.memoizedProps && node.memoizedProps.item) {
                item = node.memoizedProps.item;
                break;
            }
        }
        if (item && item.messageType === 'RC:TxtMsg' && item.messageUId && item.sentTime) {
            var text = row.querySelector('[class*="message-item_message-text"]');
            if (!text) continue;
            row.__yingqiComment = true;
            if (cursor.seen[item.messageUId]) continue;
            cursor.seen[item.messageUId] = true;
            cursor.ids.push(item.messageUId);
            messages.push({id: item.messageUId, text: text.textContent.slice(0, 150), sentAt: item.sentTime});
        }
    }
    while (cursor.ids.length > 200) delete cursor.seen[cursor.ids.shift()];
    return messages;
}())
