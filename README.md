# SeisBench aplicado escondido — Argos site/celular/TV

Regra: provisório rotulado, desligado por padrão, nunca alerta oficial sem
validação contra catálogo oficial + decisão expressa de Helber.

- `api/provisorios.schema.json` — contrato JSON que site/celular/TV consomem.
- `api/provisorios.example.json` — exemplo `enabled:false`, lista vazia pública.
- `clientes/` — gate idêntico nos três clientes: só exibe se
  `enabled && publicavel && status=provisional`, com rótulo
  "PROVISÓRIO — aguardando fonte oficial". Padrão: nada em tela nenhuma.
- `detector/` — serviço separado (GPL isolado, clientes não linkam):
  SeedLink RSBR → SeisBench → associador → JSONL `status=hidden`;
  `validar.py` cruza catálogo oficial, precisão/recall/falsos-dia,
  gate `publicavel=false` fora da meta.
- Publicação: pai/navegador aplica `clientes/` no Monitor-Global
  (site js, android-mobile, android-tv), CI verde, merge/publicar.
  Detector roda fora dos APKs; host/TCP pendente (other_tcp desligado na VM).
