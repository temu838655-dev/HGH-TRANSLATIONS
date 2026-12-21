"""Package the staged TV app using an existing Samsung TV certificate profile."""
import argparse
from pathlib import Path
import shutil
import re
import subprocess
import tempfile
from xml.etree import ElementTree
import zipfile


def verify_contents(path, files):
    with zipfile.ZipFile(path) as package:
        if package.testzip() or len(set(package.namelist())) != len(package.namelist()):
            raise ValueError("WGT hỏng hoặc có mục trùng")
        for name, content in files.items():
            if package.read(name) != content:
                raise ValueError("Tệp đã thay đổi: " + name)
        for signature in ("author-signature.xml", "signature1.xml"):
            root = ElementTree.fromstring(package.read(signature))
            for tag in ("SignatureValue", "X509Certificate"):
                if not root.findtext(".//{http://www.w3.org/2000/09/xmldsig#}" + tag, "").strip():
                    raise ValueError("Thiếu " + tag + " trong " + signature)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("profile", help="Tên hồ sơ trong Samsung Certificate Manager")
    parser.add_argument("--cli", default="tizen")
    parser.add_argument("--input", type=Path, required=True)
    parser.add_argument("--output", type=Path, default=Path("HGH-Samsung-signed.wgt"))
    args = parser.parse_args()
    if not re.fullmatch(r"[A-Za-z0-9_][A-Za-z0-9_.-]{0,79}", args.profile):
        parser.error("Dùng tên hồ sơ đơn giản, ví dụ HGH_TV.")
    cli = shutil.which(args.cli)
    if not cli:
        parser.error("Không tìm thấy Tizen CLI. Hãy chỉ định --cli.")
    if args.output.exists():
        parser.error("Tệp đích đã tồn tại. Chọn --output khác.")
    with zipfile.ZipFile(args.input) as package:
        files = {name: package.read(name) for name in (
            "config.xml", "icon.png", "index.html", "receiver.js", "hdmi.js", "qrcode.js")}
    with tempfile.TemporaryDirectory() as tmp:
        src = Path(tmp) / "app"
        src.mkdir()
        for name, content in files.items():
            (src / name).write_bytes(content)
        subprocess.run([cli, "package", "-t", "wgt", "-s", args.profile,
                        "-o", tmp, "--", str(src)], check=True)
        result, = Path(tmp).glob("*.wgt")
        verify_contents(result, files)
        with args.output.open("xb") as target:
            target.write(result.read_bytes())
    print("Đã kiểm tra nội dung và sự hiện diện của hai chữ ký. Cần thử cài trên TV có DUID phù hợp.")


if __name__ == "__main__":
    main()
