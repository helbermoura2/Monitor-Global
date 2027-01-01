package top.monitorglobal.tv;
import java.util.Locale;
/**
 * Fase 1 do Argos no Mosaico: campos opcionais do SHOW_EVENT que a tarja
 * oficial desenha (fase1-protocolo.md do estudo), preenchidos a partir dos
 * objetos reais no ponto de exibicao (Banner) e sempre enviados pelo
 * MosaicoSinkClient. Mosaico antigo (beta88) ignora campo extra; tarja
 * oficial sem um campo desenha com o que houver.
 *
 * Ausencia e ausencia: string vazia, double NaN, epoch 0, minutos -1,
 * boolean false. Nada de zero inventado para a tarja desenhar como dado
 * real. sanitized() aplica tipos/faixas antes do empacotamento; campo
 * fora da faixa vira ausencia, nunca derruba o evento.
 *
 * Coordenadas (originLatitude/originLongitude): o protocolo original
 * adiou para a fase do mapa, mas a tarja/mapa futuro usa epicentro/ponto;
 * entram ja, opcionais e saneadas em par (invalida uma, somem as duas),
 * so onde o objeto real tem coordenada (sismo, chuva da Liberdade,
 * storm). Defesa Civil nao tem coordenada no Notice: vai NaN, sem
 * inventar coordenada de Sao Paulo.
 *
 * Fase 3 rodada 1 (mapa oficial na coluna do L): mapJson (linhas costeiras
 * do tsunami, mesmo teto de 16000 do AlertCodec), o companion completo
 * para a pagina dele do mapa (lat/lon em par, magnitude, profundidade,
 * mapJson) e a identidade do evento (provider/catalog/officialEventId/
 * aliases, idem companion) para o ShakeMap oficial resolver o id USGS sem
 * adivinhar entre provedores (ShakeMapGrid.eventId). Tudo opcional e
 * saneado; ausencia continua ausencia.
 *
 * Fase 3 rodada 2: meta do frame real (radar civil / inset storm) no
 * SHOW_EVENT -- framePresent/frameAtEpochMs/frameSource (whitelist
 * RADAR|RAINVIEWER|STORM|NASA|REALEARTH)/frameScopeName/
 * frameScopeWest/South/East/North/frameCredit/framePartialCoverage.
 * A imagem vai depois no EVENT_FRAME (so com CAP_RADAR_FRAME); a meta
 * reserva o inset. Sem frame real (civil demo/replay/phone):
 * framePresent=false e o resto ausencia, sem inventar. Meta invalida
 * em qualquer campo vira ausencia inteira, nunca derruba o evento.
 * Chuva: o frame vem do supplier vivo e pode chegar depois do
 * SHOW_EVENT; frameExpected=true (so com supplier real ligado, nunca
 * demo) reserva o inset com o texto de reserva do core e o
 * EVENT_FRAME tardio carrega a meta honesta (fonte/asOf/scope) do
 * frame que de fato chegou. frameExpected nao e meta: sem frame
 * real, framePresent continua false.
 *
 * Cotacao no L (estilo CNN Money): marketLabels/marketValues/
 * marketChanges/marketSeries sao arrays paralelos (mesmo tamanho,
 * teto 6) so com cotacao real que o Argos ja tem hoje -- dolar
 * USD/BRL e Brent, nenhum indice inventado. marketSeries[i] e a
 * serie real de closes separada por virgula (teto 48 pontos
 * finitos) ou vazia quando a fonte nao entregou serie.
 * marketAsOf/marketSource assinam o painel. A tarja inferior do
 * redirect e so "COTAÇÕES"; os valores moram na lateral.
 * Temperatura: campos weather* espelham o Summary real do boletim
 * horario (a tarja de tempo do core desenha deles); ausencia e
 * string vazia/epoch 0, como o resto.
 *
 * Ticker inteiro no L (varredura dos irmaos): a chuva leva o
 * weather* do mesmo cartao (ja viajava, o host descartava) e o
 * rainBriefing (analise IA do cache "rain", teto 800 como o
 * weatherBriefing); o frame leva frameMotion* (movimento das
 * nuvens do ticker de satelite); o mercado leva marketContext
 * (segmento de sessao do ticker normal); o sismo leva alertId/
 * originTime e a pagina do companion inteira (tempos, pais,
 * area, resumo, revisao, magnitude anterior e resumos), que a
 * tarja pareada desenha e antes so iam titulo/detalhe/fonte.
 * Tudo opcional, saneado, ausencia = ausencia, VERSION 1.
 */
