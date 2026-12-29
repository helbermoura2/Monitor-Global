# Argos Orbis — regras do projeto

Repo do Argos Orbis inteiro: app mobile (`android-mobile/`), app de TV
(`android-tv/`), núcleo compartilhado das tarjas (`android-core/`,
consumido também pelo Mosaico TV via pin), site `argosorbis.com.br`,
Workers e o canal do Telegram. O Argos é o cérebro dos avisos: decide
fila, elegibilidade, anti-repetição e narração; as telas desenham.

## Regras firmadas pelo Helber

- Sempre o máximo, nunca o mínimo. Visual sempre premium e sempre
  animado enquanto está na tela; um pulinho só não é animação. Ícones,
  botões, transições, números e letras vivos em todas as tarjas e
  eventos, não só nos graves.
- Demo do real antes de implementar visual novo; inventar nada. A tarja
  pronta não se troca nem se redesenha: melhora acabamento e animação
  sem mudar estrutura, conteúdo nem derrubar informação real. Escopo
  exato: "só o mapa" muda só o mapa.
- Olhar minuciosamente tudo em volta do que ele apontou antes de
  corrigir — foto, vídeo, código e repositório antes de perguntar.
  Causa raiz com evidência antes da correção, e corrigir a classe do
  erro com teste de regressão, não só o sintoma. Conferir os irmãos
  (categorias, overlay e L, TV e mobile) em toda correção.
- Nada pago: ferramentas e tiers gratuitos apenas; nunca vincular
  billing. Nunca expor tokens, chaves ou segredos em chat ou arquivos.
- Comunicação e textos dos apps em português (pt-BR).

## Tarjas e entradas

- Identidade: tarja vermelha de verdade, fundo preto OLED, logo oficial
  animado do Argos (olho dourado com radar), rodapé com relógio, ticker
  e site. Nunca substituir o logo por marca inventada.
- Fundo limpo sempre: nada pintado atrás das letras competindo com a
  leitura; gráfico de cotações em painel próprio, nunca atrás dos
  números. Letras entram dos lados ou de baixo para cima; a abertura é
  só a chamada (ALERTA SEVERO/EXTREMO primeiro, informação depois, aí a
  tarja oficial inteira). EXTREMO pode piscar e é bem mais forte que o
  severo.
- O efeito de entrada de cada evento é só na tarja, nada na tela da TV,
  centrado nela. Breaking News é intocado: entrada fiel à real do
  código, nunca banner genérico inventado.
- Ícone nunca atrás de número ou letras. Título longo encolhe antes de
  rolar; rolante é devagar, com pausas, e a lateral nunca usa "...".
- Mapa: base de satélite com pin dourado das cidades do aviso e eco de
  chuva translúcido só quando há chuva real; sem caixa cinza nem vazia.
  Pin e nome da cidade grandes e legíveis na TV (geometria 1024
  exibida em ~209 na coluna do L: texto do pin >=54), placas sem
  sobrepor; eco RainViewer em zoom nativo adaptativo (<=7), tile
  512 suavizado, nunca zoom 5 esticado em escopo pequeno.
  Mapa animado com frescor honesto: horário e idade rotulados, gate de
  frescor nunca afrouxado para caber, sem interpolar eco nem raio.
- Radar antigo fora do sistema inteiro (2026-12-22, ordem do Helber):
  nenhum app, worker, tool ou workflow volta a consultar ou desenhar
  esse produto. Eco de chuva observado só RainViewer. Todo mapa leva
  imagem de satélite com o infravermelho GOES por cima, pins grandes e
  legíveis, fonte e horário honestos rotulados na tela; sem dado real
  vigente, estado honesto de indisponível, nunca imagem inventada nem
  horário redatado.

## Fila, tempos e o que nunca pode falhar

- Fila única serial: tudo entra em L, um aviso espera o outro acabar,
  tempo cheio contado da exibição confirmada (cauda incluída), nada
  atropela, fura, se perde ou é recusado. Som e narração só na exibição
  confirmada.
