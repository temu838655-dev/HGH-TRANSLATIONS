"""Run manually after installing the selected offline engine and its weights."""
import os
from pathlib import Path
import providers
import soundfile as sf
import numpy as np

out = Path("voice-check")
out.mkdir(exist_ok=True)
names = ["Minh Quân","Mai Anh","Quang Sơn","Ngọc Trân","Adam","Kim Thanh"]
if os.environ["HGH_LOCAL_TTS"] == "piper":
    names = ["piper"]
for i, name in enumerate(names):
    wav, voice = providers.render("Xin chào Việt Nam. Chúc bạn chơi game vui vẻ!",name,1)
    assert voice == name
    path = out / f"{i+1}-{voice}.wav"
    path.write_bytes(wav)
    data,rate = sf.read(path)
    assert 0.5 < len(data)/rate < 30 and np.isfinite(data).all() and np.max(np.abs(data)) > .001
    print(voice,rate,len(data)/rate,flush=True)
