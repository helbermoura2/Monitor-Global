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
# Dynamic summary fragments, Dora voice only (Kokoro-82M pf_dora, Apache
# 2.0; owner chose a female Brazilian voice for the summary): the full
# banner data spoken after the fixed category phrase. Ids must match
# TvNarration. Dora is mandatory: if the Kokoro download/synthesis fails,
# the build fails instead of silently publishing another voice (the
# 1.0.199 release shipped Piper Miro fragments in the dora/ folder
# through the old fallback while the UI said "voz Dora").
FRAGMENTS = {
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
    # Dynamic summary for every banner point (ids match TvNarration).
    "frag_e": "e", "frag_menos": "menos", "frag_graus": "graus",
    "frag_hoje": "Hoje", "frag_amanha": "Amanhã",
    "frag_minima": "mínima", "frag_maxima": "máxima",
    "frag_chance_chuva": "chance de chuva", "frag_por_cento": "por cento",
    "frag_dolar": "Dólar", "frag_brent": "Brent",
    "frag_alta": "alta de", "frag_baixa": "baixa de",
    "frag_sismos": "sismos", "frag_sismos_dia": "sismos no dia",
    "frag_mais_de": "mais de", "frag_mil": "mil",
    "frag_maior_magnitude": "maior magnitude",
    "frag_magnitude_seis_mais": "de magnitude seis ou mais",
    "frag_potencial_severo": "Potencial severo",
    "frag_nucleo_tempestade": "Núcleo de tempestade",
    "frag_trovoada": "Trovoada registrada",
    "frag_trovoada_proximidades": "Trovoada nas proximidades",
    "frag_raios_detectados": "Raios detectados",
    # Storm Tracker projection: heading, speed, trend, estimated arrival.
    "frag_rumo_norte": "rumo norte", "frag_rumo_nordeste": "rumo nordeste",
    "frag_rumo_leste": "rumo leste", "frag_rumo_sudeste": "rumo sudeste",
    "frag_rumo_sul": "rumo sul", "frag_rumo_sudoeste": "rumo sudoeste",
    "frag_rumo_oeste": "rumo oeste", "frag_rumo_noroeste": "rumo noroeste",
    "frag_km_hora": "quilômetros por hora",
    "frag_intensificando": "intensificando",
    "frag_enfraquecendo": "enfraquecendo",
    "frag_aproximacao_estimada": "aproximação estimada em",
    "frag_chuva_agora": "Chuva agora",
    "frag_chuva_fraca": "Chuva fraca agora",
    "frag_chuva_moderada": "Chuva moderada agora",
    "frag_chuva_forte_agora": "Chuva forte agora",
    "frag_chuva_muito_forte": "Chuva muito forte agora",
    "frag_chuva_prevista": "Chuva prevista",
    "frag_em": "em", "frag_minutos": "minutos",
    "frag_sem_chuva": "Sem chuva na próxima hora",
    "frag_chuva_medida": "Chuva medida nas proximidades",
    "frag_chuva_modelos": "Modelos indicam chuva",
    "frag_cond_ceu_limpo": "céu limpo", "frag_cond_nublado": "nublado",
    "frag_cond_nevoeiro": "nevoeiro", "frag_cond_garoa": "garoa",
    "frag_cond_chuva": "chuva", "frag_cond_chuva_forte": "chuva forte",
    "frag_cond_trovoadas": "trovoadas",
    # Complete summary: depth, civil validity/guidance, weather details,
    # rain duration, market variation state and daily breakdown.
    "frag_profundidade": "profundidade de",
    "frag_quilometros": "quilômetros",
    "frag_valido_ate": "válido até",
    "frag_hora": "hora", "frag_horas": "horas",
    "frag_orient_abrigo": "Abrigue-se em local seguro",
    "frag_orient_alagamento": "Evite áreas alagadas",
    "frag_orient_arvores": "Evite árvores e postes",
    "frag_orient_calor": "Hidrate-se e evite o sol",
    "frag_sensacao": "sensação de",
    "frag_umidade": "umidade de",
    "frag_vento": "vento de",
    "frag_duracao_estimada": "duração estimada de",
    "frag_sem_variacao": "sem variação",
    "frag_variacao_indisponivel": "variação indisponível",
    "frag_magnitude_cinco": "de magnitude cinco",
    "frag_magnitude_quatro": "de magnitude quatro",
    **{f"frag_n{i}": word for i, word in [
        (11, "onze"), (12, "doze"), (13, "treze"), (14, "quatorze"),
        (15, "quinze"), (16, "dezesseis"), (17, "dezessete"),
        (18, "dezoito"), (19, "dezenove"), (20, "vinte"), (30, "trinta"),
        (40, "quarenta"), (50, "cinquenta"), (60, "sessenta"),
        (70, "setenta"), (80, "oitenta"), (90, "noventa"),
        (100, "cento"), (200, "duzentos"), (300, "trezentos"),
        (400, "quatrocentos"), (500, "quinhentos"), (600, "seiscentos"),
        (700, "setecentos"), (800, "oitocentos"), (900, "novecentos")]},
    "frag_cem": "cem",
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
# Composite fragments: frequent joins synthesized as one natural phrase
# instead of word-by-word splices (owner: summary sounded robotic, e.g.
# "tres"/"oito" as isolated utterances). Magnitude whole part, decimal
# tenth and compound numbers 21-79 (temperature, ETA, speed, percent,
# cents) each become a single clip; rarer joins keep the base fragments.
_WORDS = {0: "zero", 1: "um", 2: "dois", 3: "três", 4: "quatro", 5: "cinco",
          6: "seis", 7: "sete", 8: "oito", 9: "nove", 10: "dez",
          20: "vinte", 30: "trinta", 40: "quarenta", 50: "cinquenta",
          60: "sessenta", 70: "setenta", 80: "oitenta", 90: "noventa"}
FRAGMENTS.update({f"frag_mag_n{i}": f"magnitude {_WORDS[i]}" for i in range(11)})
FRAGMENTS.update({f"frag_virgula_n{i}": f"vírgula {_WORDS[i]}" for i in range(10)})
FRAGMENTS.update({f"frag_num_{n}": f"{_WORDS[n // 10 * 10]} e {_WORDS[n % 10]}"
                  for n in range(21, 80) if n % 10})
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
        # Resilient fallback so a Miro download failure does not break the
        # publication; Miro remains the preferred summary voice.
        ("https://huggingface.co/rhasspy/piper-voices/resolve/3aa81dc90fa03bbac332095ba85e1f705d495d13/pt/pt_BR/faber/medium/", "pt_BR-faber-medium.onnx", "pt_BR-faber-medium.onnx.json"),
    ],
}
# Dora (Kokoro-82M, pf_dora, Apache 2.0): model + voices downloaded at
# build time only; nothing of the model is packaged in the APK.
KOKORO_BASE = "https://github.com/thewh1teagle/kokoro-onnx/releases/download/model-files-v1.0/"
KOKORO_MODEL = ("kokoro-v1.0.int8.onnx", 120 * 1024 * 1024)
KOKORO_VOICES = ("voices-v1.0.bin", 40 * 1024 * 1024)
# Dora fragments ship at the same delivery quality as Thiago's fixed
# phrases (48 kHz, 64 kbps mono MP3). Kokoro synthesizes at 24 kHz
# natively; the encode upsamples with soxr when the ffmpeg build has it.
# 271 fragments at 64k measure 2,137,443 bytes / 2.04 MiB locally
# (vs 823,196 bytes at the old 24k), which still leaves the APK well
# under the legacy updater ceiling (8 MiB - 64 KiB = 7.94 MiB): the
# 1.0.199 APK was 4.47 MiB, so the +1.25 MiB delta lands around
# ~5.73 MiB. The fragment cap below keeps headroom for growth
# without silently dropping back to a hissy low bitrate.
FRAGMENT_BITRATE = "64k"
FRAGMENT_SAMPLE_RATE = "48000"
FRAGMENT_LIMIT = 3 * 1024 * 1024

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

