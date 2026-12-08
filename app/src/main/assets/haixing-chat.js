(function () {
    // Read the site's rendered guest chat. Only pass visible text and its message timestamps to Android.
    var rows = document.querySelectorAll('[class*="message-item_chatroom-message-item-box"]');
    var messages = [];
    for (var index = Math.max(0, rows.length - 60); index < rows.length; index++) {
        var row = rows[index];
        var text = row.querySelector('[class*="message-item_message-text"]');
        if (!text) continue;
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
            messages.push({id: item.messageUId, text: text.textContent.slice(0, 150), sentAt: item.sentTime});
        }
    }
    return messages;
}())
