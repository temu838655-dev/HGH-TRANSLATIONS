const test = require('node:test');
const assert = require('node:assert/strict');
const vm = require('node:vm');
const fs = require('node:fs');
const qrcode = require('qrcode-generator');

function lab() {
    const elements = {};
    let socket;
    const context = {
        document: {
            getElementById(id) {
                return elements[id] ||= {hidden:true, textContent:'', focus(){}};
            },
            addEventListener(){}
        },
        qrcode, clearTimeout, setTimeout, requestAnimationFrame: f => f(),
        WebSocket: class {
            constructor() { socket = this; }
            close() {}
        }
    };
    vm.runInNewContext(fs.readFileSync('web/receiver.js','utf8'), context);
    elements.host.value = '192.168.1.2';
    elements.connect.onclick();
    function send(type, sequence, translatedText) {
        socket.onmessage({data:JSON.stringify({version:1,type,pin:'00123456',
            sequence, translatedText, durationMs:500})});
    }
    return {send,elements,socket};
}
test('pairing, ordering, safe text, stale clear and disconnect', () => {
    const {send,elements,socket} = lab();
    send('pair_confirm');
    send('subtitle',1,'blocked');
    assert.equal(elements.caption?.textContent || '', '');
    send('pair_request');
    assert.equal(elements.pin.textContent,'00123456');
    send('pair_confirm');
    send('subtitle',3,'<b>Tiếng Việt</b>');
    send('subtitle',3,'duplicate');
    send('subtitle_clear',2);
    assert.equal(elements.caption.textContent,'<b>Tiếng Việt</b>');
    socket.onclose({code:1000});
    assert.equal(elements.caption.textContent,'');
    assert.equal(elements.pin.textContent,'');
});
test('reject public address', () => {
    const {elements} = lab();
    elements.stop.onclick();
    elements.host.value = '8.8.8.8';
    elements.connect.onclick();
    assert.match(elements.status.textContent,/IPv4/);
});
