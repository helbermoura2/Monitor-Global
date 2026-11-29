#!/usr/bin/env python3
"""Generate fixed news announcements at build time; no TTS engine in APK.
Voice: Piper pt_BR-faber-medium, v1.0.0, model card CC0.
Only compressed MP3 output is bundled; no Python, model, or runtime network dependency.
"""
import pathlib
import array
import math
import subprocess
import sys
import tempfile
import urllib.request
import wave

BASE = "https://huggingface.co/rhasspy/piper-voices/resolve/v1.0.0/pt/pt_BR/faber/medium/"
MODEL = "pt_BR-faber-medium.onnx"
PHRASES = {
    "global": "Brêiquin niús. Alerta sísmico.",
    "brasil": "Sismo no Brasil.",
    "regional": "Sismo regional.",
    "tsunami": "Boletim de tsunami.",
    "tsunami_update": "Atualização do boletim de tsunami.",
    "tsunami_info": "Informação de tsunami.",
    "weather": "Temperatura. Boletim do tempo.",
    "rain": "Chuva.",
    "market": "Cotação. Brent e dólar.",
    "summary": "Resumo sísmico diário.",
    "test": "Teste de narração. Argos Órbis.",
    "civil_severe": "Defesa Civil. Alerta severo.",
    "civil_extreme": "Defesa Civil. Alerta extremo.",
    "storm": "Tempestade observada.",
    "hail": "Tempestade observada. Possível granizo.",
}

# Historical speech never starts with the live breaking-news cue.
PHRASES.update({"replay_" + key: "Reprise. " + phrase
                for key, phrase in list(PHRASES.items()) if key not in ("global", "test")})
PHRASES["replay_global"] = "Reprise. Sismo internacional."
PHRASES["replay_no_threat"] = "Reprise. Sem ameaça de tsunami."

def standardize(source, target):
    # TV/HDMI-friendly PCM stereo at 48 kHz; retain pitch and normalize peak.
    with wave.open(str(source), "rb") as wav:
        rate = wav.getframerate()
        if wav.getnchannels() != 1 or wav.getsampwidth() != 2:
            raise RuntimeError("Unexpected Piper PCM format")
        data = array.array("h", wav.readframes(wav.getnframes()))
    if sys.byteorder != "little":
        data.byteswap()
    peak = max(map(abs, data), default=0)
    if peak < 100:
        raise RuntimeError("Silent speech")
    gain = 29000 / peak
    result = array.array("h", [0]) * (48000 * 2 // 5)
    for i in range(int(len(data) * 48000 / rate)):
        position = i * rate / 48000
        j = min(int(position), len(data) - 1)
        fraction = position - j
        sample = round((data[j] * (1 - fraction) + data[min(j + 1, len(data) - 1)] * fraction) * gain)
        result.extend((sample, sample))
    result.extend(array.array("h", [0]) * (48000 * 2 // 5))
    if sys.byteorder != "little":
        result.byteswap()
    with wave.open(str(target), "wb") as wav:
        wav.setparams((2, 2, 48000, 0, "NONE", "not compressed"))
        wav.writeframes(result.tobytes())

def generate(out):
    from piper import PiperVoice, SynthesisConfig
    import imageio_ffmpeg
    encoder = imageio_ffmpeg.get_ffmpeg_exe()
    subprocess.run([encoder, '-version'], check=True, timeout=15, stdout=subprocess.DEVNULL)
    out.mkdir(parents=True, exist_ok=True)
    for old in out.glob("*.wav"):
        old.unlink()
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
            path = out / (name + ".mp3")
            normalized = pathlib.Path(temp) / (name + "-normalized.wav")
            source = pathlib.Path(temp) / (name + "-original.wav")
            with wave.open(str(source), "wb") as wav:
                voice.synthesize_wav(phrase, wav, syn_config=SynthesisConfig(length_scale=1.22, noise_scale=0.45, noise_w_scale=0.55))
            standardize(source, normalized)
            subprocess.run([encoder, "-nostdin", "-v", "error", "-y", "-i", str(normalized), "-c:a", "libmp3lame", "-b:a", "96k", str(path)], check=True, timeout=30)
            with wave.open(str(normalized), "rb") as wav:
                seconds = wav.getnframes() / wav.getframerate()
                if wav.getnchannels() != 2 or wav.getframerate() != 48000 or wav.getsampwidth() != 2 or not 0.2 <= seconds <= 11:
                    raise RuntimeError("Invalid generated clip: " + name)
            if not 1000 <= path.stat().st_size <= 180000:
                raise RuntimeError("Invalid compressed clip: " + name)
            print(f"{name}: {seconds:.2f}s, {path.stat().st_size} bytes", flush=True)
    if sum(p.stat().st_size for p in out.glob("*.mp3")) > 2 * 1024 * 1024:
        raise RuntimeError("Narration package above 2 MiB")

if __name__ == "__main__":
    out = pathlib.Path(sys.argv[1]).resolve()
    if len(sys.argv) > 2 and sys.argv[2] == "--generate":
        generate(out)
    else:
        with tempfile.TemporaryDirectory(prefix="argos-piper-env-") as temp:
            subprocess.run([sys.executable, "-m", "venv", temp], check=True, timeout=120)
            python = pathlib.Path(temp) / ("Scripts/python.exe" if sys.platform == "win32" else "bin/python")
            subprocess.run([str(python), "-m", "pip", "install", "--disable-pip-version-check", "piper-tts==1.3.0", "imageio-ffmpeg==0.6.0"], check=True, timeout=240)
            subprocess.run([str(python), __file__, str(out), "--generate"], check=True, timeout=600)
