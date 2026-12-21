(function () {
    'use strict';
    function el(id) { return document.getElementById(id); }
    var socket, paired, last, expiry, retry, attempts = 0;
    function clear() {
        clearTimeout(expiry);
        el('caption').textContent = '';
    }
    function reset(message) {
        if (typeof window !== "undefined" && window.hghExitHdmi) window.hghExitHdmi();
        clear();
        clearTimeout(retry);
        paired = false;
        last = 0;
        el('pin').textContent = el('qr').textContent = '';
        el('pair').hidden = el('stop').hidden = true;
        el('setup').hidden = false;
        el('status').textContent = message;
        el('host').focus();
    }
    function cancel() {
        var old = socket;
        socket = null;
        if (old) old.close();
        reset('Đã ngắt kết nối.');
    }
    function receive(ws, msg) {
        if (msg.version !== 1) return;
        if (!paired && msg.type === 'pair_request' && /^[0-9]{8}$/.test(msg.pin)) {
            el('pair').hidden = false;
            el('status').textContent = 'Xác nhận trên điện thoại';
            el('pin').textContent = msg.pin;
            var qr = qrcode(0, 'M');
            qr.addData('HGH1:' + msg.pin);
            qr.make();
            el('qr').innerHTML = qr.createImgTag(6);
        } else if (!paired && msg.type === 'pair_confirm' && !el('pair').hidden) {
            paired = true;
            attempts = 0;
            el('pair').hidden = true;
            el('pin').textContent = el('qr').textContent = '';
            el('status').textContent = 'Đã ghép nối · Chờ câu thử từ điện thoại';
        } else if (paired && (msg.type === 'subtitle' || msg.type === 'subtitle_clear')) {
            if (typeof msg.sequence !== 'number' || msg.sequence % 1 !== 0 || msg.sequence <= last) return;
            if (msg.type === 'subtitle' && (typeof msg.translatedText !== 'string' ||
                msg.translatedText.length > 500 || typeof msg.durationMs !== 'number')) return;
            last = msg.sequence;
            clear();
            if (msg.type === 'subtitle') {
                el('caption').textContent = msg.translatedText;
                expiry = setTimeout(clear, Math.max(250, Math.min(msg.durationMs, 15000)));
            }
            requestAnimationFrame(function () {
                if (socket === ws && ws.readyState === 1)
                    ws.send(JSON.stringify({version:1, type:'ack', sequence:msg.sequence}));
            });
        }
    }
    function connect() {
        var ip = el('host').value.trim();
        if (!/^(10\.|192\.168\.|172\.(1[6-9]|2[0-9]|3[01])\.)/.test(ip) ||
            ip.split('.').length !== 4 || !ip.split('.').every(function (n) {
                return /^(0|[1-9][0-9]{0,2})$/.test(n) && +n <= 255;
            })) return reset('Hãy nhập IPv4 Wi-Fi riêng của điện thoại.');
        el('status').textContent = 'Đang kết nối…';
        el('setup').hidden = true;
        el('stop').hidden = false;
        el('stop').focus();
        var ws;
        try { ws = socket = new WebSocket('ws://' + ip + ':18765/tv'); }
        catch (e) { return reset('TV chặn WebSocket LAN.'); }
        ws.onmessage = function (event) {
            if (ws !== socket || typeof event.data !== 'string' || event.data.length > 4096) return;
            try { receive(ws, JSON.parse(event.data)); }
            catch (e) { cancel(); }
        };
        ws.onclose = function (event) {
            if (socket !== ws) return;
            socket = null;
            reset('Phiên đã đóng hoặc mã đã hết hạn. Hãy ghép lại.');
            if (event.code === 1006 && attempts < 4) {
                el('status').textContent = 'Mất mạng · Đang thử lại, cần xác nhận mã mới';
                el('setup').hidden = true;
                el('stop').hidden = false;
                el('stop').focus();
                retry = setTimeout(connect, 1000 * Math.pow(2, attempts++));
            }
        };
    }
    el('connect').onclick = function () { attempts = 0; connect(); };
    el('stop').onclick = cancel;
    document.addEventListener('keydown', function (event) {
        if (event.keyCode === 10009 || event.keyCode === 461) {
            if (!el('stop').hidden) { event.preventDefault(); cancel(); }
            else if (window.tizen) window.tizen.application.getCurrentApplication().exit();
        }
        if (event.keyCode >= 37 && event.keyCode <= 40 && !el('setup').hidden) {
            if (event.keyCode === 40) el('connect').focus();
            if (event.keyCode === 38) el('host').focus();
        }
    });
    el('host').focus();
}());