- Severo/extremo oficial, qualquer fenômeno e UF, entra uma vez na
  fila: CAP nacional (IDAP) e INMET (Perigo = Severe, Grande Perigo
  = Extreme; onda de calor incluída, decisão dele 2026-12-22) em
  tarja inteira em L, todo o Brasil. Teto dele (2026-12-22 20:54):
  validade total maior que 6h nacional / 1h local NÃO entra —
  aparece muito alerta de 12h/24h. Calor só entra quando a janela
  do aviso couber no teto; o coletor INMET nem emite janela >6h.
  Perigo Potencial não entra.
- Cell broadcast/CAP severo e extremo sempre na tela, sem falhas: som
  imediato e fallback em overlay sem confirmação do L em ~1,5 s, mesmo
  com o botão do celular desligado. Captura desligada no celular nunca
  falha em silêncio: tem que deixar evidência no diagnóstico.
- Cell broadcast severo/extremo aparece UMA vez só, nunca repete
  (regressões 2026-12-19 e 2026-12-22): a captura entrega segmentos
  (nó da janela/campo da notificação) e só o segmento do aviso entra
  — a cortina inteira com notificações alheias nunca vira texto nem
  identidade. Dedupe por fingerprint exato (celular 6 h, Worker 24 h,
  TV exibido) mais contenção de core para variante truncada/com
  resíduo da mesma captura; localidade/instrução distintas quebram a
  contenção e entram.
- Estados de criticidade do CGE São Paulo no Argos (2026-12-22,
  ordem do Helber): observação/atenção/alerta/alerta máximo de
  alagamentos e deslizamentos por zona/marginal e subprefeitura,
  mais atenção para altas temperaturas, lidos do texto oficial dos
  boletins no Worker (`states`/`stateKey` em `/cge-bulletins`, sem
  API oficial de estados). Na TV só entra na fila serial em L quando
  o estado muda, nunca repete; tarja oficial inteira, lateral
  DETALHES com áreas e mapa satélite+IR, Camila narrando a cidade,
  15 s de boletim. Falha da fonte é status honesto, nunca estado
  inventado nem "sem risco" afirmado.
  Tarja CGE premium própria no core (1.0.253, foto 2026-12-23):
  tipo CGE em `TvBroadcastInfoView` + fachada `ArgosTarja.cge`,
  estados estruturados no fio (`cgeJson`, infoDetail agrupado
  preservado como reserva), placa CGE/SÃO PAULO, ícone pelo
  fenômeno/nível, aba com o estado, chips por nível sem "...";
  validade honesta (`validUntil` ausência — o CGE não publica
  expiração e o fim do slot nunca vira "válido até"); mapa
  satélite+IR de São Paulo sempre esperado com satélite ligado
  (reserva + poll + supplier que re-prepara se a busca falhou
  na fila), lateral nunca vazia. Lateral preta no começo do
  alerta nunca mais (foto 2026-12-24 19:17, CGE alagamentos:
  "Aguardando frame do radar…" e depois o mapa — em quase todos
  os alertas): o frame satélite+IR válido fica retido como
  last-good por escopo entre eventos (cancel não fecha frame
  bom; gate de frescor `validAt` intacto, cache vencido nunca
  exibido, meta honesta do frame que sai), há pré-carga
  periódica fora do alerta (10 min, tela ligada) e o
  placeholder do inset é premium animado (radar dourado vivo),
  nunca preto vazio — o frame novo substitui pelo poll tardio
  sem re-entrada e sem atrasar fila/ack/narração. Categoria nova do Argos sem
  adaptação no host nunca cai em reserva genérica silenciosa.
- Tempos firmados não se mexem sem ele pedir: Defesa Civil no máximo
  ~17 s; cell broadcast 20 s; Breaking M6+/sismo no Brasil/tsunami 20 s
  (32 s em par); regional 15 s; chuva 12 s; temperatura 15 s;
  tempestade/granizo 15 s; cotações 12 s; resumo 6 s por página;
  boletim/satélite 15 s; voz 12 s. Em L o tempo é o mesmo do overlay.

## Conteúdo e honestidade do dado

- Narração: Camila gera a frase inteira e fala a cidade (Defesa Civil:
  cidade e estado); Thiago nas frases fixas; Dora só reserva offline.
  Cotações: só os valores de Brent e dólar, sem percentuais, narrados.
