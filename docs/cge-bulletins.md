# Public CGE bulletins

The Worker reads the public official CGE news page at https://www.cgesp.org/v3/noticias.jsp (one request, 10-second timeout, response cached 120 seconds). It extracts numeric article IDs, titles, publication timestamps in Brasília UTC−03 and plain-text paragraphs. Only the newest weather/rain bulletin published within six hours is returned. The six-hour limit is the app's display policy, not an official forecast validity. Future timestamps, missing paragraphs and unrecognized/blocked pages are rejected; source failure is distinct from a successful empty recent-bulletin result.

The client refreshes every three minutes, expires records independently of source availability, replaces the previous bulletin and shows BOLETIM CGE / BOLETIM OFICIAL in the records list. Generic bulletins are categorized as civil/informative rather than storms; only actual storm records use the Tempestade category. Publication time is preserved. Complete source wording is available under Detalhes; a fixed official numeric URL links to the original. The municipal marker represents São Paulo and is not an exact rain location. Predictions in the text remain predictions. The record does not sound a siren, become a live event, or interrupt earthquake camera priority. It does not assert confirmed flooding or represent a 40199 SMS.

The fixture is a public CGE bulletin from 01/10/2026 at 11:49 BRT (ID 56051). Tests cover real markup, timezone, age, page errors, deduplication, latest-only selection, UI tags, full text, source link and mobile access.

## Estados de criticidade (2026-12-22, ordem do Helber)

A mesma resposta `/cge-bulletins` traz `states` e `stateKey`: os estados
oficiais do CGE — observação, atenção, alerta e alerta máximo para
alagamentos e deslizamentos (zonas Centro/Norte/Leste/Sul/Oeste/Sudeste
e marginais Tietê/Pinheiros em lista; alerta de transbordamento por
subprefeitura), mais atenção para altas temperaturas na cidade toda.
Não há API oficial de estados: a fonte é o texto dos boletins na página
de notícias, lido conservadoramente (só seção oficial reconhecida;
boletim mais novo manda por área+tipo; término volta para observação;
menção corrida não vira estado; área sem menção não é inventada).

No Argos TV, o monitor consulta a cada ~3 minutos com a tela ligada e
só entra na fila serial em L quando o `stateKey` muda (nunca repete o
mesmo estado): tarja oficial inteira sem redesenhar, lateral DETALHES
com as áreas por estado e o mapa satélite+infravermelho de São Paulo,
Camila narrando a cidade, 15 s (tempo de boletim). Falha da fonte só
deixa status honesto; nenhum estado é afirmado sem o boletim.
