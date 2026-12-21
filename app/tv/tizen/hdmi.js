// Samsung TVWindow experiment. API success alone does not verify the picture.
(function () {
    'use strict';
    var main = document.querySelector('main');
    var panel = document.createElement('div');
    var stop = document.getElementById('stop');
    var tv, previous, active = false, busy = false, epoch = 0, timeout;
    main.appendChild(panel);
    function note(text) { panel.textContent = text; }
    function restore(message) {
        if (!active && !busy) return;
        ++epoch;
        clearTimeout(timeout);
        active = busy = false;
        document.body.style.background = '';
        main.hidden = false;
        var old = previous;
        previous = null;
        try { tv.hide(function () {}, function () {}, 'MAIN'); } catch (ignore) {}
        if (old) {
            try { tv.setSource(old, function () {}, function () {
                note('Không khôi phục được nguồn cũ. Chọn lại bằng remote.');
            }, 'MAIN'); } catch (e) { message = 'Chọn lại nguồn cũ bằng remote.'; }
        }
        list(message);
        if (!stop.hidden) stop.focus();
    }
    function select(source) {
        if (active || busy) return;
        busy = true;
        var ticket = ++epoch;
        function fail(e) {
            if (ticket === epoch) restore('Lỗi HDMI · ' + e.name);
        }
        timeout = setTimeout(function () { fail({name:'Timeout'}); }, 8000);
        try {
            previous = tv.getSource('MAIN');
            tv.setSource(source, function () {
                if (ticket !== epoch) return;
                try {
                    tv.show(function () {
                        if (ticket !== epoch) return;
                        clearTimeout(timeout);
                        busy = false;
                        active = true;
                        document.body.style.background = 'transparent';
                        main.hidden = true;
                    }, fail, ['0','0','100%','100%'], 'MAIN', 'BEHIND');
                } catch (e) { fail(e); }
            }, fail, 'MAIN');
        } catch (e) { fail(e); }
    }
    function list(message) {
        var ticket = epoch;
        try {
            tv = window.tizen.tvwindow;
            if (!tv || !tv.show || !tv.setSource) return note('TVWindow không khả dụng.');
            window.tizen.systeminfo.getPropertyValue('VIDEOSOURCE', function (info) {
                if (ticket !== epoch) return;
                var ports = info.connected.filter(function (s) { return s.type === 'HDMI'; });
                note((message ? message + ' · ' : '') + (ports.length ?
                    'Thử HDMI · BACK để trở lại ' : 'Không thấy HDMI đang kết nối.'));
                ports.forEach(function (s) {
                    var button = document.createElement('button');
                    button.textContent = 'HDMI ' + s.number;
                    button.onclick = function () { select(s); };
                    panel.appendChild(button);
                });
            }, function (e) { note('Không đọc được nguồn · ' + e.name); });
        } catch (e) { note('TVWindow không khả dụng · ' + e.name); }
    }
    document.addEventListener('keydown', function (e) {
        if ((active || busy) && (e.keyCode === 10009 || e.keyCode === 27)) {
            e.preventDefault();
            e.stopImmediatePropagation();
            restore('');
            return;
        }
        var buttons = Array.prototype.slice.call(panel.querySelectorAll('button'));
        if (!buttons.length || main.hidden) return;
        var anchor = stop.hidden ? document.getElementById('connect') : stop;
        var index = buttons.indexOf(document.activeElement);
        if (index < 0 && (document.activeElement !== anchor || e.keyCode !== 40)) return;
        if (e.keyCode < 37 || e.keyCode > 40) return;
        e.preventDefault();
        e.stopImmediatePropagation();
        if (e.keyCode === 38) anchor.focus();
        else buttons[Math.max(0, Math.min(buttons.length - 1,
            index + (e.keyCode === 37 ? -1 : 1)))].focus();
    }, true);
    document.addEventListener('visibilitychange', function () {
        if (document.hidden) restore('');
        else list('');
    });
    window.addEventListener('pagehide', function () { restore(''); });
    window.hghExitHdmi = function () { restore(''); };
    list('');
}());