_soxr_cache = {}

def resample_filter(encoder, sample_rate):
    """Upsample to the delivery rate with soxr when this ffmpeg build
    supports it; fall back to the default resampler otherwise."""
    if encoder not in _soxr_cache:
        try:
            probe = subprocess.run([encoder, "-nostdin", "-hide_banner",
                "-h", "filter=aresample"], capture_output=True, text=True,
                timeout=30)
            _soxr_cache[encoder] = "soxr" in (probe.stdout + probe.stderr)
        except Exception:
            _soxr_cache[encoder] = False
    if _soxr_cache[encoder]:
        return f"aresample={sample_rate}:resampler=soxr:precision=28"
    return f"aresample={sample_rate}"

def encode(encoder, source, path, fragment):
    if fragment:
        # Trim BEFORE loudnorm: normalizing first raised the fragment
        # tails (Kokoro decay/murmur, heard by the owner as little "ne"
        # sounds in the pauses) above the old -50dB threshold, so almost
        # nothing was cut and joins carried 0.3-0.9s of dead air. The
        # sample-domain trim in generate_dora does the precise cut; this
        # tighter -42dB pass is the safety net.
        audio_filter = ("silenceremove=start_periods=1:start_threshold=-42dB:start_silence=0.01,"
            "areverse,"
            "silenceremove=start_periods=1:start_threshold=-42dB:start_silence=0.01,"
            "areverse,"
            "loudnorm=I=-18:TP=-2:LRA=7,"
            + resample_filter(encoder, FRAGMENT_SAMPLE_RATE))
        bitrate = FRAGMENT_BITRATE
        sample_rate = FRAGMENT_SAMPLE_RATE
    else:
        audio_filter = "loudnorm=I=-18:TP=-2:LRA=7"
        bitrate = "64k"
        sample_rate = "48000"
    subprocess.run([encoder, "-nostdin", "-v", "error", "-y", "-i", str(source), "-af", audio_filter, "-ar", sample_rate, "-ac", "1", "-c:a", "libmp3lame", "-b:a", bitrate, str(path)], check=True, timeout=30)
    if not 1000 <= path.stat().st_size <= 180000:
        raise RuntimeError("Invalid clip: " + str(path))

