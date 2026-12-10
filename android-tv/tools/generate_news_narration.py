#!/usr/bin/env python3
"""Build-time audio only; no AWS keys or models are packaged."""
import os, pathlib, subprocess, sys, tempfile, time, urllib.error, urllib.request, wave, zipfile, shutil, json
PHRASES = {
    "global": "Brêiquin niús. Argos Órbis.",
    "brasil": "Sismo no Brasil.",
    "regional": "Sismo regional.",
    "seismic_update": "Atualização sísmica.",
    "seismic_estimate": "Nova estimativa de magnitude.",
    "tsunami_warning": "Atenção. Tsunami. Alerta vermelho.",
    "tsunami_watch": "Atenção. Tsunami. Alerta amarelo.",
    "tsunami_advisory": "Atenção. Tsunami. Alerta laranja.",
    "tsunami_ended": "Atenção. Tsunami. Aviso encerrado.",
    "tsunami_no_threat": "Atenção. Tsunami. Sem ameaça para as regiões indicadas.",
    "tsunami_threat": "Atenção. Tsunami. Ameaça internacional.",
    "tsunami_unknown": "Situação de tsunami não confirmada.",
    "tsunami_info": "Atenção. Tsunami. Boletim informativo.",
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
# Dynamic summary fragments, Razo voice only (MIT): magnitude + place spoken
# after the fixed category phrase. Ids must match TvNarration.seismicSummary.
FRAGMENTS = {
    "frag_magnitude": "Magnitude",
    "frag_virgula": "vírgula",
    # Civil-defense dynamic summary phenomena (ids match TvNarration.civilSummary).
    "frag_civil_chuva_intensa": "Chuva intensa",
    "frag_civil_tempestade": "Tempestade",
    "frag_civil_vendaval": "Vendaval",
    "frag_civil_granizo": "Granizo",
    "frag_civil_alagamento": "Alagamento",
    "frag_civil_onda_de_calor": "Onda de calor",
    "frag_civil_baixa_umidade": "Baixa umidade",
    "frag_civil_geada": "Geada",
    "frag_civil_onda_de_frio": "Onda de frio",
    "frag_civil_deslizamento": "Deslizamento",
    "frag_civil_incendio": "Incêndio",
    "frag_civil_seca": "Seca",
    "frag_civil_raios": "Raios",
    **{f"frag_n{i}": word for i, word in enumerate(
        ["zero", "um", "dois", "três", "quatro", "cinco", "seis", "sete", "oito", "nove", "dez"])},
    **{f"frag_uf_{uf}": name for uf, name in {
        "ac": "Acre", "al": "Alagoas", "ap": "Amapá", "am": "Amazonas",
        "ba": "Bahia", "ce": "Ceará", "df": "Distrito Federal",
        "es": "Espírito Santo", "go": "Goiás", "ma": "Maranhão",
        "mt": "Mato Grosso", "ms": "Mato Grosso do Sul", "mg": "Minas Gerais",
        "pa": "Pará", "pb": "Paraíba", "pr": "Paraná", "pe": "Pernambuco",
        "pi": "Piauí", "rj": "Rio de Janeiro", "rn": "Rio Grande do Norte",
        "rs": "Rio Grande do Sul", "ro": "Rondônia", "rr": "Roraima",
        "sc": "Santa Catarina", "sp": "São Paulo", "se": "Sergipe",
        "to": "Tocantins"}.items()},
    **{f"frag_pais_{cc}": name for cc, name in {
        "cl": "Chile", "pe": "Peru", "ar": "Argentina", "bo": "Bolívia",
        "co": "Colômbia", "ec": "Equador", "ve": "Venezuela", "mx": "México",
        "us": "Estados Unidos", "ca": "Canadá", "jp": "Japão",
        "id": "Indonésia", "ph": "Filipinas", "tr": "Turquia", "gr": "Grécia",
        "it": "Itália", "es": "Espanha", "pt": "Portugal",
        "nz": "Nova Zelândia", "pg": "Papua-Nova Guiné",
        "sb": "Ilhas Salomão", "vu": "Vanuatu", "fj": "Fiji", "to": "Tonga",
        "in": "Índia", "np": "Nepal", "pk": "Paquistão", "af": "Afeganistão",
        "ir": "Irã", "iq": "Iraque", "ru": "Rússia", "cn": "China",
        "tw": "Taiwan", "mm": "Mianmar", "th": "Tailândia", "gt": "Guatemala",
        "cr": "Costa Rica", "pa": "Panamá", "do": "República Dominicana",
        "pr": "Porto Rico", "ht": "Haiti", "is": "Islândia", "al": "Albânia",
        "hr": "Croácia", "ro": "Romênia", "ua": "Ucrânia"}.items()},
}
# Each voice lists candidate sources in preference order. The Razo upstream
# repo (Lucasllfs/Razo-piper-voice) was disabled on Hugging Face (downloads
# return HTTP 401 even though the repo is public and not gated), so the
# official rhasspy/piper-voices mirror of pt_BR-faber-medium (MIT) is the
# fallback: same Piper pt-BR male voice family, stable source. If the Razo
# repo is re-enabled, it automatically becomes the primary source again.
MODELS = {
    "razo": [
        ("https://huggingface.co/Lucasllfs/Razo-piper-voice/resolve/9fd8930ed8da7a3edc086a0da8eec786d1ebce70/", "pt-BR-razo-medium.onnx", "config.json"),
        ("https://huggingface.co/rhasspy/piper-voices/resolve/3aa81dc90fa03bbac332095ba85e1f705d495d13/pt/pt_BR/faber/medium/", "pt_BR-faber-medium.onnx", "pt_BR-faber-medium.onnx.json"),
    ],
    "miro": [
        ("https://huggingface.co/Phoonnx/pipertts_pt-BR_miro/resolve/46f0d47deaf61ed0d83ae56ccb06bfc20bf328a3/", "miro_pt-BR.onnx", "miro_pt-BR.onnx.json"),
    ],
}
PACK = pathlib.Path(__file__).resolve().parents[1] / "voices" / "argos-thiago-21-frases.zip"

PATCH = PACK.with_name("argos-thiago-tsunami-7.zip")
PATCH_IDS = {"tsunami_warning", "tsunami_advisory", "tsunami_watch", "tsunami_info", "tsunami_no_threat", "tsunami_ended", "tsunami_threat"}

def import_thiago(out):
    if not PACK.is_file():
        raise RuntimeError("Upload the original approved Thiago ZIP to android-tv/voices/argos-thiago-21-frases.zip")
    with zipfile.ZipFile(PACK) as archive:
        manifest = json.loads(archive.read("thiago/manifest.json"))
        if manifest["voice"] != "Thiago" or manifest["sampleRate"] != 48000 or {x["id"] for x in manifest["clips"]} != (set(PHRASES) - {"tsunami_threat"}) or len(manifest["clips"]) != len(PHRASES)-1:
            raise RuntimeError("Thiago manifest mismatch")
        for name in set(PHRASES) - PATCH_IDS:
            member = "thiago/" + name + ".mp3"
            info = archive.getinfo(member)
            if not 1000 <= info.file_size <= 180000:
                raise RuntimeError("Invalid Thiago clip " + member)
            (out / "thiago" / (name + ".mp3")).write_bytes(archive.read(info))

    with zipfile.ZipFile(PATCH) as archive:
        for name in PATCH_IDS:
            matches = [i for i in archive.infolist() if pathlib.PurePosixPath(i.filename).name == name + ".mp3"]
            if len(matches) != 1 or not 1000 <= matches[0].file_size <= 180000:
                raise RuntimeError("Invalid replacement clip " + name)
            (out / "thiago" / (name + ".mp3")).write_bytes(archive.read(matches[0]))

def fetch(url, target, limit):
    print("Downloading voice asset:", url, flush=True)
    headers = {"User-Agent": "Argos-Orbis-TV-build/1.0"}
    token = os.environ.get("HF_TOKEN") or os.environ.get("HF_API_TOKEN")
    if token:
        headers["Authorization"] = "Bearer " + token
    last_error = None
    for attempt in range(1, 4):
        try:
            request = urllib.request.Request(url, headers=headers)
            with urllib.request.urlopen(request, timeout=90) as response:
                data = response.read(limit + 1)
            if not data or len(data) > limit:
                raise RuntimeError("Invalid model download")
            target.write_bytes(data)
            return
        except Exception as error:
            last_error = error
            print(f"Download attempt {attempt}/3 failed for {url}: {error}", flush=True)
            if attempt < 3:
                time.sleep(5 * attempt)
    raise RuntimeError(f"Could not download {url} after 3 attempts: {last_error}")

def fetch_model(key, candidates, root):
    model = root / (key + ".onnx")
    config = root / (key + ".onnx.json")
    errors = []
    for base, model_name, config_name in candidates:
        try:
            fetch(base + model_name, model, 100 * 1024 * 1024)
            fetch(base + config_name, config, 128 * 1024)
            print(f"Voice {key}: using source {base}", flush=True)
            return model, config
        except Exception as error:
            errors.append(f"{base}: {error}")
            print(f"Voice {key}: source failed, trying next: {error}", flush=True)
    raise RuntimeError(f"All sources failed for voice {key}: " + " | ".join(errors))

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
        for key, candidates in MODELS.items():
            model, config = fetch_model(key, candidates, root)
            voice = PiperVoice.load(str(model), config_path=str(config))
            clips = dict(PHRASES)
            if key == "razo":
                clips.update(FRAGMENTS)
            for name, phrase in clips.items():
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
    fixed = sum(p.stat().st_size for p in out.glob("*/*.mp3") if not p.name.startswith("frag_"))
    fragments = sum(p.stat().st_size for p in out.glob("razo/frag_*.mp3"))
    if fixed > 3 * 1024 * 1024:
        raise RuntimeError("Fixed narration package above 3 MiB")
    if fragments > 1024 * 1024:
        raise RuntimeError("Summary fragments above 1 MiB")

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