final class MosaicoEventDetails {
 // Comuns.
 boolean demo,replay,fromPhone;
 String ticker="",source="";
 long issuedAtEpochMs,eventTimeEpochMs;
 // Sismo/tsunami/regional/Brasil.
 String kind="",state="",revision="",countryCode="",targetArea="",tsunamiSummary="";
 String companionKind="",companionState="",companionTitle="",companionDetail="",companionSource="";
 // Identidade/origem reais do Alert (ShakeMap resolve o id
 // USGS:..., o mapa demo de tsunami e o tempo de origem) e a
 // pagina do companion inteira, como a tarja pareada desenha.
 String alertId="",companionId="";
 long originTimeEpochMs,companionIssuedAtEpochMs;
 long companionEventTimeEpochMs,companionOriginTimeEpochMs;
 String companionCountryCode="",companionTargetArea="";
 String companionTsunamiSummary="",companionRevision="";
 double companionPreviousMagnitude=Double.NaN;
 String companionPopulationSummary="",companionNearbySummary="";
 String companionFeltSummary="";
 // Fase 3: mapa oficial (coluna do L) + identidade p/ ShakeMap.
 String mapJson="",provider="",catalog="",officialEventId="";
 java.util.List<String> aliases=new java.util.ArrayList<>();
 double companionOriginLatitude=Double.NaN,companionOriginLongitude=Double.NaN;
 double companionMagnitude=Double.NaN,companionDepthKm=Double.NaN;
 String companionMapJson="",companionProvider="",companionCatalog="",companionOfficialEventId="";
 java.util.List<String> companionAliases=new java.util.ArrayList<>();
 double magnitude=Double.NaN,previousMagnitude=Double.NaN,depthKm=Double.NaN;
 double originLatitude=Double.NaN,originLongitude=Double.NaN;
 // MMI estimado no epicentro (modelo Gen2 do core,
 // SeismicInsetModel.estimatedMmi(mag,depth,0)): estimativa
 // rotulada, nunca ShakeMap medido. NaN = ausencia (sismo
 // invalido ou estimativa abaixo de I).
 double seismicMmi=Double.NaN;
 // Resumos reais do rodape sismico (populacao exposta, cidades
 // de referencia, relatos): o ticker da tarja no L mostra os
 // mesmos fatos do overlay, sem resumir nem inventar.
 String populationSummary="",nearbySummary="",feltSummary="";
 // Defesa Civil. municipalities: lista completa de municipios do
 // CAP (a area corta com +N); safetyInstructions: instruction do
 // CAP. Conteudo da lateral do L, nao repete a tarja.
 String issuer="",message="",area="",safetyInstructions="";
 // Cell broadcast: aparelho que capturou (sender do relay); vazio no CAP.
 String civilSender="";
 java.util.List<String> municipalities=new java.util.ArrayList<>();
 long civilExpiresEpochMs;
 // Chuva forte.
 String rainState="",rainLevel="",stopText="",rainTitle="",rainDurationText="";
 long rainAtEpochMs,rainExpiresEpochMs;boolean rainLiquid;
 double rainRateMmH=Double.NaN,rainAmountMm=Double.NaN,rainForecastRateMmH=Double.NaN;
 int rainArrivalMinutes=-1,rainEndMinutes=-1,rainDurationMinutes=-1;
 // Alarme de chuva da Liberdade (eco de radar): fatos estruturados
 // para a tarja do core no host; ausencia = sem alarme, nunca zero
 // inventado. Categoria segue "rain" (host antigo degrada limpo).
 boolean rainAlarm,rainAlarmRainNow,rainAlarmPartial;
 double rainAlarmDistanceKm=Double.NaN,rainAlarmSpeedKmh=Double.NaN;
 double rainAlarmPeakRateMmH=Double.NaN;
 int rainAlarmIntensityScore=-1,rainAlarmAreaScore=-1,rainAlarmEtaMinutes=-1;
 String rainAlarmDirection="",rainAlarmMotionDirection="";
 long rainAlarmFrameAtEpochMs;
 // Storm (nucleo observado / granizo / potencial / observacao): campos
 // estruturados que a tarja do core desenha, sem parsear texto composto.
 String stormMode="",stormTitle="",stormStateUf="",stormStation="",stormModels="";
 String stormSeverePotential="",stormPlace="",stormMovement="",stormRadarSource="";
 double stormPeakDbz=Double.NaN;
 long stormPreviousAtEpochMs,stormStartEpochMs,stormEndEpochMs;
 int stormCount=-1;
 boolean stormLightning,stormHailSignal,stormRadarPresent;
 // Cotacao no L: arrays paralelos, so cotacao real (dolar/Brent).
 java.util.List<String> marketLabels=new java.util.ArrayList<>();
 java.util.List<String> marketValues=new java.util.ArrayList<>();
 java.util.List<String> marketChanges=new java.util.ArrayList<>();
 java.util.List<String> marketSeries=new java.util.ArrayList<>();
 long marketAsOfEpochMs;
 String marketSource="";
 // Segmento de sessao do ticker normal de mercado (contexto
 // USD/BRL + base das sessoes), rolado no ticker do L.
 String marketContext="";
 // Boletim de temperatura (Summary real do modelo horario).
 String weatherTemperature="",weatherCondition="",weatherHumidity="";
 String weatherWind="",weatherTiming="",weatherTemperatureValue="";
 String weatherFeelsValue="",weatherHumidityValue="",weatherWindValue="";
 String weatherGustValue="",weatherWindDirection="",weatherConditionKey="";
 long weatherExpiresEpochMs,weatherGeneratedAtEpochMs,weatherReferenceAtEpochMs;
 boolean weatherStormForecast;
 // Ticker inteiro da tarja pronta de temperatura: briefing IA,
 // outlook e tendencia reais do Argos (o host nao tem o cache).
 String weatherBriefing="",weatherOutlook="",weatherTrend="";
 // Analise IA da chuva (cache "rain"): o ticker da chuva no L
 // desenha temperatura/sensacao do weather* + esta analise,
 // igual ao overlay; sem ela o host lia cache local vazio.
 String rainBriefing="";
 // Fase 3 rodada 2: meta do frame real (imagem vai no EVENT_FRAME).
 // frameExpected: chuva com supplier vivo, frame ainda a caminho.
 boolean framePresent,framePartialCoverage,frameExpected;
 long frameAtEpochMs;
 String frameSource="",frameScopeName="",frameCredit="";
 double frameScopeWest=Double.NaN,frameScopeSouth=Double.NaN;
 double frameScopeEast=Double.NaN,frameScopeNorth=Double.NaN;
 // Movimento das nuvens do frame de satelite (segmento do
 // ticker de chuva/temperatura no overlay).
 String frameMotionText="";
 long frameMotionNewerAtEpochMs,frameMotionOlderAtEpochMs;
 // Mapa animado (item 3): base satelite do composto atravessa o
 // fio (satelliteBase/satelliteAt) e a meta de sequencia do
 // EVENT_FRAME repetido (frameIndex/frameCount/sequenceId).
 // Ausencia honesta: satelliteBase=false/satelliteAt=0 e
 // frameCount=0/frameIndex=-1/sequenceId="" (frame unico).
 boolean satelliteBase;
 long satelliteAt;
 int frameIndex=-1,frameCount;
 String sequenceId="";
 // Tudo em L (2026-12-18): resumo diario/previsao/voz/satelite/
 // cotacao pendente tambem redirecionam com a tarja pronta inteira.
 // Resumo: lista de sismos em JSON do AlertCodec (maximo 5, o
 // mesmo formato do SummaryRecord), dia, completude e totais em
 // JSON do DailySeismicTotals. O host monta a NewsBannerView de
 // resumo do core a partir disso; sem estes campos ele nao tem
 // como desenhar a tarja de resumo (sinalizado no relatorio).
 String summaryDay="",summaryAlertsJson="",summaryTotalsJson="";
 boolean summaryComplete;
 // Info generica (previsao do dia/voz/satelite/cotacao pendente):
 // kind estavel + titulo/detalhe reais da tarja pronta.
 String infoKind="",infoTitle="",infoDetail="";
 // Previsao premium estruturada (JSON teto 4000): hora a hora +
 // proximos dias reais Open-Meteo pra tarja/lateral do host.
 String forecastJson="";
 // CGE premium estruturado (JSON teto 4000): estados de
 // criticidade kind/area/level/since + titulo/consultedAt.
 // infoDetail agrupado continua viajando (reserva/host antigo).
 // Validade: CGE nao publica expiracao -- validUntil fica 0
 // (ausencia), nunca o fim do slot de exibicao.
 String cgeJson="";
 // Validade da categoria para a lateral DETALHES (epoch ms; 0 =
 // ausencia): civilExpires/rainExpires/weatherExpires/stormEnd/
 // marketAsOf ja viajam nos campos proprios; este e o generico
 // para as categorias antes overlay (storm/resumo/info).
 long validUntilEpochMs;