def write_wav(path, samples, sample_rate):
    import struct
    frames = b"".join(struct.pack("<h", max(-32768, min(32767, int(x * 32767)))) for x in samples)
    with wave.open(str(path), "wb") as wav:
        wav.setnchannels(1); wav.setsampwidth(2); wav.setframerate(sample_rate)
        wav.writeframes(frames)

def trim_fragment(samples, sample_rate):
    """Cut Kokoro edge silence and the audible tail murmur.

    Measured on all 271 fragments: median leading silence 40ms and
    trailing decay 99ms below -40dBFS, with the last 250ms still at
    -23..-35dB (final-syllable decay the owner hears as "ne" in the
    pauses). Keep only 10ms before and 25ms after the -42dBFS speech
    span, then fade the last 40ms out so the decay cannot murmur into
    the join. The -42dB span keeps final consonants (tres/seis/raios
    sibilance sits well above it); the pads keep the attack intact.
    """
    import math
    frame = max(1, int(sample_rate * 0.005))
    count = len(samples) // frame
    if count < 4:
        return samples
    levels = []
    for i in range(count):
        chunk = samples[i * frame:(i + 1) * frame]
        rms = math.sqrt(sum(float(x) * float(x) for x in chunk) / frame)
        levels.append(20 * math.log10(rms + 1e-9))
    speech = [i for i, level in enumerate(levels) if level > -42]
    if not speech:
        return samples
    start = max(0, speech[0] * frame - int(sample_rate * 0.010))
    end = min(len(samples), (speech[-1] + 1) * frame + int(sample_rate * 0.025))
    trimmed = list(samples[start:end])
    fade = min(len(trimmed), int(sample_rate * 0.040))
    for i in range(fade):
        gain = 0.5 * (1 + math.cos(math.pi * i / fade))
        trimmed[len(trimmed) - fade + i] *= gain
    return trimmed

def generate_dora(out, root, encoder):
    """Summary fragments in Dora's voice; raises on any failure so the
    build fails instead of publishing a substitute voice."""
    from kokoro_onnx import Kokoro
    model = root / KOKORO_MODEL[0]; voices = root / KOKORO_VOICES[0]
    fetch(KOKORO_BASE + KOKORO_MODEL[0], model, KOKORO_MODEL[1])
    fetch(KOKORO_BASE + KOKORO_VOICES[0], voices, KOKORO_VOICES[1])
    kokoro = Kokoro(str(model), str(voices))
    for name, phrase in FRAGMENTS.items():
        samples, sample_rate = kokoro.create(phrase, voice="pf_dora", speed=1.0, lang="pt-br")
        source = root / "source.wav"
        write_wav(source, trim_fragment(samples, sample_rate), sample_rate)
        encode(encoder, source, out / "dora" / (name + ".mp3"), True)
    print("Summary fragments: Dora (Kokoro pf_dora)", flush=True)

