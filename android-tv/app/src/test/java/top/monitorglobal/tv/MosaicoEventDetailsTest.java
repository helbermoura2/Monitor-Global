package top.monitorglobal.tv;
import org.junit.Test;
import static org.junit.Assert.*;
/**
 * Fase 1 Argos no Mosaico: empacotamento/saneamento dos campos opcionais
 * do SHOW_EVENT a partir dos objetos reais. Ausencia e ausencia (vazio/
 * NaN/0/-1/false), nada de zero inventado; campo fora da faixa vira
 * ausencia sem derrubar o evento.
 */
public class MosaicoEventDetailsTest {
 @Test public void emptyDetailsAreAbsenceNotInventedZero(){
  MosaicoEventDetails details=new MosaicoEventDetails().sanitized();
  assertFalse(details.demo);assertFalse(details.replay);assertFalse(details.fromPhone);
  assertEquals("",details.ticker);assertEquals("",details.source);
  assertEquals(0,details.issuedAtEpochMs);assertEquals(0,details.eventTimeEpochMs);
  assertEquals("",details.kind);assertEquals("",details.state);
  assertTrue(Double.isNaN(details.magnitude));
  assertTrue(Double.isNaN(details.previousMagnitude));
  assertTrue(Double.isNaN(details.depthKm));
  assertTrue(Double.isNaN(details.originLatitude));
  assertTrue(Double.isNaN(details.originLongitude));
  assertEquals("",details.issuer);assertEquals("",details.message);assertEquals("",details.area);
  assertTrue(Double.isNaN(details.rainRateMmH));
  assertTrue(Double.isNaN(details.rainAmountMm));
  assertTrue(Double.isNaN(details.rainForecastRateMmH));
  assertEquals(-1,details.rainArrivalMinutes);
  assertEquals(-1,details.rainEndMinutes);
  assertEquals(-1,details.rainDurationMinutes);
  // Fase 3: mapa/identidade ausentes, sem zero inventado.
  assertEquals("",details.mapJson);
  assertEquals("",details.provider);
  assertEquals("",details.catalog);
  assertEquals("",details.officialEventId);
  assertTrue(details.aliases.isEmpty());
  assertTrue(Double.isNaN(details.companionOriginLatitude));
  assertTrue(Double.isNaN(details.companionOriginLongitude));
  assertTrue(Double.isNaN(details.companionMagnitude));
  assertTrue(Double.isNaN(details.companionDepthKm));
  assertEquals("",details.companionMapJson);
  assertEquals("",details.companionProvider);
  assertTrue(details.companionAliases.isEmpty());
 }
 @Test public void sanitizedDropsOutOfRangeAndKeepsValid(){
  MosaicoEventDetails raw=new MosaicoEventDetails();
  raw.kind="weather";raw.state="warning!";raw.countryCode=" jp ";
  raw.magnitude=13;raw.previousMagnitude=6.1;raw.depthKm=900;
  raw.originLatitude=-23.5;raw.originLongitude=181;
  raw.rainRateMmH=-1;raw.rainAmountMm=12.5;raw.rainForecastRateMmH=1001;
  raw.rainArrivalMinutes=-5;raw.rainEndMinutes=45;raw.rainDurationMinutes=2000;
  raw.issuedAtEpochMs=-1;raw.eventTimeEpochMs=1700000000000L;
  raw.companionKind="tsunami";raw.companionState="noThreat";
  MosaicoEventDetails details=raw.sanitized();
  assertEquals("",details.kind);
  assertEquals("",details.state);
  assertEquals("JP",details.countryCode);
  assertTrue(Double.isNaN(details.magnitude));
  assertEquals(6.1,details.previousMagnitude,0.001);
  assertTrue(Double.isNaN(details.depthKm));
  // Coordenada e par: longitude invalida derruba as duas.
  assertTrue(Double.isNaN(details.originLatitude));
  assertTrue(Double.isNaN(details.originLongitude));
  assertTrue(Double.isNaN(details.rainRateMmH));
  assertEquals(12.5,details.rainAmountMm,0.001);
  assertTrue(Double.isNaN(details.rainForecastRateMmH));
  assertEquals(-1,details.rainArrivalMinutes);
  assertEquals(45,details.rainEndMinutes);
  assertEquals(-1,details.rainDurationMinutes);
  assertEquals(0,details.issuedAtEpochMs);
  assertEquals(1700000000000L,details.eventTimeEpochMs);
  assertEquals("tsunami",details.companionKind);
  assertEquals("noThreat",details.companionState);
  // O original nao e alterado pelo saneamento.
  assertEquals(13,raw.magnitude,0.001);
 }
 @Test public void seismicPacksAlertAndCompanion(){
  Alert alert=new Alert("id-1","earthquake","1","M6,8 · Honshu, Japão",
   "Profundidade: 28 km · USGS","earthquake",1700000001000L,1700000000000L,true);
  alert.magnitude=6.8;alert.previousMagnitude=6.5;alert.depth=28;
  alert.revision="M6,5 → M6,8";alert.source="USGS";alert.countryCode="JP";
  alert.targetArea="Honshu";alert.originLatitude=38.3;alert.originLongitude=141.7;
  Alert companion=new Alert("id-2","tsunami","1","Tsunami · Honshu",
   "Aviso de tsunami","warning",1700000002000L,1700000000000L,true);
  companion.source="PTWC";companion.tsunamiSummary="Ondas de 1 a 3 m";
  alert.companion=companion;
  MosaicoEventDetails details=MosaicoEventDetails.seismic(alert,false,true).sanitized();
  assertFalse(details.demo);assertTrue(details.replay);assertFalse(details.fromPhone);
  // Ticker sismico vazio: quem monta o rodape e o core (SeismicFooter).
  assertEquals("",details.ticker);
  assertEquals("USGS",details.source);
  assertEquals(1700000001000L,details.issuedAtEpochMs);
  assertEquals(1700000000000L,details.eventTimeEpochMs);
  assertEquals("earthquake",details.kind);
  assertEquals(6.8,details.magnitude,0.001);
  assertEquals(6.5,details.previousMagnitude,0.001);
  assertEquals(28,details.depthKm,0.001);
  assertEquals("M6,5 → M6,8",details.revision);
  assertEquals("JP",details.countryCode);
  assertEquals("Honshu",details.targetArea);
  assertEquals(38.3,details.originLatitude,0.001);
  assertEquals(141.7,details.originLongitude,0.001);
  assertEquals("tsunami",details.companionKind);
  assertEquals("warning",details.companionState);
  assertEquals("Tsunami · Honshu",details.companionTitle);
  assertEquals("Aviso de tsunami",details.companionDetail);
  assertEquals("PTWC",details.companionSource);
 }
 @Test public void seismicMmiPresentOnlyWhenEstimateValid(){
  Alert alert=new Alert("id-1","earthquake","1","M6,6 · Vanuatu",
   "Profundidade: 10 km · GEOFON","earthquake",1700000001000L,1700000000000L,true);
  alert.magnitude=6.6;alert.depth=10;alert.source="GEOFON";
  alert.originLatitude=-17.3;alert.originLongitude=167.4;
  alert.populationSummary="População potencialmente exposta: ~53.000";
  alert.nearbySummary="Cidades de referência: Port-Vila 390 km";
  alert.feltSummary="Relatos de tremor sentido em Port-Vila";
  MosaicoEventDetails details=MosaicoEventDetails.seismic(alert,false,true).sanitized();
  // MMI estimado no epicentro (modelo Gen2), presente e na faixa.
  assertTrue(details.seismicMmi>1&&details.seismicMmi<=12);
  assertEquals(SeismicInsetModel.estimatedMmi(6.6,10,0),
   details.seismicMmi,0.001);
  // Resumos reais do rodape vao inteiros, sem resumir.
  assertEquals(alert.populationSummary,details.populationSummary);
  assertEquals(alert.nearbySummary,details.nearbySummary);
  assertEquals(alert.feltSummary,details.feltSummary);
  // Tsunami/invalido/abaixo de I: NaN, ausencia honesta.
  Alert tsunami=new Alert("id-2","tsunami","1","Costas de Vanuatu",
   "Aviso","warning",1700000001000L,1700000000000L,true);
  assertTrue(Double.isNaN(
   MosaicoEventDetails.seismic(tsunami,false,false).sanitized().seismicMmi));
  Alert weak=new Alert("id-3","earthquake","1","M1,0 · Longe",
   "Profundidade: 600 km","earthquake",1700000001000L,1700000000000L,true);
  weak.magnitude=1.0;weak.depth=600;
  weak.originLatitude=0;weak.originLongitude=0;
  assertTrue(Double.isNaN(
   MosaicoEventDetails.seismic(weak,false,false).sanitized().seismicMmi));
  Alert noDepth=new Alert("id-4","earthquake","1","M6,6 · Vanuatu",
   "","earthquake",1700000001000L,1700000000000L,true);
  noDepth.magnitude=6.6;noDepth.originLatitude=-17.3;noDepth.originLongitude=167.4;
  assertTrue(Double.isNaN(
   MosaicoEventDetails.seismic(noDepth,false,false).sanitized().seismicMmi));
  // Saneamento: fora da faixa vira ausencia, nao derruba o evento.
  MosaicoEventDetails raw=new MosaicoEventDetails();
  raw.seismicMmi=99;
  assertTrue(Double.isNaN(raw.sanitized().seismicMmi));
  raw.seismicMmi=0;
  assertTrue(Double.isNaN(raw.sanitized().seismicMmi));
  assertTrue(Double.isNaN(new MosaicoEventDetails().sanitized().seismicMmi));
 }
 @Test public void seismicPacksOfficialMapFieldsAndIdentity(){
  Alert alert=new Alert("USGS:us123456","earthquake","1","M6,8 · Honshu, Japão",
   "Profundidade: 28 km · USGS","earthquake",1700000001000L,1700000000000L,true);
  alert.magnitude=6.8;alert.depth=28;alert.source="USGS";
  alert.originLatitude=38.3;alert.originLongitude=141.7;
  alert.provider="USGS";alert.catalog="USGS";alert.officialEventId="us123456";
  alert.aliases.add("USGS:us123456");
  Alert companion=new Alert("id-2","tsunami","1","Tsunami · Honshu",
   "Aviso de tsunami","warning",1700000002000L,1700000000000L,true);
  companion.source="PTWC";companion.originLatitude=38.1;companion.originLongitude=141.9;
  companion.magnitude=6.8;companion.depth=30;
  companion.mapJson="{\"frame\":{\"minLon\":138,\"maxLon\":145,\"minLat\":35,\"maxLat\":41},\"lines\":[]}";
  companion.provider="PTWC";companion.catalog="PTWC";
  companion.officialEventId="ptwc-1";companion.aliases.add("PTWC:ptwc-1");
  alert.companion=companion;
  MosaicoEventDetails details=MosaicoEventDetails.seismic(alert,false,false).sanitized();
  assertEquals("",details.mapJson);
  assertEquals("USGS",details.provider);
  assertEquals("USGS",details.catalog);
  assertEquals("us123456",details.officialEventId);
  assertEquals(java.util.Collections.singletonList("USGS:us123456"),details.aliases);
  assertEquals(38.1,details.companionOriginLatitude,0.001);
  assertEquals(141.9,details.companionOriginLongitude,0.001);
  assertEquals(6.8,details.companionMagnitude,0.001);
  assertEquals(30,details.companionDepthKm,0.001);
  assertEquals(companion.mapJson,details.companionMapJson);
  assertEquals("PTWC",details.companionProvider);
  assertEquals("ptwc-1",details.companionOfficialEventId);
  assertEquals(java.util.Collections.singletonList("PTWC:ptwc-1"),details.companionAliases);
  // Tsunami na raiz: mapJson da raiz vai tambem.
  companion.companion=alert;
  MosaicoEventDetails root=MosaicoEventDetails.seismic(companion,false,false).sanitized();
  assertEquals(companion.mapJson,root.mapJson);
  assertEquals(38.3,root.companionOriginLatitude,0.001);
  assertEquals("USGS",root.companionProvider);
 }
 @Test public void sanitizedDropsBadMapAndIdentityFields(){
  MosaicoEventDetails raw=new MosaicoEventDetails();
  raw.mapJson="nao-json";
  raw.companionMapJson="{\"oversized\":\""+"x".repeat(16001)+"\"}";
  raw.provider="USGS com espaco";raw.catalog=" USGS_BR ";
  raw.officialEventId="us123456\nlixo";
  raw.aliases.add("USGS:us123456");raw.aliases.add("alias com espaco");
  raw.aliases.add(null);raw.aliases.add("");
  for(int i=0;i<20;i++)raw.companionAliases.add("P:id"+i);
  raw.companionOriginLatitude=-91;raw.companionOriginLongitude=141.7;
  raw.companionMagnitude=13;raw.companionDepthKm=28;
  MosaicoEventDetails details=raw.sanitized();
  assertEquals("",details.mapJson);
  assertEquals("",details.companionMapJson);
  assertEquals("",details.provider);
  assertEquals("USGS_BR",details.catalog);
  assertEquals("",details.officialEventId);
  assertEquals(java.util.Collections.singletonList("USGS:us123456"),details.aliases);
  // Teto de 12 aliases, como no AlertCodec.
  assertEquals(12,details.companionAliases.size());
  // Coordenada do companion e par: latitude invalida derruba as duas.
  assertTrue(Double.isNaN(details.companionOriginLatitude));
  assertTrue(Double.isNaN(details.companionOriginLongitude));
  assertTrue(Double.isNaN(details.companionMagnitude));
  assertEquals(28,details.companionDepthKm,0.001);
  // mapJson valido dentro do teto passa inteiro.
  MosaicoEventDetails ok=new MosaicoEventDetails();
  ok.mapJson=" {\"lines\":[]} ";
  assertEquals("{\"lines\":[]}",ok.sanitized().mapJson);
 }
 @Test public void civilPacksNoticeWholeMessageAndPhoneFlag(){
  long now=1700003600000L;
  String message="Chuva forte com risco de alagamento. Emergência: 193.";
  DefesaCivilSp.Notice notice=new DefesaCivilSp.Notice("cap-1",
   "Defesa Civil de São Paulo (SP)",message,"Extreme",now-600000,now+3600000,"Zona Sul");
  MosaicoEventDetails details=MosaicoEventDetails.civil(notice,false,false,false,now).sanitized();
  assertFalse(details.fromPhone);
  assertEquals("Defesa Civil de São Paulo (SP)",details.issuer);
  // Mensagem inteira, sem truncar: o telefone mora no fim.
  assertEquals(message,details.message);
  assertEquals("Zona Sul",details.area);
  assertEquals(now-600000,details.issuedAtEpochMs);
  assertEquals(0,details.eventTimeEpochMs);
  assertTrue(details.ticker.contains("CAP OFICIAL"));
  assertTrue(details.ticker.contains("Zona Sul"));
  assertTrue(details.ticker.endsWith(message));
  // Sem coordenada no Notice: NaN, sem inventar coordenada de Sao Paulo.
  assertTrue(Double.isNaN(details.originLatitude));
  assertTrue(Double.isNaN(details.originLongitude));
  MosaicoEventDetails phone=MosaicoEventDetails.civil(notice,true,false,true,now).sanitized();
  assertTrue(phone.demo);assertTrue(phone.fromPhone);
  assertTrue(phone.ticker.contains("ORIGEM CELULAR"));
  assertTrue(phone.ticker.endsWith(message));
 }
 @Test public void rainPacksSummaryWithUnknownAsAbsence(){
  RainForecast.Summary rain=new RainForecast.Summary("now","forte",
   "Chuva forte estimada agora",12.0,8.5,"Pode terminar em ~40 min a partir de agora",
   1700000000000L,1700000600000L,true,0,40,40,12.0,"Duração restante estimada: ~40 min");
  MosaicoEventDetails details=MosaicoEventDetails.rain(rain,false).sanitized();
  assertEquals("now",details.rainState);
  assertEquals("forte",details.rainLevel);
  assertEquals("Pode terminar em ~40 min a partir de agora",details.stopText);
  assertEquals(12.0,details.rainRateMmH,0.001);
  assertEquals(8.5,details.rainAmountMm,0.001);
  assertEquals(12.0,details.rainForecastRateMmH,0.001);
  assertEquals(0,details.rainArrivalMinutes);
  assertEquals(40,details.rainEndMinutes);
  assertEquals(40,details.rainDurationMinutes);
  assertEquals(1700000000000L,details.issuedAtEpochMs);
  assertEquals(RainForecast.LATITUDE,details.originLatitude,0.001);
  assertEquals(RainForecast.LONGITUDE,details.originLongitude,0.001);
  assertTrue(details.ticker.contains("Chuva forte estimada agora"));
  // Evidencia sem taxa medida: NaN/-1, nunca zero inventado.
  RainForecast.Summary evidence=new RainForecast.Summary("evidence","gauge",
   "Chuva medida nas proximidades",Double.NaN,Double.NaN,
   "Cemaden · Liberdade · 1,0 km · 5,0 mm medidos",
   1700000000000L,1700000600000L,false);
  MosaicoEventDetails packed=MosaicoEventDetails.rain(evidence,true).sanitized();
  assertTrue(packed.demo);
  assertTrue(Double.isNaN(packed.rainRateMmH));
  assertTrue(Double.isNaN(packed.rainAmountMm));
  assertTrue(Double.isNaN(packed.rainForecastRateMmH));
  assertEquals(-1,packed.rainArrivalMinutes);
  assertTrue(packed.ticker.startsWith("SIMULAÇÃO FICTÍCIA · "));
 }