 /** Copia saneada para o Bundle; o original nao e alterado. */
 MosaicoEventDetails sanitized(){
  MosaicoEventDetails out=new MosaicoEventDetails();
  out.demo=demo;out.replay=replay;out.fromPhone=fromPhone;
  out.ticker=str(ticker);out.source=str(source);
  out.issuedAtEpochMs=epoch(issuedAtEpochMs);
  out.eventTimeEpochMs=epoch(eventTimeEpochMs);
  out.kind=kind(kind);out.state=token(state);out.revision=str(revision);
  out.countryCode=country(countryCode);out.targetArea=str(targetArea);
  out.tsunamiSummary=str(tsunamiSummary);
  out.companionKind=kind(companionKind);out.companionState=token(companionState);
  out.companionTitle=str(companionTitle);out.companionDetail=str(companionDetail);
  out.companionSource=str(companionSource);
  out.alertId=text(alertId,128);out.companionId=text(companionId,128);
  out.originTimeEpochMs=epoch(originTimeEpochMs);
  out.companionIssuedAtEpochMs=epoch(companionIssuedAtEpochMs);
  out.companionEventTimeEpochMs=epoch(companionEventTimeEpochMs);
  out.companionOriginTimeEpochMs=epoch(companionOriginTimeEpochMs);
  out.companionCountryCode=country(companionCountryCode);
  out.companionTargetArea=str(companionTargetArea);
  out.companionTsunamiSummary=str(companionTsunamiSummary);
  out.companionRevision=str(companionRevision);
  out.companionPreviousMagnitude=range(companionPreviousMagnitude,-2,12);
  out.companionPopulationSummary=text(companionPopulationSummary,320);
  out.companionNearbySummary=text(companionNearbySummary,320);
  out.companionFeltSummary=text(companionFeltSummary,320);
  out.magnitude=range(magnitude,-2,12);
  out.previousMagnitude=range(previousMagnitude,-2,12);
  out.depthKm=range(depthKm,-10,800);
  // MMI estimado: faixa da escala (0..12); 0/abaixo de I e
  // ausencia, nao um zero para desenhar como dado.
  out.seismicMmi=Double.isFinite(seismicMmi)&&seismicMmi>0&&seismicMmi<=12
   ?seismicMmi:Double.NaN;
  out.populationSummary=text(populationSummary,320);
  out.nearbySummary=text(nearbySummary,320);
  out.feltSummary=text(feltSummary,320);
  if(Double.isFinite(originLatitude)&&Double.isFinite(originLongitude)
   &&Math.abs(originLatitude)<=90&&Math.abs(originLongitude)<=180){
   out.originLatitude=originLatitude;out.originLongitude=originLongitude;
  }
  out.mapJson=mapJson(mapJson);
  out.provider=identity(provider);out.catalog=identity(catalog);
  out.officialEventId=identity(officialEventId);out.aliases=aliases(aliases);
  if(Double.isFinite(companionOriginLatitude)&&Double.isFinite(companionOriginLongitude)
   &&Math.abs(companionOriginLatitude)<=90&&Math.abs(companionOriginLongitude)<=180){
   out.companionOriginLatitude=companionOriginLatitude;
   out.companionOriginLongitude=companionOriginLongitude;
  }
  out.companionMagnitude=range(companionMagnitude,-2,12);
  out.companionDepthKm=range(companionDepthKm,-10,800);
  out.companionMapJson=mapJson(companionMapJson);
  out.companionProvider=identity(companionProvider);
  out.companionCatalog=identity(companionCatalog);
  out.companionOfficialEventId=identity(companionOfficialEventId);
  out.companionAliases=aliases(companionAliases);
  out.issuer=str(issuer);out.message=str(message);out.area=str(area);
  out.municipalities=municipalities(municipalities);
  out.safetyInstructions=text(safetyInstructions,600);
  out.civilSender=text(civilSender,80);
  out.civilExpiresEpochMs=epoch(civilExpiresEpochMs);
  out.rainState=str(rainState);out.rainLevel=str(rainLevel);out.stopText=str(stopText);
  out.rainRateMmH=range(rainRateMmH,0,1000);
  out.rainAmountMm=range(rainAmountMm,0,1000);
  out.rainForecastRateMmH=range(rainForecastRateMmH,0,1000);
  out.rainArrivalMinutes=minutes(rainArrivalMinutes);
  out.rainEndMinutes=minutes(rainEndMinutes);
  out.rainDurationMinutes=minutes(rainDurationMinutes);
  out.rainTitle=str(rainTitle);out.rainDurationText=str(rainDurationText);
  out.rainAtEpochMs=epoch(rainAtEpochMs);
  out.rainExpiresEpochMs=epoch(rainExpiresEpochMs);out.rainLiquid=rainLiquid;
  if(rainAlarm&&rainAlarmIntensityScore>=1&&rainAlarmIntensityScore<=10
     &&rainAlarmAreaScore>=0&&rainAlarmAreaScore<=10
     &&epoch(rainAlarmFrameAtEpochMs)>0){
   out.rainAlarm=true;out.rainAlarmRainNow=rainAlarmRainNow;
   out.rainAlarmPartial=rainAlarmPartial;
   out.rainAlarmDistanceKm=range(rainAlarmDistanceKm,0,60);
   out.rainAlarmSpeedKmh=range(rainAlarmSpeedKmh,0,120);
   out.rainAlarmPeakRateMmH=range(rainAlarmPeakRateMmH,0,1000);
   out.rainAlarmIntensityScore=rainAlarmIntensityScore;
   out.rainAlarmAreaScore=rainAlarmAreaScore;
   out.rainAlarmEtaMinutes=minutes(rainAlarmEtaMinutes);
   out.rainAlarmDirection=text(rainAlarmDirection,24);
   out.rainAlarmMotionDirection=text(rainAlarmMotionDirection,24);
   out.rainAlarmFrameAtEpochMs=epoch(rainAlarmFrameAtEpochMs);
  }
  out.stormMode="observed".equals(stormMode)||"forecast".equals(stormMode)
   ||"observation".equals(stormMode)?stormMode:"";
  // Defesa em profundidade (2026-12-31): produtor antigo (TV <=1.0.271,
  // celular antigo ou fila persistida) ainda gera "POTENCIAL SEVERO"
  // de modelo. Modelo nunca e severo: o rotulo rebaixa aqui, na
  // ultima porta antes do host Mosaico, mesmo vindo pronto de fora.
  // Alerta oficial Defesa Civil/CAP (message do Notice, sem
  // stormMode) nao muda uma letra; nucleo observado tambem nao --
  // so o rotulo de modelo grudado nele (stormSeverePotential e o
  // prefixo do ticker) rebaixa, o texto do nucleo fica intacto.
  boolean officialCivil=!str(message).isEmpty()&&out.stormMode.isEmpty();
  if(!officialCivil){
   out.stormTitle=downgradeModelSevere(str(stormTitle));
   out.stormSeverePotential=downgradeModelSevere(str(stormSeverePotential));
   boolean modelTicker="forecast".equals(out.stormMode)
    ||"observation".equals(out.stormMode)
    ||"observed".equals(out.stormMode)
    ||containsModelSevere(str(stormTitle))
    ||containsModelSevere(str(stormSeverePotential))
    ||str(ticker).contains("Previsão Open-Meteo")
    ||str(ticker).contains("ponto do modelo");
   if(modelTicker)out.ticker=downgradeModelSevere(out.ticker);
  }else{
   out.stormTitle=str(stormTitle);
   out.stormSeverePotential=str(stormSeverePotential);
  }
  out.stormStateUf=str(stormStateUf);
  out.stormStation=str(stormStation);out.stormModels=str(stormModels);
  out.stormPlace=str(stormPlace);
  out.stormMovement=str(stormMovement);out.stormRadarSource=str(stormRadarSource);
  out.stormPeakDbz=range(stormPeakDbz,0,100);
  out.stormPreviousAtEpochMs=epoch(stormPreviousAtEpochMs);
  out.stormStartEpochMs=epoch(stormStartEpochMs);
  out.stormEndEpochMs=epoch(stormEndEpochMs);
  out.stormCount=stormCount>=0&&stormCount<=100000?stormCount:-1;
  out.stormLightning=stormLightning;out.stormHailSignal=stormHailSignal;
  out.stormRadarPresent=stormRadarPresent;
  // Mercado: arrays paralelos saneados juntos (linha sem rotulo ou
  // sem valor cai inteira; tetos do contrato; serie so pontos
  // finitos, teto 48; variacao fora do formato vira ausencia).
  sanitizeMarket(out);
  out.marketAsOfEpochMs=out.marketLabels.isEmpty()?0:epoch(marketAsOfEpochMs);
  out.marketSource=out.marketLabels.isEmpty()?"":text(marketSource,48);
  out.marketContext=out.marketLabels.isEmpty()?"":text(marketContext,320);
  out.weatherTemperature=text(weatherTemperature,80);
  out.weatherCondition=text(weatherCondition,80);
  out.weatherHumidity=text(weatherHumidity,80);
  out.weatherWind=text(weatherWind,80);
  out.weatherTiming=text(weatherTiming,80);
  out.weatherTemperatureValue=text(weatherTemperatureValue,24);
  out.weatherFeelsValue=text(weatherFeelsValue,24);
  out.weatherHumidityValue=text(weatherHumidityValue,24);
  out.weatherWindValue=text(weatherWindValue,24);
  out.weatherGustValue=text(weatherGustValue,24);
  out.weatherWindDirection=text(weatherWindDirection,24);
  out.weatherConditionKey=token(weatherConditionKey);
  out.weatherExpiresEpochMs=epoch(weatherExpiresEpochMs);
  out.weatherGeneratedAtEpochMs=epoch(weatherGeneratedAtEpochMs);
  out.weatherReferenceAtEpochMs=epoch(weatherReferenceAtEpochMs);
  out.weatherStormForecast=weatherStormForecast;
  out.weatherBriefing=text(weatherBriefing,800);
  out.weatherOutlook=text(weatherOutlook,800);
  out.weatherTrend=text(weatherTrend,160);
  out.rainBriefing=text(rainBriefing,800);
  // Frame: tudo ou nada. Fonte fora da whitelist, epoch implausivel ou
  // scope invalido apaga a meta inteira (placeholder sem fato real nao
  // reserva inset); nome/credito sao texto curto sem controle.
  if(framePresent&&frameSource(frameSource)!=null&&epoch(frameAtEpochMs)>0
   &&validScope(frameScopeWest,frameScopeSouth,frameScopeEast,frameScopeNorth)){
   out.framePresent=true;
   out.frameAtEpochMs=frameAtEpochMs;
   out.frameSource=frameSource;
   out.frameScopeName=text(frameScopeName,64);
   out.frameScopeWest=frameScopeWest;out.frameScopeSouth=frameScopeSouth;
   out.frameScopeEast=frameScopeEast;out.frameScopeNorth=frameScopeNorth;
   out.frameCredit=text(frameCredit,160);
   out.framePartialCoverage=framePartialCoverage;
   // Base satelite: tudo ou nada com a meta do frame. satelliteAt
   // implausivel apaga a base (host nao rotula SATELITE + RADAR
   // sem horario real da base).
   if(satelliteBase&&epoch(satelliteAt)>0){
    out.satelliteBase=true;out.satelliteAt=satelliteAt;
   }
   // Sequencia: tudo ou nada (count 2..6, index na faixa, id
   // token). Meta parcial vira frame unico, nunca sequencia torta.
   if(MapSequencePlan.sequenceMetaValid(sequenceId,frameIndex,frameCount)){
    out.sequenceId=sequenceId;out.frameIndex=frameIndex;
    out.frameCount=frameCount;
   }
   // Movimento: tudo ou nada (texto + quadros ordenados).
   if(epoch(frameMotionOlderAtEpochMs)>0
    &&frameMotionNewerAtEpochMs>frameMotionOlderAtEpochMs
    &&epoch(frameMotionNewerAtEpochMs)>0
    &&!text(frameMotionText,240).isEmpty()){
    out.frameMotionText=text(frameMotionText,240);
    out.frameMotionNewerAtEpochMs=frameMotionNewerAtEpochMs;
    out.frameMotionOlderAtEpochMs=frameMotionOlderAtEpochMs;
   }
  }
  out.frameExpected=frameExpected;
  out.summaryDay=text(summaryDay,16);
  out.summaryComplete=summaryComplete;
  out.summaryAlertsJson=summaryJson(summaryAlertsJson,24000);
  out.summaryTotalsJson=summaryJson(summaryTotalsJson,2000);
  out.infoKind=token(infoKind);
  out.infoTitle=text(infoTitle,240);
  out.infoDetail=textLines(infoDetail,1200);
  // Info generica de tempestade vinda de produtor antigo: mesmo
  // rebaixamento do rotulo de modelo (oficial civil nao passa aqui,
  // infoKind dele e vazio).
  if(out.infoKind.contains("storm")||out.infoKind.contains("potential")){
   out.infoTitle=downgradeModelSevere(out.infoTitle);
   out.infoDetail=downgradeModelSevere(out.infoDetail);
   out.ticker=downgradeModelSevere(out.ticker);
  }
  out.forecastJson=summaryJson(forecastJson,4000);
  out.cgeJson=summaryJson(cgeJson,4000);
  out.validUntilEpochMs=epoch(validUntilEpochMs);
  return out;
 }
 private static String str(String value){return value==null?"":value;}
 /** Rotulo antigo de modelo rebaixado; resto do texto intacto. */
 private static String downgradeModelSevere(String value){
  // Ingrediente de modelo (2026-12-31, Helber): sem bairro e com o
  // nome do que de fato e, mesmo vindo de produtor antigo.
  return value.replaceAll("(?i)potencial severo",
    "AMBIENTE FAVORÁVEL A TEMPESTADE FORTE · CAPITAL · INGREDIENTE DE MODELO")
   .replace("AMBIENTE FAVORÁVEL A TEMPESTADE FORTE · Liberdade",
    "AMBIENTE FAVORÁVEL A TEMPESTADE FORTE · CAPITAL · INGREDIENTE DE MODELO")
   .replace("INGREDIENTE DE MODELO · Liberdade ·",
    "INGREDIENTE DE MODELO ·")
   .replace("Liberdade · São Paulo – SP · ponto do modelo",
    "São Paulo, capital · ponto do modelo")
   .replace("· Liberdade · São Paulo – SP","· São Paulo, capital");
 }
 private static boolean containsModelSevere(String value){
  return value.toLowerCase(Locale.ROOT).contains("potencial severo");
 }
 /** JSON do resumo: array/objeto dentro do teto, senao ausencia. */
 private static String summaryJson(String value,int max){
  if(value==null)return "";
  String trimmed=value.trim();
  return trimmed.length()<=max
   &&(trimmed.startsWith("[")&&trimmed.endsWith("]")
    ||trimmed.startsWith("{")&&trimmed.endsWith("}"))?trimmed:"";
 }
 private static String kind(String value){
  return "earthquake".equals(value)||"tsunami".equals(value)?value:"";
 }
 /** Estado de tsunami (warning/watch/advisory/ended/noThreat/...): token curto. */
 private static String token(String value){
  if(value==null)return "";
  String trimmed=value.trim();
  return trimmed.matches("[A-Za-z]{1,32}")?trimmed:"";
 }
 private static String country(String value){
  if(value==null)return "";
  String trimmed=value.trim().toUpperCase(Locale.ROOT);
  return trimmed.matches("[A-Z]{2,3}")?trimmed:"";
 }
 private static double range(double value,double min,double max){
  return Double.isFinite(value)&&value>=min&&value<=max?value:Double.NaN;
 }
 /** Token de identidade (provider/catalog/officialEventId): curto, sem
  * espaco nem caractere de controle; fora disso vira ausencia. */
 private static String identity(String value){
  if(value==null)return "";
  String trimmed=value.trim();
  return trimmed.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,63}")?trimmed:"";
 }
 /** Aliases PROVIDER:id, no maximo 12 (mesmo teto do AlertCodec), cada um
  * token curto; invalido cai fora sem derrubar os demais. */
 private static java.util.List<String> aliases(java.util.List<String> values){
  java.util.List<String> out=new java.util.ArrayList<>();
  if(values==null)return out;
  for(String value:values){
   if(out.size()>=12)break;
   if(value==null)continue;
   String trimmed=value.trim();
   if(trimmed.matches("[A-Za-z0-9][A-Za-z0-9:._-]{0,199}"))out.add(trimmed);
  }
  return out;
 }
 /** mapJson do tsunami: objeto JSON dentro do teto do AlertCodec (16000).
  * Nao parseia aqui (quem desenha parseia e degrada p/ parcial); so barra
  * tamanho absurdo e o que nem objeto e. */
 private static String mapJson(String value){
  if(value==null)return "";
  String trimmed=value.trim();
  return trimmed.length()<=16000&&trimmed.startsWith("{")&&trimmed.endsWith("}")
   ?trimmed:"";
 }
 private static int minutes(int value){return value>=0&&value<=1440?value:-1;}
 /** Fonte do frame: whitelist exata do contrato; fora dela, ausencia. */
 private static String frameSource(String value){
  return "RADAR".equals(value)||"RAINVIEWER".equals(value)
   ||"STORM".equals(value)||"NASA".equals(value)||"REALEARTH".equals(value)
   ?value:null;
 }
 /** Scope geografico plausivel: finito, ordenado e dentro do globo. */
 private static boolean validScope(double west,double south,double east,double north){
  return Double.isFinite(west)&&Double.isFinite(south)
   &&Double.isFinite(east)&&Double.isFinite(north)
   &&west>=-180&&east<=180&&west<east
   &&south>=-90&&north<=90&&south<north;
 }
 /**
  * Municipios do CAP: no maximo 40 nomes curtos sem controle,
  * deduplicados na ordem recebida (mesmo teto do receptor).
  */
 private static java.util.List<String> municipalities(
    java.util.List<String> values){
  java.util.List<String> out=new java.util.ArrayList<>();
  if(values==null)return out;
  for(String value:values){
   if(out.size()>=40)break;
   String name=text(value,80);
   if(name.length()>=2&&!out.contains(name))out.add(name);
  }
  return out;
 }
 /** Texto curto de exibicao: sem controle, com teto; vazio e ausencia. */
 private static String text(String value,int max){
  if(value==null)return "";
  String cleaned=value.replaceAll("\\p{Cntrl}"," ").trim();
  return cleaned.length()<=max?cleaned:cleaned.substring(0,max).trim();
 }
 /** Como text(), mas preserva quebras de linha: a lateral DETALHES
  *  da previsão é hora a hora em linhas; achatar no fio fazia o
  *  host desenhar um blocão que invadia o relógio (foto
  *  2026-12-22 23:46). Outros controles continuam fora. */
 private static String textLines(String value,int max){
  if(value==null)return "";
  String cleaned=value.replaceAll("[\\p{Cntrl}&&[^\\n]]"," ")
   .replaceAll("[ \\t]+\\n","\\n").replaceAll("\\n[ \\t]+","\\n")
   .replaceAll("\\n{3,}","\\n\\n").trim();
  return cleaned.length()<=max?cleaned:cleaned.substring(0,max).trim();
 }

 /**
  * Saneia os arrays paralelos de mercado para o contrato do fio:
  * mesmo tamanho, teto 6 linhas, rotulo/valor <=24, variacao <=16
  * no formato com sinal/% (ou vazia), serie <=48 pontos finitos
  * separados por virgula (ou vazia). Linha invalida cai inteira,
  * nunca desalinha os arrays.
  */
 private void sanitizeMarket(MosaicoEventDetails out){
  int rows=Math.min(6,Math.min(marketLabels==null?0:marketLabels.size(),
   Math.min(marketValues==null?0:marketValues.size(),
    Math.min(marketChanges==null?0:marketChanges.size(),
     marketSeries==null?0:marketSeries.size()))));
  for(int i=0;i<rows;i++){
   String label=text(marketLabels.get(i),24);
   String value=text(marketValues.get(i),24);
   if(label.isEmpty()||value.isEmpty())continue;
   out.marketLabels.add(label);
   out.marketValues.add(value);
   out.marketChanges.add(marketChange(marketChanges.get(i)));
   out.marketSeries.add(marketSeriesText(marketSeries.get(i)));
  }
 }
 /** Variacao formatada com sinal e %; fora disso, ausencia. */
 private static String marketChange(String value){
  if(value==null)return "";
  String trimmed=value.trim();
  return trimmed.length()<=16
   &&trimmed.matches("[+-]?[0-9]+([.,][0-9]+)?%")?trimmed:"";
 }
 /** Serie real: so pontos finitos, teto 48 com amostragem uniforme
  *  preservando o ultimo; menos de 2 pontos vira vazio (sem grafico
  *  inventado a partir de um ponto so). */
 private static String marketSeriesText(String value){
  if(value==null||value.trim().isEmpty())return "";
  java.util.List<Double> points=new java.util.ArrayList<>();
  for(String token:value.split(",")){
   try{
    double point=Double.parseDouble(token.trim());
    if(Double.isFinite(point))points.add(point);
   }catch(NumberFormatException ignored){ /* token lixo nao vira ponto */ }
  }
  if(points.size()<2)return "";
  StringBuilder out=new StringBuilder();
  int count=Math.min(48,points.size());
  for(int i=0;i<count;i++){
   double point=points.size()<=48?points.get(i)
    :points.get((int)Math.round(i*(points.size()-1)/47.0));
   if(i>0)out.append(',');
   out.append(String.format(Locale.ROOT,"%.4f",point));
  }
  return out.toString();
 }
 /** Serie de closes reais da cotacao no formato do fio; vazia sem serie. */
 private static String seriesText(double[] series){
  if(series==null||series.length<2)return "";
  StringBuilder out=new StringBuilder();
  for(int i=0;i<series.length;i++){
   if(i>0)out.append(',');
   out.append(String.format(Locale.ROOT,"%.4f",series[i]));
  }
  return out.toString();
 }
 private static String percentText(Double percent){
  return percent==null||!Double.isFinite(percent)?""
   :String.format(Locale.forLanguageTag("pt-BR"),"%+.2f%%",percent);
 }

 /**
  * Cotacao a partir das cotacoes reais que o Argos ja tem (dolar
  * USD/BRL e Brent do Yahoo; nenhum outro indice existe na fonte
  * atual, entao nenhum entra). Cotacao ausente/invalida nao vira
  * linha: o painel da lateral mostra so o que e real. Demo vai
  * sinalizada (demo=true, fonte SIMULAÇÃO), como os outros testes.
  * ticker sem valores: a tarja inferior e so "COTAÇÕES".
  */
 static MosaicoEventDetails market(BrentQuote brent,DollarQuote dollar,boolean demo){
  return market(brent,dollar,demo,System.currentTimeMillis());
 }
 static MosaicoEventDetails market(BrentQuote brent,DollarQuote dollar,
   boolean demo,long now){
  MosaicoEventDetails out=new MosaicoEventDetails();
  out.demo=demo;
  long asOf=0;
  // Mercado fechado com ultimo fechamento real NAO some da lateral
  // (domingo 19h15: cambio ja abriu, Brent so as 20h; dia util a
  // pausa diaria do Brent cai no mesmo horario): a linha entra
  // rotulada FECHADO, igual a tarja overlay, nunca como preco vivo.
  // Dolar velho da fonte (sessao fechada ou idade >75 min, o gate
  // de preco vivo) entra rotulado FECHADO com a ultima conhecida,
  // igual ao Brent -- nao some da lateral deixando so o Brent.
  boolean dollarClosed=dollar!=null
   &&(MarketState.forexRegular(now).closed()
    ||dollar.session.closed()||now-dollar.at>DollarQuote.MAX_AGE);
  boolean brentClosed=brent!=null
   &&MarketState.brentRegular(now).closed();
  if(dollar!=null&&Double.isFinite(dollar.price)
   &&dollar.price>=1&&dollar.price<=15&&dollar.at>0){
   out.marketLabels.add(dollarClosed?"DÓLAR · FECHADO":"DÓLAR USD/BRL");
   out.marketValues.add("R$ "+String.format(
    Locale.forLanguageTag("pt-BR"),"%.4f",dollar.price));
   out.marketChanges.add(percentText(dollar.percent));
   out.marketSeries.add(seriesText(dollar.series));
   asOf=Math.max(asOf,dollar.at);
  }
  if(brent!=null&&Double.isFinite(brent.price)
   &&brent.price>=5&&brent.price<=400&&brent.at>0){
   out.marketLabels.add(brentClosed?"BRENT · FECHADO":"BRENT");
   out.marketValues.add("US$ "+String.format(
    Locale.forLanguageTag("pt-BR"),"%.2f",brent.price));
   out.marketChanges.add(percentText(brent.percent));
   out.marketSeries.add(seriesText(brent.series));
   asOf=Math.max(asOf,brent.at);
  }
  out.marketAsOfEpochMs=asOf;
  out.issuedAtEpochMs=asOf;
  // Mesmo segmento que o ticker da tarja normal rola
  // (TvBroadcastInfoView.refreshMarket), das sessoes reais.
  if(!out.marketLabels.isEmpty()){
   MarketState brentSession=brent==null
    ?(MarketState.brentRegular(now).closed()
      ?MarketState.brentRegular(now):MarketState.unknown())
    :brent.session.current(now,true);
   MarketState dollarSession=dollar==null?MarketState.unknown()
    :dollarClosed&&dollar.session.closed()?dollar.session
    :MarketState.forexRegular(now).closed()
      ?MarketState.forexRegular(now)
      :dollar.session.current(now,false);
   out.marketContext=MarketState.brazilDollarContext(now)
    +" · "+brentSession.basis+" · "+dollarSession.basis
    +(brentClosed&&brent!=null
      ?" · Brent última conhecida "+BrentQuote.reference(brent.at):"")
    +(dollarClosed&&dollar!=null
      ?" · Dólar última conhecida "+BrentQuote.reference(dollar.at):"");
  }
  out.marketSource=out.marketLabels.isEmpty()?""
   :demo?"SIMULAÇÃO":"Yahoo Finance";
  out.source=out.marketSource;out.issuer=out.marketSource;
  out.validUntilEpochMs=asOf;
  out.ticker=(demo?"SIMULAÇÃO · NÃO É COTAÇÃO REAL · ":"")
   +"COTAÇÕES · valores indicativos sujeitos a atraso · "
   +(demo?"SIMULAÇÃO":"Yahoo Finance");
  return out;
 }

 /** Boletim de temperatura a partir do Summary real (+ chuva do
  *  mesmo cartao, quando houver). ticker sem inventar: temperatura
  *  e condicao reais do modelo horario. */
 static MosaicoEventDetails weather(RainForecast.Summary rain,
                                    WeatherForecast.Summary weather,boolean demo){
  MosaicoEventDetails out=rain(rain,demo);
  if(weather==null)return out;
  out.weatherTemperature=weather.temperature;
  out.weatherCondition=weather.condition;
  out.weatherHumidity=weather.humidity;
  out.weatherWind=weather.wind;
  out.weatherTiming=weather.timing;
  out.weatherTemperatureValue=weather.temperatureValue;
  out.weatherFeelsValue=weather.feelsValue;
  out.weatherHumidityValue=weather.humidityValue;
  out.weatherWindValue=weather.windValue;
  out.weatherGustValue=weather.gustValue;
  out.weatherWindDirection=weather.windDirection;
  out.weatherConditionKey=weather.conditionKey;
  out.weatherExpiresEpochMs=weather.expiresAt;
  out.validUntilEpochMs=weather.expiresAt;
  out.weatherGeneratedAtEpochMs=weather.generatedAt;
  out.weatherReferenceAtEpochMs=weather.referenceAt;
  out.weatherStormForecast=weather.stormForecast;
  if(out.issuedAtEpochMs<=0)out.issuedAtEpochMs=weather.referenceAt;
  out.ticker=(demo?"SIMULAÇÃO FICTÍCIA · ":"")
   +"TEMPERATURA · "+weather.temperature+" · "+weather.condition
   +" · "+weather.humidity+" · "+weather.wind;
  return out;
 }

 /**
  * Anexa a meta do frame real (civil com radar, storm, chuva). So com imagem
  * viva e scope: frame nulo/reciclado nao inventa meta. O snapshot da
  * imagem e responsabilidade do chamador (MosaicoFrameCodec), tirado
  * sincrono antes de qualquer cleanup fechar o frame.
  */
 boolean attachFrame(WeatherSatelliteClient.Frame frame){
  if(frame==null||frame.image==null||frame.image.isRecycled()
   ||frame.scope==null||frame.source==null)return false;
  framePresent=true;
  frameAtEpochMs=frame.at;
  frameSource=frame.source.name();
  frameScopeName=frame.scope.name;
  frameScopeWest=frame.scope.west;frameScopeSouth=frame.scope.south;
  frameScopeEast=frame.scope.east;frameScopeNorth=frame.scope.north;
  frameCredit=frame.credit();
  framePartialCoverage=frame.partialRadarCoverage;
  satelliteBase=frame.satelliteBase;
  satelliteAt=frame.satelliteBase?frame.satelliteAt:0;
  if(frame.motion!=null){
   frameMotionText=frame.motion.description()
    +" · "+frame.motion.coherence();
   frameMotionNewerAtEpochMs=frame.motion.newerAt;
   frameMotionOlderAtEpochMs=frame.motion.olderAt;
  }
  return true;
 }
 /** Epoch plausivel (ate 2100); 0/negativo/futuro absurdo vira ausencia. */
 private static long epoch(long value){
  return value>0&&value<=4102444800000L?value:0;
 }

 /**
  * Sismo/tsunami/regional/Brasil a partir do Alert real. ticker vazio de
  * proposito: o rodape sismico quem monta e o core (SeismicFooter).
  */
 static MosaicoEventDetails seismic(Alert alert,boolean demo,boolean replay){
  MosaicoEventDetails out=new MosaicoEventDetails();
  out.demo=demo;out.replay=replay;
  if(alert==null)return out;
  out.source=alert.source;
  out.alertId=alert.id;
  out.originTimeEpochMs=alert.originTime;
  out.issuedAtEpochMs=alert.issuedAt;
  out.eventTimeEpochMs=alert.eventTime>0?alert.eventTime:alert.originTime;
  out.kind=alert.kind;out.state=alert.state;
  out.magnitude=alert.magnitude;out.previousMagnitude=alert.previousMagnitude;
  out.depthKm=alert.depth;out.revision=alert.revision;
  // So estimativa valida do modelo do core; tsunami/invalido/
  // abaixo de I vai NaN (ausencia honesta na lateral).
  if(SeismicInsetModel.valid(alert)){
   double mmi=SeismicInsetModel.estimatedMmi(
    alert.magnitude,alert.depth,0);
   if(Double.isFinite(mmi)&&mmi>0)out.seismicMmi=mmi;
  }
  out.populationSummary=alert.populationSummary;
  out.nearbySummary=alert.nearbySummary;
  out.feltSummary=alert.feltSummary;
  out.countryCode=alert.countryCode;out.targetArea=alert.targetArea;
  out.tsunamiSummary=alert.tsunamiSummary;
  out.originLatitude=alert.originLatitude;out.originLongitude=alert.originLongitude;
  out.mapJson=alert.mapJson;
  out.provider=alert.provider;out.catalog=alert.catalog;
  out.officialEventId=alert.officialEventId;
  if(alert.aliases!=null)out.aliases=new java.util.ArrayList<>(alert.aliases);
  Alert companion=alert.companion;
  if(companion!=null){
   out.companionKind=companion.kind;out.companionState=companion.state;
   out.companionTitle=companion.title;out.companionDetail=companion.detail;
   out.companionSource=companion.source;
   out.companionId=companion.id;
   out.companionIssuedAtEpochMs=companion.issuedAt;
   out.companionEventTimeEpochMs=companion.eventTime>0
    ?companion.eventTime:companion.originTime;
   out.companionOriginTimeEpochMs=companion.originTime;
   out.companionCountryCode=companion.countryCode;
   out.companionTargetArea=companion.targetArea;
   out.companionTsunamiSummary=companion.tsunamiSummary;
   out.companionRevision=companion.revision;
   out.companionPreviousMagnitude=companion.previousMagnitude;
   out.companionPopulationSummary=companion.populationSummary;
   out.companionNearbySummary=companion.nearbySummary;
   out.companionFeltSummary=companion.feltSummary;
   out.companionOriginLatitude=companion.originLatitude;
   out.companionOriginLongitude=companion.originLongitude;
   out.companionMagnitude=companion.magnitude;
   out.companionDepthKm=companion.depth;
   out.companionMapJson=companion.mapJson;
   out.companionProvider=companion.provider;
   out.companionCatalog=companion.catalog;
   out.companionOfficialEventId=companion.officialEventId;
   if(companion.aliases!=null)
    out.companionAliases=new java.util.ArrayList<>(companion.aliases);
  }
  return out;
 }

 /**
  * Defesa Civil a partir do Notice real. message vai inteira, sem truncar
  * (o telefone de emergencia mora no fim; a tarja rola). source vazio:
  * quem assina e issuer, e fromPhone distingue o relay de celular do CAP
  * oficial. ticker espelha o da TvBroadcastInfoView (mesma concatenacao,
  * mesmo CivilSourceContext); o conteudo civil mora no core e o Mosaico
 * desenha a tarja pronta a partir de issuer/message/area/sent/expires.
  */
 static MosaicoEventDetails civil(DefesaCivilSp.Notice notice,boolean demo,
                                  boolean replay,boolean fromPhone,long now){
  return civil(notice,demo,replay,fromPhone,now,"");
 }
 static MosaicoEventDetails civil(DefesaCivilSp.Notice notice,boolean demo,
                                  boolean replay,boolean fromPhone,long now,
                                  String sender){
  MosaicoEventDetails out=new MosaicoEventDetails();
  out.demo=demo;out.replay=replay;out.fromPhone=fromPhone;
  if(notice==null)return out;
  out.issuer=notice.issuer;out.source=notice.issuer;
  out.message=notice.message;out.area=notice.area;
  out.municipalities=new java.util.ArrayList<>(notice.municipalities);
  out.safetyInstructions=notice.safetyInstructions;
  out.issuedAtEpochMs=notice.sent;out.civilExpiresEpochMs=notice.expires;
  out.validUntilEpochMs=notice.expires;
  out.civilSender=fromPhone&&sender!=null?sender:"";
  String context=CivilSourceContext.describe(notice,now,fromPhone,replay,demo);
  out.ticker=fromPhone?context+" · "+notice.message
   :context+" · "+(notice.area==null||notice.area.isEmpty()
     ?"São Paulo, capital":notice.area)+" · "+notice.message;
  return out;
 }

 /**
  * Chuva forte a partir do Summary real. source vazio: o Summary nao
  * carrega fonte (na evidencia ela ja vem no stopText, Cemaden/modelos).
  * Coordenada e a do ponto monitorado (Liberdade), a mesma do locator da
  * view de tempo. ticker espelha o da TvBroadcastInfoView.rain.
  */
 static MosaicoEventDetails rain(RainForecast.Summary rain,boolean demo){
  MosaicoEventDetails out=new MosaicoEventDetails();
  out.demo=demo;
  if(rain==null)return out;
  out.issuedAtEpochMs=rain.at;
  out.rainState=rain.state;out.rainLevel=rain.level;out.stopText=rain.stopText;
  out.rainRateMmH=rain.rate;out.rainAmountMm=rain.amount;
  out.rainForecastRateMmH=rain.forecastRate;
  out.rainArrivalMinutes=rain.arrivalMinutes;
  out.rainEndMinutes=rain.endMinutes;
  out.rainDurationMinutes=rain.durationMinutes;
  out.rainTitle=rain.title;out.rainDurationText=rain.durationText;
  if(rain.alarm){
   out.rainAlarm=true;out.rainAlarmRainNow=rain.alarmRainNow;
   out.rainAlarmPartial=rain.alarmPartial;
   out.rainAlarmDistanceKm=rain.alarmDistanceKm;
   out.rainAlarmSpeedKmh=rain.alarmSpeedKmh;
   out.rainAlarmPeakRateMmH=rain.alarmPeakRateMmH;
   out.rainAlarmIntensityScore=rain.alarmIntensityScore;
   out.rainAlarmAreaScore=rain.alarmAreaScore;
   out.rainAlarmEtaMinutes=rain.alarmEtaMinutes;
   out.rainAlarmDirection=rain.alarmDirection;
   out.rainAlarmMotionDirection=rain.alarmMotionDirection;
   out.rainAlarmFrameAtEpochMs=rain.alarmFrameAt;
  }
  out.rainAtEpochMs=rain.at;
  out.rainExpiresEpochMs=rain.expiresAt;out.rainLiquid=rain.rain;
  out.validUntilEpochMs=rain.expiresAt;
  out.originLatitude=RainForecast.LATITUDE;
  out.originLongitude=RainForecast.LONGITUDE;
  out.ticker=(demo?"SIMULAÇÃO FICTÍCIA · ":"")+new RainBannerContent(rain).accessible;
  return out;
 }

 /** Granizo (modelo) a partir do Risk real; ticker espelha hailForecast. */
 static MosaicoEventDetails stormHail(NationalStormClient.Risk risk,boolean radarPresent){
  MosaicoEventDetails out=new MosaicoEventDetails();
  if(risk==null)return out;
  out.issuedAtEpochMs=risk.at;out.source=risk.models;out.issuer=risk.models;
  out.originLatitude=risk.lat;out.originLongitude=risk.lon;
  out.stormMode="forecast";out.stormTitle="POSSIBILIDADE DE GRANIZO";
  out.stormModels=risk.models;out.stormRadarPresent=radarPresent;
  out.ticker=localizedForecastTicker("POSSIBILIDADE DE GRANIZO",
   risk.lat,risk.lon,risk.models,risk.at,radarPresent);
  return out;
 }

 /** Potencial severo (modelo) a partir do Potential real. */
 static MosaicoEventDetails stormPotential(NationalStormClient.Potential point,boolean radarPresent){
  MosaicoEventDetails out=new MosaicoEventDetails();
  if(point==null)return out;
  out.issuedAtEpochMs=point.at;out.source=point.models;out.issuer=point.models;
  out.originLatitude=point.lat;out.originLongitude=point.lon;
  out.stormMode="forecast";
  out.stormTitle="INGREDIENTE DE MODELO · AMBIENTE FAVORÁVEL A TEMPESTADE FORTE · CAPITAL";
  out.stormModels=point.models;out.stormRadarPresent=radarPresent;
  String coordinates=String.format(Locale.forLanguageTag("pt-BR"),
   "%.2f°, %.2f°",point.lat,point.lon);
  out.ticker="INGREDIENTE DE MODELO · AMBIENTE FAVORÁVEL A TEMPESTADE FORTE · CAPITAL"
   +" · São Paulo, capital · ponto do modelo "+coordinates
   +"\n"+point.models+" · "+BrDates.time(point.at)
   +" BRT · não é tempestade observada"
   +(radarPresent?"":" · sem radar recente")+" · Previsão Open-Meteo";
  return out;
 }
 /** Mesmo titulo/detalhe/ticker de TvBroadcastInfoView.localizedForecast. */
 private static String localizedForecastTicker(String title,double lat,double lon,
                                               String models,long at,boolean radarPresent){
  String coordinates=String.format(Locale.forLanguageTag("pt-BR"),"%.2f°, %.2f°",lat,lon);
  String detail="Liberdade · São Paulo – SP · ponto do modelo "+coordinates
   +"\n"+models+" · "+BrDates.time(at)+(radarPresent?"":" · Sem radar recente");
  return title+" · Liberdade · "+detail+" · Previsão Open-Meteo";
 }

 /**
  * Nucleo de tempestade observado (frame de radar/storm). ticker espelha
  * o ramo storm do ticker visivel da TvBroadcastInfoView, com o rotulo de
  * potencial severo na frente quando houver, como na view.
  */
 static MosaicoEventDetails stormObservation(WeatherSatelliteClient.Frame frame,
                                             NationalStormClient.Potential potential,long now){
  MosaicoEventDetails out=new MosaicoEventDetails();
  String severePotential=potential==null?"":potential.label();
  out.stormSeverePotential=severePotential;
  if(frame==null){
   out.ticker=(severePotential.isEmpty()?"":severePotential+" · ")
    +"MAPA METEOROLÓGICO · CONSULTANDO FONTES";
   return out;
  }
  out.issuedAtEpochMs=frame.at;out.source=frame.credit();
  out.issuer=frame.credit();out.validUntilEpochMs=frame.at;
  String ticker;
  if(frame.isStorm()){
   StormTrack storm=frame.storm;
   out.eventTimeEpochMs=storm.at;
   out.originLatitude=storm.lat;out.originLongitude=storm.lon;
   String movement=storm.projection!=null?storm.projection.bannerText():storm.movement();
   out.stormMode="observed";out.stormPlace=frame.stormPlace;
   out.stormPeakDbz=storm.peak;out.stormMovement=movement;
   out.stormHailSignal=frame.hasHailSignal();
   out.stormPreviousAtEpochMs=storm.previousAt;
   out.stormRadarSource=frame.radarSource();out.stormRadarPresent=true;
   ticker=(storm.peak>=StormTrack.NOTICE_PEAK
     ?"NÚCLEO INTENSO OBSERVADO":"NÚCLEO DE CHUVA OBSERVADO")
    +" · "+frame.stormPlace+" · "+movement+" · "+stormTime(frame)
    +" · Pico "+Math.round(storm.peak)+" dBZ · "+frame.credit()
    +" · "+InfraredPlan.timing(frame.at,now)
    +" · Deslocamento entre quadros; não é previsão ou alerta oficial";
  }else if(frame.isRadar()){
   ticker=(frame.satelliteBase?"SATÉLITE + RADAR · ":"RADAR OBSERVADO · ")
    +frame.credit()
    +" · "+InfraredPlan.timing(frame.at,now)+" · "+frame.radarUnits()
    +(frame.satelliteBase
      ?" · eco translúcido sobre o satélite; sem eco não confirma ausência de chuva"
      :" · fora da cobertura: sem dado confirmado");
  }else{
   ticker="SATÉLITE GOES-EAST · "+frame.credit()
    +" · "+InfraredPlan.timing(frame.at,now);
  }
  out.ticker=severePotential.isEmpty()?ticker:severePotential+" · "+ticker;
  return out;
 }
 /** Mesmo intervalo de quadros de TvBroadcastInfoView.stormTime. */
 private static String stormTime(WeatherSatelliteClient.Frame frame){
  java.time.format.DateTimeFormatter time=java.time.format.DateTimeFormatter
   .ofPattern("HH:mm").withZone(java.time.ZoneId.of("America/Sao_Paulo"));
  return time.format(java.time.Instant.ofEpochMilli(frame.storm.previousAt))+" → "
   +time.format(java.time.Instant.ofEpochMilli(frame.at))+" BRT";
 }

 /** Observacao METAR/raios a partir do Observation real. */
 static MosaicoEventDetails weatherObservation(NationalStormClient.Observation point){
  return weatherObservation(point,"");
 }
 /** Idem, com o rotulo de potencial severo que o overlay
  *  mostra junto (showPotential): sem ele a tarja de
  *  observacao no L perdia o rotulo do corpo e do ticker. */
 static MosaicoEventDetails weatherObservation(
     NationalStormClient.Observation point,String severePotentialLabel){
  MosaicoEventDetails out=new MosaicoEventDetails();
  out.stormSeverePotential=severePotentialLabel==null?"":severePotentialLabel;
  if(point==null)return out;
  boolean lightning=point.kind==NationalStormClient.Phenomenon.LIGHTNING;
  out.issuedAtEpochMs=point.end;out.eventTimeEpochMs=point.start;
  out.source=lightning?"NOAA GOES-19":point.station;
  out.issuer=out.source;out.validUntilEpochMs=point.end;
  out.stormMode="observation";out.stormLightning=lightning;
  out.stormTitle=point.title();out.stormStateUf=point.state.uf;
  out.stormStation=point.station;out.stormCount=point.count;
  out.stormStartEpochMs=point.start;out.stormEndEpochMs=point.end;
  out.originLatitude=point.lat;out.originLongitude=point.lon;
  String title=point.title()+" · "+point.state.uf;
  String detail=lightning
   ?"Liberdade · São Paulo – SP · "+BrDates.time(point.start)+" a "+BrDates.time(point.end)
    +"\n"+point.count+(point.count==1?" detecção":" detecções")+" na área · NOAA GOES-19"
   :"Liberdade · São Paulo – SP · "+point.station+" · "+BrDates.time(point.end)
    +"\nBoletim de observação METAR";
  out.ticker=(out.stormSeverePotential.isEmpty()?""
   :out.stormSeverePotential+" · ")
   +title+" · "+detail.replace('\n',' ');
  return out;
 }
}
