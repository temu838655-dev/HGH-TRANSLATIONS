"""Run from app/tv after staging and compiling LabHarness."""
import os
import subprocess
from pathlib import Path
from playwright.sync_api import sync_playwright

proc = subprocess.Popen(['java', '-cp', os.environ['LAB_CP'], 'LabHarness'],
                        text=True, stdin=subprocess.PIPE, stdout=subprocess.PIPE)

def command(s):
    print(s, file=proc.stdin, flush=True)

try:
    assert 'Đang chờ' in proc.stdout.readline()
    with sync_playwright() as p:
        browser = p.chromium.launch(executable_path=os.environ.get('CHROMIUM'))
        tab = browser.new_page()
        tab.on("console", lambda msg: print(msg.text))
        tab.on("pageerror", lambda e: print(e))
        tab.set_default_timeout(5000)
        # Route the lab's private Wi-Fi address to the JVM loopback test server.
        tab.evaluate("""window.WebSocket=class extends WebSocket {
          constructor(url) { super(url.replace('192.168.1.9','127.0.0.1')); }
        }; void 0""")
        root = Path("build/android")
        tab.set_content((root / "index.html").read_text().split("<script")[0])
        for script in ["qrcode.js", "receiver.js"]:
            tab.add_script_tag(content=(root / script).read_text())
        if os.getenv("TIZEN_FIXTURE"):
            tab.add_script_tag(content=Path('tests/tizen_fixture.js').read_text())
            tab.add_script_tag(content=Path('build/tizen/hdmi.js').read_text())
            assert tab.locator('main div button').count() >= 2
            assert not tab.get_by_text('HDMI 1', exact=True).count()
            tab.get_by_text('HDMI 3', exact=True).click()
            assert 'SecurityError' in tab.inner_text('main')
        tab.fill('#host','192.168.1.9')
        tab.click('#connect')
        tab.wait_for_selector('#qr img')
        pin = tab.inner_text('#pin')
        assert len(pin) == 8
        command('send')
        command('00000000' if pin != '00000000' else '11111111')
        assert 'Nhập mã' in proc.stdout.readline()
        assert 'Sai mã' in proc.stdout.readline()
        assert not tab.inner_text('#caption')
        command(pin)
        tab.get_by_text('Đã ghép', exact=False).wait_for()
        assert 'Đã ghép' in proc.stdout.readline()
        command('send')
        tab.get_by_text('Hãy ở gần tôi.').wait_for()
        assert 'ACK' in proc.stdout.readline()
        command('clear')
        tab.wait_for_selector('#caption:empty', state='attached')
        command('send')
        tab.get_by_text('Hãy ở gần tôi.').wait_for()
        tab.wait_for_selector('#caption:empty', state='attached')
        if os.getenv("TIZEN_FIXTURE"):
            tab.focus('#stop')
            tab.keyboard.press("ArrowDown")
            tab.keyboard.press("Enter")
            assert tab.is_hidden("main")
            assert tab.evaluate('calls.slice(-2)') == ['HDMI2', [['0','0','100%','100%'],'MAIN','BEHIND']]
            line = 'Đi tiếp "bên trái" <b>ngay</b>!'
            command('cue ' + line)
            tab.get_by_text(line, exact=True).wait_for()
            assert not tab.locator('#caption b').count()
            tab.keyboard.press('Escape')
            assert tab.is_visible('main')
            assert tab.evaluate('calls.slice(-2)') == ['hide','TV0']
            print('PASS mock TVWindow, permission error, BEHIND, dynamic text, restore')
        tab.click('#stop')
        browser.close()
        print('PASS pairing, wrong PIN, sample, ACK, clear, expiry, disconnect')
finally:
    proc.stdin.close()
    proc.wait(timeout=5)