 static RainAlarmModel.Grid alarmGrid(int centerX,int centerY,int radius,int dbz){
  int size=81;int[] values=new int[size*size];
  java.util.Arrays.fill(values,RainAlarmModel.MISSING);
  for(int row=0;row<size;row++)for(int col=0;col<size;col++){
   int x=(col-40)*2,y=(40-row)*2;
   if(Math.hypot(x-centerX,y-centerY)<=radius)values[row*size+col]=dbz;
  }
  return new RainAlarmModel.Grid(size,size,2,-80,80,values);
 }
 static RainForecast.Summary alarmSummary(){
  long now=1700000000000L;
  RainAlarmModel.Result result=RainAlarmModel.analyze(
   alarmGrid(-24,-6,10,35),alarmGrid(-32,-14,10,35),20,false);
  return RainForecast.Summary.alarm(result,now-5*60000L,now);
 }
 @Test public void rainAlarmPacksEchoFactsForHost(){
  RainForecast.Summary summary=alarmSummary();
  MosaicoEventDetails details=MosaicoEventDetails.rain(summary,false).sanitized();
  assertTrue(details.rainAlarm);assertFalse(details.rainAlarmRainNow);
  assertTrue(details.rainAlarmDistanceKm>=10&&details.rainAlarmDistanceKm<=18);
  assertEquals("sudoeste",details.rainAlarmDirection);
  assertEquals("nordeste",details.rainAlarmMotionDirection);
  assertTrue(details.rainAlarmIntensityScore>=1&&details.rainAlarmIntensityScore<=10);
  assertTrue(details.rainAlarmAreaScore>=1);
  assertTrue(details.rainAlarmEtaMinutes>0);
  assertTrue(details.rainAlarmFrameAtEpochMs>0);
  assertTrue(details.ticker.contains("Chuva chegando à Liberdade"));
  // Alarme invalido saneia para ausencia inteira, nunca meio fato.
  MosaicoEventDetails raw=MosaicoEventDetails.rain(summary,false);
  raw.rainAlarmIntensityScore=99;
  assertFalse(raw.sanitized().rainAlarm);
 }
 @Test public void stormPacksCoordinatesSourceAndTicker(){
  BrazilGeoStates.State sp=new BrazilGeoStates.State("SP","São Paulo");
  NationalStormClient.Risk risk=new NationalStormClient.Risk(
   -23.55,-46.63,80,true,1700000000000L,"ICON+ECMWF");
  MosaicoEventDetails hail=MosaicoEventDetails.stormHail(risk,false).sanitized();
  assertEquals(1700000000000L,hail.issuedAtEpochMs);
  assertEquals("ICON+ECMWF",hail.source);
  assertEquals(-23.55,hail.originLatitude,0.001);
  assertEquals(-46.63,hail.originLongitude,0.001);
  assertTrue(hail.ticker.contains("POSSIBILIDADE DE GRANIZO"));
  assertTrue(hail.ticker.contains("Sem radar recente"));
  NationalStormClient.Potential point=new NationalStormClient.Potential(
   -23.6,-46.7,1700000000000L,"ICON");
  MosaicoEventDetails potential=MosaicoEventDetails.stormPotential(point,true).sanitized();
  assertTrue(potential.ticker.contains("INGREDIENTE DE MODELO · AMBIENTE FAVORÁVEL A TEMPESTADE FORTE · CAPITAL"));
  assertTrue(potential.ticker.contains("não é tempestade observada"));
  assertFalse(potential.ticker.contains("Liberdade"));
  assertFalse(potential.ticker.contains("BOLETIM DO TEMPO"));
  assertFalse(potential.ticker.contains("sem radar recente"));
  NationalStormClient.Observation observation=new NationalStormClient.Observation(
   -46.63,-23.55,1700000000000L,1700000600000L,7,sp,
   NationalStormClient.Phenomenon.LIGHTNING,"");
  MosaicoEventDetails observed=MosaicoEventDetails.weatherObservation(observation).sanitized();
  assertEquals(1700000600000L,observed.issuedAtEpochMs);
  assertEquals(1700000000000L,observed.eventTimeEpochMs);
  assertEquals("NOAA GOES-19",observed.source);
  assertEquals(-23.55,observed.originLatitude,0.001);
  assertTrue(observed.ticker.contains("RAIOS DETECTADOS · SP"));
  assertTrue(observed.ticker.contains("7 detecções"));
  // Frame ausente: ticker de consulta, sem coordenada inventada.
  MosaicoEventDetails noFrame=MosaicoEventDetails.stormObservation(null,null,1700000000000L).sanitized();
  assertTrue(noFrame.ticker.contains("CONSULTANDO FONTES"));
  assertTrue(Double.isNaN(noFrame.originLatitude));
  assertEquals(0,noFrame.issuedAtEpochMs);
 }
 @Test public void nullObjectsPackAbsence(){
  assertEquals("",MosaicoEventDetails.seismic(null,true,false).sanitized().kind);
  assertTrue(MosaicoEventDetails.seismic(null,true,false).demo);
  assertEquals("",MosaicoEventDetails.civil(null,false,true,true,0).sanitized().message);
  assertTrue(MosaicoEventDetails.civil(null,false,true,true,0).fromPhone);
  assertEquals(-1,MosaicoEventDetails.rain(null,false).sanitized().rainEndMinutes);
  assertEquals("",MosaicoEventDetails.stormHail(null,false).sanitized().ticker);
  assertEquals("",MosaicoEventDetails.weatherObservation(null).sanitized().ticker);
 }

