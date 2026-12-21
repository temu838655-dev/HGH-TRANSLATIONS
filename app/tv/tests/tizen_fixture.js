// Test double for call sequencing only. No video surface is simulated.
window.calls = [];
window.tizen = {
    systeminfo: {
        getPropertyValue(name, ok) {
            if (name !== 'VIDEOSOURCE') throw Error(name);
            ok({connected:[{type:'TV',number:0},{type:'HDMI',number:2},{type:'HDMI',number:3}]});
        }
    },
    tvwindow: {
        getSource() { return {type:'TV',number:0}; },
        setSource(source, ok, fail) {
            calls.push(source.type + source.number);
            if (source.number === 3) fail({name:'SecurityError'});
            else ok(source);
        },
        show(ok, fail, rect, type, z) { calls.push([rect,type,z]); ok(rect); },
        hide(ok) { calls.push('hide'); ok(); }
    }
};
