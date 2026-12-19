"""Optional local providers. Model code runs in the server process only."""
import io
import os
import tempfile
import threading
import wave
from functools import lru_cache
from pathlib import Path

model_lock = threading.Lock()


@lru_cache(maxsize=1)
def recognizer():
    from faster_whisper import WhisperModel
    return WhisperModel(os.environ["HGH_WHISPER"], device="cpu", compute_type="int8")


def transcribe(wav, language):
    with model_lock:
        pieces, _ = recognizer().transcribe(io.BytesIO(wav), language=language, beam_size=1,
                                           vad_filter=True, condition_on_previous_text=False)
        return " ".join(piece.text.strip() for piece in pieces).strip()


@lru_cache(maxsize=1)
def neural():
    from vieneu import Vieneu
    return Vieneu()


@lru_cache(maxsize=1)
def piper():
    from piper import PiperVoice
    return PiperVoice.load(os.environ["HGH_PIPER"])


def render(line, name, speed):
    if len(line)>600:
        raise ValueError("Speech clip too long")
    with model_lock:
        if os.getenv("HGH_LOCAL_TTS") == "vieneu":
            try:
                engine = neural()
                with tempfile.TemporaryDirectory() as temp:
                    path = Path(temp) / "clip.wav"
                    engine.save(engine.infer(line, voice=name), str(path))
                    return path.read_bytes(), name
            except Exception:
                if not os.getenv("HGH_PIPER"):
                    raise
        if os.getenv("HGH_PIPER"):
            from piper import SynthesisConfig
            out = io.BytesIO()
            with wave.open(out,"wb") as dest:
                piper().synthesize_wav(line,dest,syn_config=SynthesisConfig(length_scale=1.0/speed))
            return out.getvalue(), "piper"
        raise ValueError("No local voice configured")