 private static MosaicoEventDetails frameMeta(){
  MosaicoEventDetails details=new MosaicoEventDetails();
  details.framePresent=true;
  details.frameAtEpochMs=1700000000000L;
  details.frameSource="RADAR";
  details.frameScopeName="SUDESTE";
  details.frameScopeWest=-54;details.frameScopeSouth=-27;
  details.frameScopeEast=-38;details.frameScopeNorth=-17;
  // Credito novo sem o radar antigo (Helber, 2026-12-22).
  details.frameCredit="RainViewer · rainviewer.com · cobertura parcial possível";
  details.framePartialCoverage=true;
  return details;
 }
 private static void assertFrameAbsent(MosaicoEventDetails details){
  assertFalse(details.framePresent);
  assertEquals(0,details.frameAtEpochMs);
  assertEquals("",details.frameSource);
  assertEquals("",details.frameScopeName);
  assertTrue(Double.isNaN(details.frameScopeWest));
  assertTrue(Double.isNaN(details.frameScopeSouth));
  assertTrue(Double.isNaN(details.frameScopeEast));
  assertTrue(Double.isNaN(details.frameScopeNorth));
  assertEquals("",details.frameCredit);
  assertFalse(details.framePartialCoverage);
 }
 @Test public void frameMetaSanitizedKeepsWhitelistedRealFrame(){
  // Fase 3 r2: meta do frame real passa inteira, em todas as fontes
  // da whitelist do contrato.
  for(String source:new String[]{"RADAR","RAINVIEWER","STORM","NASA","REALEARTH"}){
   MosaicoEventDetails raw=frameMeta();raw.frameSource=source;
   MosaicoEventDetails details=raw.sanitized();
   assertTrue(source,details.framePresent);
   assertEquals(1700000000000L,details.frameAtEpochMs);
   assertEquals(source,details.frameSource);
   assertEquals("SUDESTE",details.frameScopeName);
   assertEquals(-54,details.frameScopeWest,0.001);
   assertEquals(-27,details.frameScopeSouth,0.001);
   assertEquals(-38,details.frameScopeEast,0.001);
   assertEquals(-17,details.frameScopeNorth,0.001);
   assertEquals("RainViewer · rainviewer.com · cobertura parcial possível",details.frameCredit);
   assertTrue(details.framePartialCoverage);
  }
 }
 @Test public void rainFrameExpectedReservesWithoutInventingMeta(){
  // Chuva com supplier vivo: frameExpected reserva o inset, mas sem
  // frame real a meta continua ausencia inteira (nada inventado).
  MosaicoEventDetails raw=new MosaicoEventDetails();
  raw.frameExpected=true;
  MosaicoEventDetails details=raw.sanitized();
  assertTrue(details.frameExpected);
  assertFrameAbsent(details);
  // Com meta real, os dois viajam juntos.
  MosaicoEventDetails withMeta=frameMeta();
  withMeta.frameExpected=true;
  MosaicoEventDetails packed=withMeta.sanitized();
  assertTrue(packed.frameExpected);
  assertTrue(packed.framePresent);
  assertEquals("RADAR",packed.frameSource);
  // Default: sem expectativa (demo/sem supplier nao reserva).
  assertFalse(new MosaicoEventDetails().sanitized().frameExpected);
 }
 @Test public void frameMetaAbsentByDefaultAndWhenNotPresent(){
  // Sem frame real (demo/replay/phone): ausencia, sem inventar.
  assertFrameAbsent(new MosaicoEventDetails().sanitized());
  MosaicoEventDetails raw=frameMeta();raw.framePresent=false;
  assertFrameAbsent(raw.sanitized());
 }
 @Test public void frameMetaInvalidAnyFieldDropsWholeMeta(){
  // Tudo ou nada: fonte fora da whitelist, epoch implausivel ou scope
  // invalido apaga a meta inteira, sem derrubar o resto do evento.
  MosaicoEventDetails badSource=frameMeta();badSource.frameSource="PIRATE";
  assertFrameAbsent(badSource.sanitized());
  MosaicoEventDetails lower=frameMeta();lower.frameSource="radar";
  assertFrameAbsent(lower.sanitized());
  MosaicoEventDetails noAt=frameMeta();noAt.frameAtEpochMs=0;
  assertFrameAbsent(noAt.sanitized());
  MosaicoEventDetails future=frameMeta();future.frameAtEpochMs=4102444800001L;
  assertFrameAbsent(future.sanitized());
  MosaicoEventDetails swapped=frameMeta();
  swapped.frameScopeWest=-38;swapped.frameScopeEast=-54;
  assertFrameAbsent(swapped.sanitized());
  MosaicoEventDetails nan=frameMeta();nan.frameScopeNorth=Double.NaN;
  assertFrameAbsent(nan.sanitized());
  MosaicoEventDetails outOfGlobe=frameMeta();outOfGlobe.frameScopeNorth=91;
  assertFrameAbsent(outOfGlobe.sanitized());
  MosaicoEventDetails degenerate=frameMeta();
  degenerate.frameScopeSouth=degenerate.frameScopeNorth;
  assertFrameAbsent(degenerate.sanitized());
 }
 @Test public void frameMetaTextIsCappedAndControlFree(){
  MosaicoEventDetails raw=frameMeta();
  raw.frameScopeName="SUDESTE\nINJETADO";
  StringBuilder credit=new StringBuilder();
  for(int i=0;i<300;i++)credit.append('x');
  raw.frameCredit=credit.toString();
  MosaicoEventDetails details=raw.sanitized();
  assertTrue(details.framePresent);
  assertFalse(details.frameScopeName.contains("\n"));
  assertTrue(details.frameCredit.length()<=160);
 }

