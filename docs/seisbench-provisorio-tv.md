# SeisBench provisório — TV sim, site/celular não

Regra aplicada:

- **TV:** pode exibir detecções provisórias do SeisBench, sempre rotuladas **"Provisório — aguardando fonte oficial"**, somente quando o feed estiver `enabled=true`, `publicavel=true`, `exibir_tv=true`, a detecção for `provisorio=true` e tiver pelo menos 4 estações (`estacoes>=4`).
- **Site e celular:** escondido. Nada de SeisBench na tela padrão; `exibir_site=false`, `exibir_celular=false` e os gates retornam vazio/false para esses canais.
- **Padrão seguro:** `enabled=false` e `publicavel=false` nos exemplos; nenhuma detecção fictícia é publicada.
- O detector continua emitindo `enabled=false`/`publicavel=false` até validação e fonte oficial.