- Narração por tipo (2026-12-22/23, ordem do Helber): seis chaves
  independentes, padrão ligadas, por cima da chave geral e da de
  replays — severo/extremo (Defesa Civil, cell broadcast e CGE),
  sismo (com o resumo sísmico diário), tsunami, temperatura (com a
  previsão), cotações e chuva/tempestades (com alarme da Liberdade e
  granizo). Desligar severo/extremo nunca silencia os outros tipos.
  As chaves vivem na Central de Áudio da TV e no painel do celular
  (allowlist do relay incluída); teste explícito de frase toca mesmo
  com o tipo desligado.
- Sismos sem enquadramento "perto de você"; piso de magnitude 0 no
  Brasil; magnitude em cada ponto do mapa mobile, no epicentro.
- Título do sismo com a cidade real (2026-12-24, foto do M2,7
  "SAO PAULO, Brasil" perto de Presidente Bernardes/Presidente
  Prudente — "São Paulo é relativo"): com o contexto USGS/GeoNames
  real, tarja e lateral dizem "perto de <cidade mais próxima>"
  (`Alert.displayTitle`), contexto tardio troca sem re-entrada nem
  som; sem contexto real, fica o título da fonte, cidade nunca
  inventada. Identidade/versão/dedupe seguem no título original.
- Ruptura de falha finita só quando o modelo USGS existe publicado;
  sem modelo, nunca fingir "como foi" — alcance sentido é estimativa de
  cenário rotulada, nunca ShakeMap oficial nem promessa de dano.
- Telegram: evento que nasceu M6+ mantém o layout bronze mesmo se for
  rebaixado depois; bandeira do país ao lado do lugar, sem bandeira
  inventada para evento no oceano. Vídeo M6+ só vai ao Telegram com a
  aprovação dele.