 @Test public void marketPacksOnlyRealDollarAndBrentParallel(){
  // Cotacao fresca em relacao ao now injetado (segunda 15h15 BRT):
  // dolar velho da fonte entra FECHADO, coberto pelo teste de domingo.
  long at=1797876900000L;
  BrentQuote brent=new BrentQuote(82.35,83.0,-0.65,-0.78,at,"Yahoo Finance",
   MarketState.unknown(),new double[]{81.0,82.0,82.35});
  DollarQuote dollar=new DollarQuote(5.2345,0.01,0.19,at-60000,"Yahoo Finance",
   MarketState.unknown(),new double[]{5.20,5.2345});
  MosaicoEventDetails d=MosaicoEventDetails.market(brent,dollar,false,1797876900000L).sanitized();
  // So os dois indices reais da fonte atual, arrays paralelos.
  assertEquals(java.util.Arrays.asList("DÓLAR USD/BRL","BRENT"),d.marketLabels);
  assertEquals(java.util.Arrays.asList("R$ 5,2345","US$ 82,35"),d.marketValues);
  assertEquals(java.util.Arrays.asList("+0,19%","-0,78%"),d.marketChanges);
  assertEquals(2,d.marketSeries.size());
  assertEquals("5.2000,5.2345",d.marketSeries.get(0));
  assertEquals("81.0000,82.0000,82.3500",d.marketSeries.get(1));
  assertEquals(at,d.marketAsOfEpochMs);
  assertEquals("Yahoo Finance",d.marketSource);
  // Tarja inferior so COTAÇÕES: ticker sem nenhum valor.
  assertTrue(d.ticker.contains("COTAÇÕES"));
  assertFalse(d.ticker.contains("82"));
  assertFalse(d.ticker.contains("5,23"));
 }

