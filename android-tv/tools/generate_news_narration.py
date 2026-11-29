#!/usr/bin/env python3
"""Generate fixed news announcements at build time; no TTS engine in APK.
Voice: Piper pt_BR-faber-medium, v1.0.0, model card CC0.
Only WAV output is bundled; no Python, model, or runtime network dependency.
"""
import pathlib
import subprocess
import sys
import tempfile
import urllib.request
import wave

BASE = "https://huggingface.co/rhasspy/piper-voices/resolve/v1.0.0/pt/pt_BR/faber/medium/"
MODEL = "pt_BR-faber-medium.onnx"
PHRASES = {
    "global": "Breaking News. Alerta sísmico.",
    "brasil": "Sismo no Brasil.",
    "regional": "Sismo regional.",
    "tsunami": "Boletim de tsunami.",
    "tsunami_update": "Atualização do boletim de tsunami.",
    "tsunami_info": "Informação de tsunami.",
    "weather": "Temperatura. Boletim do tempo.",
    "rain": "Chuva.",
    "market": "Cotação. Brent e dólar.",
    "summary": "Resumo sísmico diário.",
    "test": "Teste de narração. Breaking News. Argos Orbis.",
}

def generate(out):
    from piper import PiperVoice
    out.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="argos-voice-") as temp:
        model = pathlib.Path(temp) / MODEL
        for suffix in ("", ".json"):
            target = pathlib.Path(str(model) + suffix)
            with urllib.request.urlopen(BASE + MODEL + suffix, timeout=90) as response, target.open("wb") as file:
                data = response.read(80 * 1024 * 1024 + 1)
                if len(data) > 80 * 1024 * 1024 or not data:
                    raise RuntimeError("Invalid Piper model download")
                file.write(data)
        voice = PiperVoice.load(str(model))
        for name, phrase in PHRASES.items():
            path = out / (name + ".wav")
            with wave.open(str(path), "wb") as wav:
                voice.synthesize_wav(phrase, wav)
            with wave.open(str(path), "rb") as wav:
                seconds = wav.getnframes() / wav.getframerate()
                if wav.getnchannels() != 1 or wav.getsampwidth() != 2 or not 0.2 <= seconds <= 9:
                    raise RuntimeError("Invalid generated clip: " + name)
            print(f"{name}: {seconds:.2f}s", flush=True)

if __name__ == "__main__":
    out = pathlib.Path(sys.argv[1]).resolve()
    if len(sys.argv) > 2 and sys.argv[2] == "--generate":
        generate(out)
    else:
        with tempfile.TemporaryDirectory(prefix="argos-piper-env-") as temp:
            subprocess.run([sys.executable, "-m", "venv", temp], check=True, timeout=120)
            python = pathlib.Path(temp) / ("Scripts/python.exe" if sys.platform == "win32" else "bin/python")
            subprocess.run([str(python), "-m", "pip", "install", "--disable-pip-version-check", "piper-tts==1.3.0"], check=True, timeout=240)
            subprocess.run([str(python), __file__, str(out), "--generate"], check=True, timeout=300)