def generate(out):
    from piper import PiperVoice, SynthesisConfig
    import imageio_ffmpeg
    encoder = imageio_ffmpeg.get_ffmpeg_exe()
    if out.exists():
        shutil.rmtree(out)
    for key in ("thiago", *MODELS, "dora"):
        (out / key).mkdir(parents=True, exist_ok=True)
    import_thiago(out)
    with tempfile.TemporaryDirectory(prefix="argos-voice-") as tmp:
        root = pathlib.Path(tmp)
        for key, candidates in MODELS.items():
            model, config = fetch_model(key, candidates, root)
            voice = PiperVoice.load(str(model), config_path=str(config))
            clips = dict(PHRASES)
            for name, phrase in clips.items():
                source = root / "source.wav"
                path = out / key / (name + ".mp3")
                with wave.open(str(source), "wb") as wav:
                    voice.synthesize_wav(phrase, wav, syn_config=SynthesisConfig(length_scale=1.0))
                encode(encoder, source, path, False)
            del voice
        # Summary fragments: Dora (Kokoro) is mandatory. Never fall back
        # to another voice silently: fail the build so a release labeled
        # "voz Dora" can only ship with Dora fragments.
        try:
            generate_dora(out, root, encoder)
        except Exception as error:
            raise RuntimeError(
                "Dora/Kokoro summary generation failed; refusing to publish "
                f"a substitute voice: {error}") from error
    for path in sorted(out.glob("*/*.mp3")):
        print(path.relative_to(out), path.stat().st_size, flush=True)
    fixed = sum(p.stat().st_size for p in out.glob("*/*.mp3") if not p.name.startswith("frag_"))
    fragments = sum(p.stat().st_size for p in out.glob("dora/frag_*.mp3"))
    if fixed > 3 * 1024 * 1024:
        raise RuntimeError("Fixed narration package above 3 MiB")
    if fragments > FRAGMENT_LIMIT:
        raise RuntimeError(
            f"Summary fragments above {FRAGMENT_LIMIT // (1024 * 1024)} MiB")

def ensure_supported_python():
    """Kokoro (Dora) requires Python >=3.10,<3.14. If the CI default
    python3 is newer, re-exec under a supported interpreter from PATH or
    the GitHub-hosted toolcache instead of failing the Dora install."""
    if (3, 10) <= sys.version_info < (3, 14):
        return
    import glob
    candidates = [shutil.which(name) for name in
                  ("python3.12", "python3.13", "python3.11", "python3.10")]
    candidates += sorted(glob.glob(
        "/opt/hostedtoolcache/Python/3.1[0-3]*/x64/bin/python"), reverse=True)
    for candidate in candidates:
        if candidate and pathlib.Path(candidate).resolve() != pathlib.Path(sys.executable).resolve():
            print(f"Re-exec narration generator under {candidate} "
                  f"(current Python {sys.version.split()[0]} unsupported by Kokoro)", flush=True)
            os.execv(candidate, [candidate, __file__, *sys.argv[1:]])
    raise SystemExit(
        f"Python {sys.version.split()[0]} is unsupported by Kokoro "
        "(requires >=3.10,<3.14) and no supported interpreter was found; "
        "refusing to publish a substitute summary voice")

if __name__ == "__main__":
    ensure_supported_python()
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
            # Kokoro (Dora) is mandatory (requires_python >=3.10,<3.14;
            # CI pins Python 3.12). A failed install fails the build
            # instead of silently shipping another summary voice.
            print("Narration generator Python:", sys.version, flush=True)
            subprocess.run([str(python), "-m", "pip", "install", "--disable-pip-version-check", "kokoro-onnx==0.6.0"], check=True, timeout=240)
            subprocess.run([str(python), __file__, str(out), "--generate"], check=True, timeout=1800)
