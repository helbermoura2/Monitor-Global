#!/usr/bin/env python3
"""Esqueleto do detector escondido. NAO publica nada: grava JSONL local com
status=hidden. Requer, no host do detector: pip install seisbench obspy pyocto
(SeisBench GPL-3.0 isolado neste processo; clientes Argos nao o linkam).
TCP SeedLink bloqueado na VM atual: liberar other_tcp ou rodar fora."""
import argparse, json, sys
from datetime import datetime, timezone

def emitir(det, out):
    det = {"status": "hidden", "publicavel": False, **det}
    out.write(json.dumps(det, ensure_ascii=False) + "\n"); out.flush()

def simular(out):
    emitir({"origin_time": datetime.now(timezone.utc).isoformat(),
            "lat": -23.5, "lon": -46.6, "stations": 0, "picks": 0,
            "modelo": "simulado", "nota": "encanamento, nao e deteccao real"}, out)

def rodar(cfg, out):
    try:
        import seisbench.models as sbm
        from obspy.clients.seedlink.easyseedlink import EasySeedLinkClient
    except ImportError as e:
        sys.exit(f"dependencia ausente no host do detector: {e}")
    modelo = getattr(sbm, cfg["modelo"]).from_pretrained(cfg["pesos"])
    modelo.eval()
    buffers = {}
    class Cliente(EasySeedLinkClient):
        def on_data(self, trace):
            chave = f"{trace.stats.network}.{trace.stats.station}"
            buffers.setdefault(chave, []).append(trace)
            # TODO fase 3: janela 60s/passo 10s -> modelo.classify(stream)
            # -> picks -> PyOcto -> localizacao -> emitir(...) escondido.
    cliente = Cliente(cfg["seedlink"])
    for net, sta in cfg["estacoes"]:
        cliente.select_stream(net, sta, cfg.get("selector", "HH?"))
    cliente.run()

if __name__ == "__main__":
    ap = argparse.ArgumentParser(); ap.add_argument("--simular", action="store_true")
    ap.add_argument("--config", default="config.example.json")
    ap.add_argument("--saida", default="deteccoes-escondidas.jsonl")
    a = ap.parse_args()
    with open(a.saida, "a", encoding="utf-8") as out:
        simular(out) if a.simular else rodar(json.load(open(a.config)), out)