- Sensação térmica do clima mobile precisa e de outra fonte
  (fotos do Helber 2026-12-25: 27° sensação 30° de madrugada,
  35° sensação 40° a 33% de umidade — "Eu preciso de algo
  preciso. Qualquer coisa pega de outro lugar"): nunca o
  `apparent_temperature` do Open-Meteo, que soma termo de
  radiação solar e infla calor seco em cinco graus. A sensação
  exibida vem do `apparent_air_temperature` do MET Norway
  Locationforecast (grátis, sem chave, User-Agent identificado,
  atribuição no cartão), aplicado como delta sobre a temperatura
  exibida; sem MET ou em cache, índice de calor NWS (Rothfusz)
  no calor, wind chill Environment Canada no frio e a própria
  temperatura no meio (`PhoneClimateForecast.preciseFeels`).
  Vale no cartão, tela, widget e gráfico (`displayFeels`).
  Rodapé do cartão: fuso uma vez só. O mesmo padrão vale na
  tarja da TV: o Worker `/tv-weather` (`worker/tv-weather.mjs`)
  não usa o `apparent_temperature` do Open-Meteo nem o
  feels-like do Rainbow — delta do MET Norway sobre a
  temperatura exibida, reserva `preciseFeels` (foto
  2026-12-28: 31° sensação 37° a 48% e 3 km/h ao meio-dia;
  o certo é ~32–34°).
- Radar AI projeta ~2 h à frente com trajetória e ETA, com honestidade
  na incerteza. GPS opcional, sem rastreamento em segundo plano.
- Alarme de chuva mobile: distância do eco arredondada (sem decimal
  falso), intensidade/área rotuladas como estimativa, direção,
  velocidade e ETA só com movimento confiável; sem eco nunca vira
  confirmação de ausência de chuva ou de cobertura. Município manual
  ou última localização conhecida do GPS opcional, nunca tracking.
- Alarme de chuva da Liberdade no Argos TV (2026-12-21): mesmo
  modelo do mobile no `android-core/` (`RainAlarmModel`), ponto fixo
  da Liberdade, consulta ~5 min com tela ligada e modo de chuva
  ativo; qualificado + mudança material entra na fila serial em L
  pela tarja oficial de chuva inteira (12 s, fundo limpo, métricos
  distância/intensidade-área/chegada), mapa lateral do escopo São
  Paulo com pin da Liberdade e eco real, Camila narrando
  distância/intensidade/chegada; dedupe por episódio, sem eco/falha
  só status honesto. No fio categoria `rain` + campos `rainAlarm*`
  (host antigo degrada para a tarja de chuva).

## Publicação

- Autorização permanente dele: merge e publicação por conta própria com
  CI verde, avisando o resultado; nunca publicar com CI vermelho e
  nunca pedir autorização de novo para o que já está autorizado.
- Verificar no canal que o aparelho realmente lê antes de anunciar:
  TV em `monitorglobal.top` (`stable.json` e o APK respondendo, com
  SHA), mobile no canal stable (`mobile-update.json` e o APK stable;
  preview não é stable). O deploy do domínio roda sozinho após o
  release oficial da TV; confirmar que rodou.
- Mudança no `android-core/` atravessa para o Mosaico: depois do merge
  aqui, o pin de lá troca para o SHA do merge e revalida lá.
- A integração do GitHub não escreve nem dispara workflows: isso é pelo
  navegador logado. Log de CI se lê literal (método, assert, linha)
  antes de corrigir; relato parafraseado não é evidência. Os guards
  Python conferem literais do código: quando o comportamento muda por
  ordem dele, atualiza-se o literal com justificativa, sem enfraquecer
  nem remover assert.
- Flake conhecido do harness do mapa mobile (timeout com tiles
  carregando e `errors=[]`): rerun uma vez e acompanhar; vermelho real
  nunca mergeia.

## Painel Argos TV no celular (2026-12-22, ordem do Helber)

- Seção "Argos TV" no Argos do celular com todas as opções da TV
  (liga/desliga, narrações, sons, testes, replays): escopo `panel` no
  relay Worker (`worker/civil-phone-relay.mjs`), um pareamento por
  código de 8 dígitos gerado na TV, trava `panelRemote` padrão
  desligado. TV sincroniza o estado real completo; celular manda
  `{chave,valor}` validado por allowlist estrita no Worker (tipo,
  faixa, enum; nada de escrita livre em preferência). Comando sem
  confirmação da TV aparece pendente/falhou/expirado no celular,
  nunca fingindo aplicado. Ações que exigem a tela da TV (gerar
  código, desvincular receptor, telas de consulta, microfone)
  respondem `appliedOk=false` com honestidade.
- Alarme de chuva da Liberdade na TV tem liga/desliga próprio
  (`rainAlarmEnabled`, padrão ligado). Duração das tarjas no painel
  não muda o padrão de 20 s nem os tempos firmados por evento.
  nunca mergeia. Assercao sobre feature renderizada le um snapshot so,
  com a camera assentada: condicao que vale no meio da animacao e
  segunda leitura na recarga do tile e corrida, nao regressao.
- Teste de layout assentado entre modos renderiza baseline/FULL/SOFT
  com o mesmo instante de fixture: hora/data do corpo vem do
  `issuedAt` e virada de minuto entre renders muda pixel sem
  regressao visual.

## Vínculo único celular ↔ TV (2026-12-23, ordem do Helber)

- Um código só de 8 dígitos, gerado na TV (Início rápido → "Vincular
  celular · código único para tudo"), vincula os quatro escopos de uma
  vez: civil (alertas Severos/Extremos do celular), Modo Cinema,
  tarjas da TV e painel. Escopo `all` no relay
  (`tv/link-code` + `phone/link-pair` em
  `worker/civil-phone-relay.mjs`): um token, membro das quatro listas;
  no celular o token é gravado nos quatro lugares
  (`PhoneTvLink`), e qualquer tela de vínculo do celular aceita o
  código único. As travas de controle de cada escopo continuam
  separadas na TV — vincular não liga nenhuma.
- Compatibilidade: códigos e tokens antigos por escopo continuam
  valendo e isolados no seu escopo (app antigo e vínculo existente não
  quebram); código único só pareia na rota única e código antigo só na
  sua rota. Remover o vínculo apaga só os lugares com o mesmo token.
- Argos TV 1.0.266 TESTE Alberta na TV (2026-12-28): core `AlbertaTvTest` logica pura removivel (boca Camila/piscada/zona acima do mapa sem tampar), host do L no Mosaico desenha ela inteira; chave `argos_alberta_teste`. Oficial so apos veredito dele na TV.