 @Test public void marketClosedBrentStaysBesideOpenDollarOnSunday(){
  // Domingo 19h15 BRT (2026-12-20): cambio ja abriu (19h05), Brent
  // so abre 20h. O ultimo fechamento real de sexta entra rotulado
  // FECHADO ao lado do dolar -- nao some da lateral do L.
  long sunday1915=1797804900000L,fridayClose=1797631170000L;
  BrentQuote brent=new BrentQuote(87.80,null,null,0.10,fridayClose,
   "Yahoo Finance",MarketState.brentRegular(sunday1915));
  DollarQuote dollar=new DollarQuote(5.6522,-0.0142,-0.25,
   sunday1915-900000L,"Yahoo Finance",MarketState.unknown());
  MosaicoEventDetails d=MosaicoEventDetails
   .market(brent,dollar,false,sunday1915).sanitized();
  assertEquals(java.util.Arrays.asList("DÓLAR USD/BRL","BRENT · FECHADO"),
   d.marketLabels);
  assertEquals(java.util.Arrays.asList("R$ 5,6522","US$ 87,80"),
   d.marketValues);
  assertTrue(d.marketContext.contains("última conhecida"));
 }
 @Test public void marketStaleDollarStaysBesideOpenBrentSundayNight(){
  long sunday2115=1797812100000L,dollarAt=1797806700000L;
  BrentQuote brent=new BrentQuote(88.39,null,null,0.67,
   sunday2115-480000L,"Yahoo Finance",MarketState.unknown());
  DollarQuote dollar=new DollarQuote(5.6522,null,-0.25,dollarAt,
   "Yahoo Finance",BrentMonitor.staleDollarState(sunday2115));
  MosaicoEventDetails d=MosaicoEventDetails
   .market(brent,dollar,false,sunday2115).sanitized();
  assertEquals(java.util.Arrays.asList("DÓLAR · FECHADO","BRENT"),
   d.marketLabels);
  assertEquals(java.util.Arrays.asList("R$ 5,6522","US$ 88,39"),
   d.marketValues);
  assertTrue(d.marketContext.contains("última conhecida"));
 }
 @Test public void marketAbsentQuoteAndAbsentSeriesStayAbsent(){
  // Fresca em relacao ao now injetado, como no teste acima.
  long at=1797876900000L;
  // Sem serie da fonte: campo vazio, nunca grafico inventado.
  DollarQuote dollar=new DollarQuote(5.23,null,null,at,"Yahoo Finance");
  MosaicoEventDetails d=MosaicoEventDetails.market(null,dollar,false,1797876900000L).sanitized();
  assertEquals(java.util.Collections.singletonList("DÓLAR USD/BRL"),d.marketLabels);
  assertEquals(java.util.Collections.singletonList(""),d.marketChanges);
  assertEquals(java.util.Collections.singletonList(""),d.marketSeries);
  // Sem cotacao nenhuma: arrays vazios, asOf 0, fonte vazia.
  MosaicoEventDetails empty=MosaicoEventDetails.market(null,null,false).sanitized();
  assertTrue(empty.marketLabels.isEmpty());
  assertTrue(empty.marketValues.isEmpty());
  assertTrue(empty.marketChanges.isEmpty());
  assertTrue(empty.marketSeries.isEmpty());
  assertEquals(0,empty.marketAsOfEpochMs);
  assertEquals("",empty.marketSource);
  // Cotacao invalida nao vira linha.
  BrentQuote bad=new BrentQuote(Double.NaN,null,null,null,at,"Yahoo Finance");
  assertTrue(MosaicoEventDetails.market(bad,null,false).sanitized()
   .marketLabels.isEmpty());
 }
 @Test public void marketSanitizedCapsAndDropsBadRows(){
  MosaicoEventDetails raw=new MosaicoEventDetails();
  for(int i=0;i<9;i++){
   raw.marketLabels.add("INDICE-MUITO-LONGO-QUE-PASSA-DO-TETO-"+i);
   raw.marketValues.add("R$ 1,00");
   raw.marketChanges.add(i==0?"lixo":"+1,00%");
   StringBuilder series=new StringBuilder();
   for(int j=0;j<80;j++){if(j>0)series.append(',');series.append(j);}
   raw.marketSeries.add(series.toString());
  }
  raw.marketLabels.set(1,""); // linha sem rotulo cai inteira
  raw.marketAsOfEpochMs=1700000000000L;
  raw.marketSource="Fonte com nome bem maior que quarenta e oito caracteres aqui";
  MosaicoEventDetails d=raw.sanitized();
  assertTrue(d.marketLabels.size()<=6);
  assertEquals(d.marketLabels.size(),d.marketValues.size());
  assertEquals(d.marketLabels.size(),d.marketChanges.size());
  assertEquals(d.marketLabels.size(),d.marketSeries.size());
  for(String label:d.marketLabels)assertTrue(label.length()<=24);
  for(String value:d.marketValues)assertTrue(value.length()<=24);
  for(String change:d.marketChanges)assertTrue(change.length()<=16);
  for(String series:d.marketSeries)
   assertTrue(series.split(",").length<=48);
  assertEquals("",d.marketChanges.get(0)); // variacao lixo vira ausencia
  assertTrue(d.marketSource.length()<=48);
 }
 @Test public void weatherPacksRealSummary(){
  WeatherForecast.Summary weather=new WeatherForecast.Summary(
   "24°C · sensação 25°C","Ensolarado","Vento 10 km/h","Umidade 60%",
   "agora",1700003600000L,false,"24°","25°","60%","10 km/h","18 km/h",
   "Clear",1700000000000L,1700000000000L);
  MosaicoEventDetails d=MosaicoEventDetails.weather(null,weather,false).sanitized();
  assertEquals("24°",d.weatherTemperatureValue);
  assertEquals("Ensolarado",d.weatherCondition);
  assertEquals("Clear",d.weatherConditionKey);
  assertEquals(1700003600000L,d.weatherExpiresEpochMs);
  assertTrue(d.ticker.contains("TEMPERATURA"));
 }

