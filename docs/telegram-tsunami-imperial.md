# Argos Orbis — padrão Imperial de tsunami

Referência aprovada: quadro cinematográfico vertical, logo oficial reduzido, título metálico, faixa de gravidade, mapa dominante do Pacífico, epicentro e rodapé com site e Telegram. Não publicar o cenário fictício da referência.

## Especificação visual alvo
- 1170 × 1280 px, margem fina bronze, fundo preto #03080D e oceano #05263F, radar #00D9E8, bronze #D4AF37, prata #EDF6FA.
- Fontes propostas (não identificadas na imagem gerada): Cinzel para marca, Exo 2 Bold para TSUNAMI, Montserrat ExtraBold para alerta, Montserrat Medium para auxiliares, Roboto SemiBold para mapa. Usar atlas licenciados e embutidos; sem serviços pagos.
- Logo oficial com olho, radar, quatro símbolos e inscrições gregas/latinas, centralizado, pequeno. Moldura dupla fina, brilho localizado, sem globo decorativo inferior. Mapa ocupa a maior parte da composição. Rodapé argosorbis.com.br | t.me/argosorbis.
- Warning #C90020 vermelho; Advisory #EA580C laranja; Watch #FACC15 amarelo (texto escuro); Information #2563EB azul; No threat #15803D verde; Ended #6B7280 cinza; desconhecido #64748B.

## Implementação inicial
worker/tsunami-rendering.mjs usa bulletinSurface e atlas existentes, resolução 1080×1920, coordenadas lógicas 800×1440. Logo x340 y30 w120 h84, marca y120, boletim y222, título y258, faixa y350 h66, mapa x30 y480 w740 h700, região y1205, fonte y1280, rodapé y1350. Base cartográfica existente ArcGIS e referências Natural Earth; projeção plana, não globo 3D. Epicentro real com anéis simbólicos (não propagação). Legenda do Telegram mantém dados técnicos. Sem novas dependências ou cron.

## Pendências para fidelidade final
Projeção tridimensional com relevo/batimetria, atlas das fontes alvo, acabamento metálico e luminoso, proporção aprovada, teste visual de costa continental e antimeridiano, rótulos em português e múltiplas gravidades. Não alegar equivalência visual até validar. Nunca inventar alcance, chegada, magnitude ou altura; não confundir referência costeira com inundação. Falha de fonte não equivale a cancelamento. Validar atribuição e termos da cartografia antes de publicar.
