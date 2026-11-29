#!/usr/bin/env python3
"""Build-time audio only; no AWS keys or models are packaged."""
import pathlib, subprocess, sys, tempfile, urllib.request, wave, zipfile, shutil, json
PHRASES = {
    "global": "Brêiquin niús. Argos Órbis.",
    "brasil": "Sismo no Brasil.",
    "regional": "Sismo regional.",
    "seismic_update": "Atualização sísmica.",
    "seismic_estimate": "Nova estimativa de magnitude.",
    "tsunami_warning": "Alerta de tsunami.",
    "tsunami_watch": "Vigilância de tsunami.",
    "tsunami_advisory": "Atenção para tsunami.",
    "tsunami_ended": "Aviso de tsunami encerrado.",
    "tsunami_no_threat": "Sem ameaça de tsunami.",
    "tsunami_unknown": "Situação de tsunami não confirmada.",
    "tsunami_info": "Boletim de tsunami.",
    "weather": "Temperatura.",
    "rain": "Chuva.",
    "forecast": "Previsão do tempo.",
    "storm": "Stórm tréquer.",
    "hail": "Possibilidade de granizo.",
    "civil_severe": "Defesa Civil. Alerta severo.",
    "civil_extreme": "Defesa Civil. Alerta extremo.",
    "market": "Cotações.",
    "summary": "Resumo diário."
}
MODELS = {
    "razo": ("https://huggingface.co/Lucasllfs/Razo-piper-voice/resolve/9fd8930ed8da7a3edc086a0da8eec786d1ebce70/", "pt-BR-razo-medium.onnx", "config.json"),
    "miro": ("https://huggingface.co/Phoonnx/pipertts_pt-BR_miro/resolve/46f0d47deaf61ed0d83ae56ccb06bfc20bf328a3/", "miro_pt-BR.onnx", "miro_pt-BR.onnx.json"),
}
PACK = pathlib.Path(__file__).resolve().parents[1] / "voices" / "argos-thiago-21-frases.zip"

def import_thiago(out):
    if not PACK.is_file():
        raise RuntimeError("Upload the original approved Thiago ZIP to android-tv/voices/argos-thiago-21-frases.zip")
    with zipfile.ZipFile(PACK) as archive:
        manifest = json.loads(archive.read("thiago/manifest.json"))
        if manifest["voice"] != "Thiago" or manifest["sampleRate"] != 48000 or {x["id"] for x in manifest["clips"]} != set(PHRASES) or len(manifest["clips"]) != len(PHRASES):
            raise RuntimeError("Thiago manifest mismatch")
        for name in PHRASES:
            member = "thiago/" + name + ".mp3"
            info = archive.getinfo(member)
            if not 1000 <= info.file_size <= 180000:
                raise RuntimeError("Invalid Thiago clip " + member)
            (out / "thiago" / (name + ".mp3")).write_bytes(archive.read(info))

def fetch(url, target, limit):
    print("Downloading voice asset:", url, flush=True)
    request = urllib.request.Request(url, headers={"User-Agent": "Argos-Orbis-TV-build/1.0"})
    with urllib.request.urlopen(request, timeout=90) as response:
        data = response.read(limit + 1)
    if not data or len(data) > limit:
        raise RuntimeError("Invalid model download")
    target.write_bytes(data)

def generate(out):
    from piper import PiperVoice, SynthesisConfig
    import imageio_ffmpeg
    encoder = imageio_ffmpeg.get_ffmpeg_exe()
    if out.exists():
        shutil.rmtree(out)
    for key in ("thiago", *MODELS):
        (out / key).mkdir(parents=True, exist_ok=True)
    import_thiago(out)
    with tempfile.TemporaryDirectory(prefix="argos-voice-") as tmp:
        root = pathlib.Path(tmp)
        for key, (base, model_name, config_name) in MODELS.items():
            model = root / (key + ".onnx")
            config = root / (key + ".onnx.json")
            fetch(base + model_name, model, 100 * 1024 * 1024)
            fetch(base + config_name, config, 128 * 1024)
            voice = PiperVoice.load(str(model), config_path=str(config))
            for name, phrase in PHRASES.items():
                source = root / "source.wav"
                path = out / key / (name + ".mp3")
                with wave.open(str(source), "wb") as wav:
                    voice.synthesize_wav(phrase, wav, syn_config=SynthesisConfig(length_scale=1.0))
                subprocess.run([encoder, "-nostdin", "-v", "error", "-y", "-i", str(source), "-af", "loudnorm=I=-18:TP=-2:LRA=7", "-ar", "48000", "-ac", "1", "-c:a", "libmp3lame", "-b:a", "64k", str(path)], check=True, timeout=30)
                if not 1000 <= path.stat().st_size <= 180000:
                    raise RuntimeError("Invalid clip: " + key + "/" + name)
            del voice
    for path in sorted(out.glob("*/*.mp3")):
        print(path.relative_to(out), path.stat().st_size, flush=True)
    if sum(p.stat().st_size for p in out.glob("*/*.mp3")) > 3 * 1024 * 1024:
        raise RuntimeError("Narration package above 3 MiB")

if __name__ == "__main__":
    out = pathlib.Path(sys.argv[1]).resolve()
    if len(sys.argv) > 2 and sys.argv[2] == "--generate":
        generate(out)
    else:
        if not PACK.is_file():
            raise SystemExit("Missing approved Thiago ZIP in android-tv/voices/")
        with tempfile.TemporaryDirectory(prefix="argos-piper-env-") as tmp:
            subprocess.run([sys.executable, "-m", "venv", tmp], check=True, timeout=120)
            python = pathlib.Path(tmp) / ("Scripts/python.exe" if sys.platform == "win32" else "bin/python")
            subprocess.run([str(python), "-m", "pip", "install", "--disable-pip-version-check", "piper-tts==1.3.0", "imageio-ffmpeg==0.6.0"], check=True, timeout=240)
            subprocess.run([str(python), __file__, str(out), "--generate"], check=True, timeout=900)