 @Test public void rainBriefingAndMarketContextSanitized(){
  MosaicoEventDetails raw=new MosaicoEventDetails();
  raw.rainBriefing="Análise real da chuva.\nSegunda frase.";
  raw.marketContext="Contexto sem cotacao nao viaja";
  MosaicoEventDetails d=raw.sanitized();
  // Controle fora, texto inteiro dentro do teto de 800.
  assertEquals("Análise real da chuva. Segunda frase.",d.rainBriefing);
  // Sem linha de mercado real, contexto e ausencia.
  assertEquals("",d.marketContext);
  raw.rainBriefing="x".repeat(900);
  assertEquals(800,raw.sanitized().rainBriefing.length());
  // Com cotacao real, o contexto de sessao viaja (teto 320).
  DollarQuote dollar=new DollarQuote(5.23,null,0.1,1797876900000L,
   "Yahoo Finance");
  MosaicoEventDetails market=MosaicoEventDetails.market(null,dollar,false,1797876900000L)
   .sanitized();
  assertTrue(market.marketContext.contains("USD/BRL"));
  assertTrue(market.marketContext.length()<=320);
  assertEquals("",MosaicoEventDetails.market(null,null,false)
   .sanitized().marketContext);
 }
 @Test public void frameMotionAllOrNothing(){
  MosaicoEventDetails raw=new MosaicoEventDetails();
  raw.framePresent=true;raw.frameAtEpochMs=1700000000000L;
  raw.frameSource="NASA";raw.frameScopeName="SUDESTE";
  raw.frameScopeWest=-58;raw.frameScopeSouth=-35;
  raw.frameScopeEast=-32;raw.frameScopeNorth=-5;
  raw.frameMotionText="Nuvens deslocando-se para leste";
  raw.frameMotionNewerAtEpochMs=1700000000000L;
  raw.frameMotionOlderAtEpochMs=1699999400000L;
  MosaicoEventDetails d=raw.sanitized();
  assertTrue(d.framePresent);
  assertEquals("Nuvens deslocando-se para leste",d.frameMotionText);
  assertEquals(1700000000000L,d.frameMotionNewerAtEpochMs);
  // Quadros desordenados: segmento some, meta do frame fica.
  raw.frameMotionOlderAtEpochMs=1700000600000L;
  d=raw.sanitized();
  assertTrue(d.framePresent);
  assertEquals("",d.frameMotionText);
  assertEquals(0,d.frameMotionNewerAtEpochMs);
 }
 @Test public void seismicPacksIdentityAndWholeCompanionPage(){
  Alert alert=new Alert("USGS:us123456","earthquake","1","M6,8 · Honshu",
   "Profundidade: 28 km · USGS","earthquake",1700000001000L,1700000000000L,true);
  alert.originTime=1699999999000L;
  Alert companion=new Alert("ts-9","tsunami","1","Tsunami · Honshu",
   "Aviso de tsunami","warning",1700000002000L,1700000001500L,true);
  companion.originTime=1700000001400L;
  companion.countryCode="JP";companion.targetArea="Costa de Honshu";
  companion.tsunamiSummary="Ondas de 1 a 3 m";
  companion.revision="Nova estimativa";companion.previousMagnitude=6.5;
  companion.populationSummary="População exposta";
  companion.nearbySummary="Cidades de referência";
  companion.feltSummary="Relatos de percepção";
  alert.companion=companion;
  MosaicoEventDetails d=MosaicoEventDetails.seismic(alert,false,false)
   .sanitized();
  assertEquals("USGS:us123456",d.alertId);
  assertEquals(1699999999000L,d.originTimeEpochMs);
  assertEquals("ts-9",d.companionId);
  assertEquals(1700000002000L,d.companionIssuedAtEpochMs);
  assertEquals(1700000001500L,d.companionEventTimeEpochMs);
  assertEquals(1700000001400L,d.companionOriginTimeEpochMs);
  assertEquals("JP",d.companionCountryCode);
  assertEquals("Costa de Honshu",d.companionTargetArea);
  assertEquals("Ondas de 1 a 3 m",d.companionTsunamiSummary);
  assertEquals("Nova estimativa",d.companionRevision);
  assertEquals(6.5,d.companionPreviousMagnitude,0.001);
  assertEquals("População exposta",d.companionPopulationSummary);
  assertEquals("Cidades de referência",d.companionNearbySummary);
  assertEquals("Relatos de percepção",d.companionFeltSummary);
 }
 @Test public void weatherObservationPacksSeverePotentialLabel(){
  // O overlay mostra o rotulo junto (showPotential); sem ele a
  // observacao no L perdia o rotulo do corpo e do ticker. Rotulo
  // antigo de modelo rebaixa no sanitized (defesa em profundidade).
  MosaicoEventDetails d=MosaicoEventDetails.weatherObservation(
   null,"POTENCIAL SEVERO").sanitized();
  assertEquals("AMBIENTE FAVORÁVEL A TEMPESTADE FORTE · CAPITAL · INGREDIENTE DE MODELO",
   d.stormSeverePotential);
  assertEquals("",MosaicoEventDetails.weatherObservation(null)
   .sanitized().stormSeverePotential);
 }
 @Test public void sanitizedDowngradesOldModelSevereLabel(){
  // Produtor antigo (TV <=1.0.271/celular antigo/fila): titulo,
  // rotulo e ticker de previsao de modelo com "POTENCIAL SEVERO"
  // rebaixam antes do host; o resto do texto fica intacto.
  MosaicoEventDetails raw=new MosaicoEventDetails();
  raw.stormMode="forecast";
  raw.stormTitle="POTENCIAL SEVERO";
  raw.stormSeverePotential="POTENCIAL SEVERO · MODELO ICON · 21:00:00 BRT";
  raw.ticker="POTENCIAL SEVERO · Liberdade · Liberdade · São Paulo – SP"
   +" · ponto do modelo -23,55°, -46,63° · ICON · 21:00:00 BRT"
   +" · Previsão Open-Meteo";
  MosaicoEventDetails d=raw.sanitized();
  assertEquals("AMBIENTE FAVORÁVEL A TEMPESTADE FORTE · CAPITAL · INGREDIENTE DE MODELO",d.stormTitle);
  assertEquals("AMBIENTE FAVORÁVEL A TEMPESTADE FORTE · CAPITAL · INGREDIENTE DE MODELO"
   +" · MODELO ICON · 21:00:00 BRT",d.stormSeverePotential);
  assertTrue(d.ticker.startsWith(
   "AMBIENTE FAVORÁVEL A TEMPESTADE FORTE · CAPITAL · INGREDIENTE DE MODELO"));
  assertTrue(d.ticker.contains("ICON · 21:00:00 BRT"));
  assertFalse(d.ticker.contains("POTENCIAL SEVERO"));
  assertFalse(d.ticker.contains("Liberdade"));
  assertTrue(d.ticker.contains("São Paulo, capital · ponto do modelo"));
  // Nucleo observado: so o rotulo de modelo grudado rebaixa; o
  // texto do nucleo (pico/lugar/movimento) nao muda uma letra.
  MosaicoEventDetails observed=new MosaicoEventDetails();
  observed.stormMode="observed";
  observed.stormSeverePotential="POTENCIAL SEVERO · MODELO ICON";
  observed.ticker="POTENCIAL SEVERO · MODELO ICON"
   +" · NÚCLEO INTENSO OBSERVADO · Liberdade · Pico 55 dBZ";
  MosaicoEventDetails o=observed.sanitized();
  assertEquals("AMBIENTE FAVORÁVEL A TEMPESTADE FORTE · CAPITAL · INGREDIENTE DE MODELO · MODELO ICON",
   o.stormSeverePotential);
  assertTrue(o.ticker.endsWith(
   "NÚCLEO INTENSO OBSERVADO · Liberdade · Pico 55 dBZ"));
  assertFalse(o.ticker.contains("POTENCIAL SEVERO"));
 }
 @Test public void sanitizedKeepsOfficialCivilAlertUntouched(){
  // Alerta oficial Defesa Civil/CAP: a frase dentro da mensagem
  // oficial nao e rotulo de modelo e nao muda.
  long now=1700003600000L;
  String message="Potencial severo de alagamento na Zona Sul."
   +" Emergência: 193.";
  DefesaCivilSp.Notice notice=new DefesaCivilSp.Notice("cap-2",
   "Defesa Civil de São Paulo (SP)",message,"Severe",
   now-600000,now+3600000,"Zona Sul");
  MosaicoEventDetails d=MosaicoEventDetails
   .civil(notice,false,false,false,now).sanitized();
  assertEquals(message,d.message);
  assertTrue(d.ticker.endsWith(message));
 }
}
