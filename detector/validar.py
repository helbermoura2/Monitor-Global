#!/usr/bin/env python3
"""Valida deteccoes provisorias contra catalogo oficial. Gate sempre fechado
sem metricas aprovadas: nada vira alerta publico daqui."""
import json, math, sys
from datetime import datetime, timezone

def parse_t(s): return datetime.fromisoformat(s.replace("Z", "+00:00")).timestamp()
def hav_km(a, b, c, d):
    r = 6371.0; p = math.radians
    h = math.sin(p(c-a)/2)**2 + math.cos(p(a))*math.cos(p(c))*math.sin(p(d-b)/2)**2
    return 2*r*math.asin(math.sqrt(h))

def validar(deteccoes, catalogo, dt_max=120.0, dist_max=150.0,
            precisao_min=0.95, falsos_dia_max=0.1, dias=1.0):
    usados, confirmados, falsos = set(), [], []
    for det in deteccoes:
        melhor = None
        for i, ev in enumerate(catalogo):
            if i in usados: continue
            dt = abs(parse_t(det["origin_time"]) - parse_t(ev["origin_time"]))
            dist = hav_km(det["lat"], det["lon"], ev["lat"], ev["lon"])
            if dt <= dt_max and dist <= dist_max and (melhor is None or dt < melhor[0]):
                melhor = (dt, dist, i)
        if melhor:
            usados.add(melhor[2]); confirmados.append({**det, "oficial": catalogo[melhor[2]],
                "dt_s": round(melhor[0], 1), "dist_km": round(melhor[1], 1)})
        else:
            falsos.append(det)
    perdidos = [ev for i, ev in enumerate(catalogo) if i not in usados]
    prec = len(confirmados)/len(deteccoes) if deteccoes else 0.0
    rec = len(confirmados)/len(catalogo) if catalogo else 0.0
    falsos_dia = len(falsos)/dias if dias else float("inf")
    publicavel = bool(deteccoes) and prec >= precisao_min and falsos_dia <= falsos_dia_max
    return {"confirmados": confirmados, "falsos": falsos, "perdidos": perdidos,
            "precisao": round(prec, 4), "recall": round(rec, 4),
            "falsos_por_dia": round(falsos_dia, 3), "publicavel": publicavel,
            "motivo_gate": "metricas aprovadas" if publicavel else
            "gate fechado: precisao/falsos fora da meta ou sem dados"}

if __name__ == "__main__":
    det = json.load(open(sys.argv[1])); cat = json.load(open(sys.argv[2]))
    dias = float(sys.argv[3]) if len(sys.argv) > 3 else 1.0
    print(json.dumps(validar(det, cat, dias=dias), ensure_ascii=False, indent=2))
