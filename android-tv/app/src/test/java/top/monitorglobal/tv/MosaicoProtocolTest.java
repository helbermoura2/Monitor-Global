package top.monitorglobal.tv;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.Collections;
/** Fase 0 Argos no Mosaico: decisao de displayMode e regras de ack/fallback. */
public class MosaicoProtocolTest {
 @Test public void civilEverySeverityShrinksInL(){
  // Tudo em L (2026-12-18): qualquer severidade civil recolhe.
  assertEquals(MosaicoProtocol.Mode.L,MosaicoProtocol.civilMode("Severe"));
  assertEquals(MosaicoProtocol.Mode.L,MosaicoProtocol.civilMode("Extreme"));
  assertEquals(MosaicoProtocol.Mode.L,MosaicoProtocol.civilMode("extreme"));
  assertEquals(MosaicoProtocol.Mode.L,MosaicoProtocol.civilMode("Moderate"));
  assertEquals(MosaicoProtocol.Mode.L,MosaicoProtocol.civilMode("Minor"));
  assertEquals(MosaicoProtocol.Mode.L,MosaicoProtocol.civilMode(null));
 }
 @Test public void breakingNewsAndTsunamiWarningShrinkInL(){
  assertEquals(MosaicoProtocol.Mode.L,
   MosaicoProtocol.alertMode("earthquake","earthquake",6.0,false,false,null,null));
  assertEquals(MosaicoProtocol.Mode.L,
   MosaicoProtocol.alertMode("earthquake","earthquake",6.8,false,false,"tsunami","warning"));
  assertEquals(MosaicoProtocol.Mode.L,
   MosaicoProtocol.alertMode("tsunami","warning",Double.NaN,false,false,null,null));
  assertEquals(MosaicoProtocol.Mode.L,
   MosaicoProtocol.alertMode("tsunami","threat",Double.NaN,false,false,null,null));
  // Brasil M6+ tambem e Breaking News: L, nao tarja sobreposta.
  assertEquals(MosaicoProtocol.Mode.L,
   MosaicoProtocol.alertMode("earthquake","earthquake",6.1,true,false,null,null));
 }
 @Test public void brazilAndRegionalShrinkInL(){
  // Brasil e regional tambem em L, na fila serial.
  assertEquals(MosaicoProtocol.Mode.L,
   MosaicoProtocol.alertMode("earthquake","earthquake",3.8,true,false,null,null));
  assertEquals(MosaicoProtocol.Mode.L,
   MosaicoProtocol.alertMode("earthquake","earthquake",5.4,false,true,null,null));
  assertTrue(MosaicoProtocol.isBrazil("BR",""));
  assertTrue(MosaicoProtocol.isBrazil("","USGS_BR"));
  assertTrue(MosaicoProtocol.isBrazil(null,"USP"));
  assertFalse(MosaicoProtocol.isBrazil("JP","GEOFON_GLOBAL"));
 }
 @Test public void everyTsunamiStateAndQuakeShrinksInL(){
  // Tudo em L: sismo abaixo de M6 e todos os estados de tsunami
  // (sem ameaca incluso) recolhem, esperando a vez na fila.
  assertEquals(MosaicoProtocol.Mode.L,
   MosaicoProtocol.alertMode("earthquake","earthquake",5.9,false,false,null,null));
  for(String state:new String[]{"warning","threat","watch","advisory",
      "ended","noThreat","information","unknown"})
   assertEquals(state,MosaicoProtocol.Mode.L,
    MosaicoProtocol.alertMode("tsunami",state,Double.NaN,false,false,null,null));
  assertEquals(MosaicoProtocol.Mode.L,
   MosaicoProtocol.alertMode("earthquake","earthquake",6.8,false,false,"tsunami","noThreat"));
  assertEquals(MosaicoProtocol.Mode.NONE,
   MosaicoProtocol.alertMode(null,null,Double.NaN,false,false,null,null));
  assertEquals(MosaicoProtocol.Mode.L,MosaicoProtocol.summaryMode());
  assertEquals(MosaicoProtocol.Mode.L,MosaicoProtocol.infoMode());
 }
 @Test public void rainTemperatureAndMarketShrinkInL(){
  // Helber 2026-12-16: chuva/temperatura/cotacao pedem squeeze/L
  // como os eventos importantes, nao so chuva forte em overlay.
  assertEquals(MosaicoProtocol.Mode.L,MosaicoProtocol.rainMode("forte",8));
  assertEquals(MosaicoProtocol.Mode.L,MosaicoProtocol.rainMode("muito forte",60));
  assertEquals(MosaicoProtocol.Mode.L,MosaicoProtocol.rainMode("",7.5));
  assertEquals(MosaicoProtocol.Mode.L,MosaicoProtocol.rainMode("moderada",7.4));
  assertEquals(MosaicoProtocol.Mode.L,MosaicoProtocol.rainMode("fraca",1));
  // Sem nivel nem taxa reais nao ha evento: nada inventado.
  assertEquals(MosaicoProtocol.Mode.NONE,MosaicoProtocol.rainMode(null,Double.NaN));
  assertEquals(MosaicoProtocol.Mode.NONE,MosaicoProtocol.rainMode("",Double.NaN));
  assertEquals(MosaicoProtocol.Mode.L,MosaicoProtocol.weatherMode(true));
  assertEquals(MosaicoProtocol.Mode.NONE,MosaicoProtocol.weatherMode(false));
  assertEquals(MosaicoProtocol.Mode.L,MosaicoProtocol.marketMode());
  // Storm tambem em L; cotacao/chuva nao sao criticas
  // (toggle do celular suprime sem ack, como antes).
  assertEquals(MosaicoProtocol.Mode.L,MosaicoProtocol.stormMode());
  assertFalse(MosaicoProtocol.isCritical("market",""));
  assertFalse(MosaicoProtocol.isCritical("weather",""));
  assertFalse(MosaicoProtocol.isCritical("rain","forte"));
 }
 @Test public void ackTimeoutFallsBackOnlyWithoutReceived(){
  long sent=100000L;
  assertFalse(MosaicoProtocol.ackTimedOut(sent,sent+1499,false));
  assertTrue(MosaicoProtocol.ackTimedOut(sent,sent+1500,false));
  assertFalse(MosaicoProtocol.ackTimedOut(sent,sent+60000,true));
 }
 @Test public void watchingLostAfterReceivedWithoutShowingFallsBack(){
  // Defesa 1.0.269 ("Nuvio na frente, ouve alerta, nenhuma
  // tarja"): aceito (ACK_RECEIVED) sem ACK_SHOWING e heartbeat
  // watching=0 = nao exibiu; fallback overlay, sem esperar para
  // sempre. Ja exibindo/terminal/em fallback nao cai de novo;
  // ainda nao aceito segue no timeout de 1500 ms.
  assertTrue(MosaicoProtocol.watchingLostNeedsFallback(true,false,false,false));
  assertFalse(MosaicoProtocol.watchingLostNeedsFallback(true,true,false,false));
  assertFalse(MosaicoProtocol.watchingLostNeedsFallback(true,false,true,false));
  assertFalse(MosaicoProtocol.watchingLostNeedsFallback(true,false,false,true));
  assertFalse(MosaicoProtocol.watchingLostNeedsFallback(false,false,false,false));
 }
 @Test public void immediateSoundOnlyForRealCritical(){
  // Critico real toca uma vez ja na tentativa; demo/simulacao e
  // replay nunca, mesmo com critical ligado no replay civil.
  assertTrue(MosaicoProtocol.immediateCriticalSound(true,false,false));
  assertFalse(MosaicoProtocol.immediateCriticalSound(true,true,false));
  assertFalse(MosaicoProtocol.immediateCriticalSound(true,false,true));
  assertFalse(MosaicoProtocol.immediateCriticalSound(false,false,false));
 }
 @Test public void doneReasonsDecideFallbackVersusNoOverlay(){
  assertTrue(MosaicoProtocol.doneNeedsFallback("not_watching"));
  assertTrue(MosaicoProtocol.doneNeedsFallback("error"));
  assertFalse(MosaicoProtocol.doneNeedsFallback("dismissed"));
  // Dispensado no Mosaico: nunca mostrar overlay depois.
  assertTrue(MosaicoProtocol.doneSuppressesOverlay("dismissed"));
  assertTrue(MosaicoProtocol.doneSuppressesOverlay("finished"));
  // replaced/hidden nao encerram como exibido: reenfileira.
  assertFalse(MosaicoProtocol.doneSuppressesOverlay("replaced"));
  assertFalse(MosaicoProtocol.doneSuppressesOverlay("hidden"));
  assertTrue(MosaicoProtocol.doneNeedsRequeue("replaced"));
  assertTrue(MosaicoProtocol.doneNeedsRequeue("hidden"));
  assertFalse(MosaicoProtocol.doneNeedsRequeue("finished"));
  assertFalse(MosaicoProtocol.doneSuppressesOverlay("not_watching"));
  assertFalse(MosaicoProtocol.doneSuppressesOverlay(null));
 }
 @Test public void channelNeedsFreshHeartbeatAndWatching(){
  long now=100000L;
  assertTrue(MosaicoProtocol.channelAliveWatching(true,true,true,now-12000,now));
  assertFalse(MosaicoProtocol.channelAliveWatching(true,true,true,now-12001,now));
  assertFalse(MosaicoProtocol.channelAliveWatching(true,true,false,now,now));
  assertFalse(MosaicoProtocol.channelAliveWatching(true,false,true,now,now));
  assertFalse(MosaicoProtocol.channelAliveWatching(false,true,true,now,now));
  assertFalse(MosaicoProtocol.channelAliveWatching(true,true,true,0,now));
 }
 @Test public void capabilitiesGateEachMode(){
  assertTrue(MosaicoProtocol.capabilityAllows(
   MosaicoProtocol.CAP_L|MosaicoProtocol.CAP_OVERLAY,MosaicoProtocol.Mode.L));
  assertTrue(MosaicoProtocol.capabilityAllows(
   MosaicoProtocol.CAP_L|MosaicoProtocol.CAP_OVERLAY,MosaicoProtocol.Mode.OVERLAY));
  assertFalse(MosaicoProtocol.capabilityAllows(
   MosaicoProtocol.CAP_OVERLAY,MosaicoProtocol.Mode.L));
  assertFalse(MosaicoProtocol.capabilityAllows(0,MosaicoProtocol.Mode.OVERLAY));
  assertFalse(MosaicoProtocol.capabilityAllows(3,MosaicoProtocol.Mode.NONE));
 }
 @Test public void officialMapBitIsEightAndGatesNoModeAlone(){
  // Fase 3 rodada 1: bit novo no HELLO_ACK, VERSION continua 1 e o bit
  // sozinho nao libera L nem sobreposta (quem libera e CAP_L/CAP_OVERLAY).
  assertEquals(8,MosaicoProtocol.CAP_OFFICIAL_MAP);
  assertEquals(1,MosaicoProtocol.VERSION);
  assertFalse(MosaicoProtocol.capabilityAllows(
   MosaicoProtocol.CAP_OFFICIAL_MAP,MosaicoProtocol.Mode.L));
  assertFalse(MosaicoProtocol.capabilityAllows(
   MosaicoProtocol.CAP_OFFICIAL_MAP,MosaicoProtocol.Mode.OVERLAY));
  int full=MosaicoProtocol.CAP_L|MosaicoProtocol.CAP_OVERLAY
   |MosaicoProtocol.CAP_OFFICIAL_TARJA|MosaicoProtocol.CAP_OFFICIAL_MAP;
  assertTrue(MosaicoProtocol.capabilityAllows(full,MosaicoProtocol.Mode.L));
  assertTrue(MosaicoProtocol.capabilityAllows(full,MosaicoProtocol.Mode.OVERLAY));
 }
 @Test public void lateRainFrameOnlyNewRealFrameNeverOlder(){
  long at=1700000000000L;
  // Primeiro frame real do supplier: sai.
  assertTrue(MosaicoProtocol.lateFrameAccepts(0,"",at,"RADAR"));
  assertTrue(MosaicoProtocol.lateFrameAccepts(0,"",at,"NASA"));
  // Mesmo frame polled de novo: nao reenvia.
  assertFalse(MosaicoProtocol.lateFrameAccepts(at,"RADAR",at,"RADAR"));
  // Radar substituindo satelite no mesmo at: sai (fonte nova).
  assertTrue(MosaicoProtocol.lateFrameAccepts(at,"NASA",at,"RADAR"));
  // Mais novo sai; mais velho nunca (last-good-never-erases).
  assertTrue(MosaicoProtocol.lateFrameAccepts(at,"RADAR",at+600000L,"RADAR"));
  assertFalse(MosaicoProtocol.lateFrameAccepts(at,"RADAR",at-1,"RAINVIEWER"));
  // Sem at/fonte real: ausencia, nao inventa.
  assertFalse(MosaicoProtocol.lateFrameAccepts(0,"",0,"RADAR"));
  assertFalse(MosaicoProtocol.lateFrameAccepts(0,"",at,""));
  assertFalse(MosaicoProtocol.lateFrameAccepts(0,"",at,null));
 }
 @Test public void radarFrameBitIsSixteenAndGatesOnlyTheFrame(){
  // Fase 3 rodada 2: EVENT_FRAME=6, CAP_RADAR_FRAME=16, VERSION segue 1.
  // O bit sozinho nao libera L nem sobreposta; sem o bit, nenhum frame.
  assertEquals(6,MosaicoProtocol.EVENT_FRAME);
  assertEquals(16,MosaicoProtocol.CAP_RADAR_FRAME);
  assertEquals(1,MosaicoProtocol.VERSION);
  assertTrue(MosaicoProtocol.radarFrameAllowed(MosaicoProtocol.CAP_RADAR_FRAME));
  assertTrue(MosaicoProtocol.radarFrameAllowed(
   MosaicoProtocol.CAP_L|MosaicoProtocol.CAP_OVERLAY
   |MosaicoProtocol.CAP_OFFICIAL_TARJA|MosaicoProtocol.CAP_OFFICIAL_MAP
   |MosaicoProtocol.CAP_RADAR_FRAME));
  assertFalse(MosaicoProtocol.radarFrameAllowed(0));
  assertFalse(MosaicoProtocol.radarFrameAllowed(
   MosaicoProtocol.CAP_L|MosaicoProtocol.CAP_OVERLAY
   |MosaicoProtocol.CAP_OFFICIAL_TARJA|MosaicoProtocol.CAP_OFFICIAL_MAP));
  assertFalse(MosaicoProtocol.capabilityAllows(
   MosaicoProtocol.CAP_RADAR_FRAME,MosaicoProtocol.Mode.L));
  assertFalse(MosaicoProtocol.capabilityAllows(
   MosaicoProtocol.CAP_RADAR_FRAME,MosaicoProtocol.Mode.OVERLAY));
 }
 @Test public void fingerprintNormalizationAndEmptyFallback(){
  // Esperado vazio: sem conferencia de fingerprint (so o pacote).
  assertTrue(MosaicoProtocol.fingerprintMatches("",Collections.emptyList()));
  assertTrue(MosaicoProtocol.fingerprintMatches(null,null));
  assertTrue(MosaicoProtocol.fingerprintMatches("AA:BB:cc",
   Arrays.asList("0011","aabbcc")));
  assertFalse(MosaicoProtocol.fingerprintMatches("AA:BB:cc",
   Collections.singletonList("0011")));
  assertFalse(MosaicoProtocol.fingerprintMatches("aabbcc",null));
 }
 @Test public void eventCarriesProtocolFields(){
  MosaicoProtocol.Event event=new MosaicoProtocol.Event("id-1","Titulo","Detalhe",
   "Extreme","civil_defense",MosaicoProtocol.Mode.L,30000,123456789L);
  assertEquals("id-1",event.eventId);
  assertEquals("L",event.displayMode);
  assertEquals(30000,event.durationMs);
  assertEquals(123456789L,event.expiresAtEpochMs);
  assertEquals("OVERLAY",MosaicoProtocol.modeName(MosaicoProtocol.Mode.OVERLAY));
  // Sem detalhes informados: ausencia, nunca null.
  assertNotNull(event.details);
  assertFalse(event.details.demo);
  assertEquals("",event.details.ticker);
 }
 @Test public void wireTitleKeepsPhaseZeroPrefixWithoutOfficialTarja(){
  int beta88=MosaicoProtocol.CAP_L|MosaicoProtocol.CAP_OVERLAY;
  // Beta88 desenha title/detail como vierem: prefixo fica, teste ficticio
  // nunca parece alerta real nela.
  assertEquals("TESTE · M6,8 · Honshu",
   MosaicoProtocol.wireTitle("TESTE · M6,8 · Honshu",true,false,beta88));
  assertEquals("REPLAY · Alerta extremo · Defesa Civil",
   MosaicoProtocol.wireTitle("REPLAY · Alerta extremo · Defesa Civil",false,true,beta88));
  assertEquals("M6,5 → M6,8 · Profundidade: 28 km",
   MosaicoProtocol.wireDetail("M6,5 → M6,8 · Profundidade: 28 km","M6,5 → M6,8",beta88));
 }
 @Test public void wireTitleStripsPrefixOnlyWithOfficialTarjaBit(){
  int official=MosaicoProtocol.CAP_L|MosaicoProtocol.CAP_OVERLAY
   |MosaicoProtocol.CAP_OFFICIAL_TARJA;
  // Tarja oficial monta TESTE FICTICIO/REPLAY e a revisao: prefixo sai
  // uma vez, sem duplicar rotulo.
  assertEquals("M6,8 · Honshu",
   MosaicoProtocol.wireTitle("TESTE · M6,8 · Honshu",true,false,official));
  assertEquals("Alerta extremo · Defesa Civil",
   MosaicoProtocol.wireTitle("REPLAY · Alerta extremo · Defesa Civil",false,true,official));
  assertEquals("Profundidade: 28 km",
   MosaicoProtocol.wireDetail("M6,5 → M6,8 · Profundidade: 28 km","M6,5 → M6,8",official));
  // Sem demo/replay, titulo real comecando igual nao e tocado.
  assertEquals("TESTE · resultado",
   MosaicoProtocol.wireTitle("TESTE · resultado",false,false,official));
  assertEquals("M6,8 · Honshu",
   MosaicoProtocol.wireTitle("M6,8 · Honshu",false,false,official));
  // Bit da tarja nao libera modo nenhum sozinho.
  assertFalse(MosaicoProtocol.capabilityAllows(
   MosaicoProtocol.CAP_OFFICIAL_TARJA,MosaicoProtocol.Mode.L));
  assertFalse(MosaicoProtocol.capabilityAllows(
   MosaicoProtocol.CAP_OFFICIAL_TARJA,MosaicoProtocol.Mode.OVERLAY));
 }
 @Test public void criticalFallbackForTsunamiSevereExtremeCivilAndBreaking(){
  // Fase 2: tarjas desligadas pelo celular, sem confirmacao do Mosaico,
  // so estes ainda caem para o overlay.
  assertTrue(MosaicoProtocol.isCritical("tsunami","warning"));
  assertTrue(MosaicoProtocol.isCritical("tsunami","threat"));
  assertFalse(MosaicoProtocol.isCritical("tsunami","watch"));
  assertFalse(MosaicoProtocol.isCritical("tsunami","advisory"));
  assertTrue(MosaicoProtocol.isCritical("breaking_news","M6.8"));
  assertTrue(MosaicoProtocol.isCritical("civil_defense","Extreme"));
  assertTrue(MosaicoProtocol.isCritical("civil_phone","extreme"));
  assertTrue(MosaicoProtocol.isCritical("civil_replay","Extreme"));
  assertTrue(MosaicoProtocol.isCritical("civil_defense","Severe"));
  assertTrue(MosaicoProtocol.isCritical("civil_phone","severe"));
  assertTrue(MosaicoProtocol.isCritical("civil_phone_replay","Severe"));
  assertFalse(MosaicoProtocol.isCritical("civil_defense","Moderate"));
  assertFalse(MosaicoProtocol.isCritical("earthquake","M5.9"));
  assertFalse(MosaicoProtocol.isCritical("brazil_earthquake","M4.2"));
  assertFalse(MosaicoProtocol.isCritical("regional_earthquake","M5.5"));
  assertFalse(MosaicoProtocol.isCritical("rain","forte"));
  assertFalse(MosaicoProtocol.isCritical("storm_hail","hail"));
  assertFalse(MosaicoProtocol.isCritical(null,null));
  // M6+ com companion tsunami watch continua critico (categoria dobrada).
  assertTrue(MosaicoProtocol.alertCritical("earthquake","earthquake",6.8,"tsunami","watch"));
  assertTrue(MosaicoProtocol.alertCritical("earthquake","earthquake",6.0,null,null));
  assertFalse(MosaicoProtocol.alertCritical("earthquake","earthquake",5.9,"tsunami","watch"));
  assertTrue(MosaicoProtocol.alertCritical("tsunami","warning",Double.NaN,null,null));
 }
 @Test public void seismicRedirectKeepsWholeSlotPlusTailAndExpiryGrace(){
  // Tempo que era no overlay, inteiro tambem em L (slot 20s;
  // regional 15s; pareado slot dobrado 32s sem tail).
  assertEquals(45000,MosaicoProtocol.seismicRedirectDurationMs(20000,25000));
  assertEquals(55000,MosaicoProtocol.seismicRedirectDurationMs(20000,35000));
  assertEquals(65000,MosaicoProtocol.seismicRedirectDurationMs(20000,45000));
  assertEquals(35000,MosaicoProtocol.seismicRedirectDurationMs(20000,15000));
  assertEquals(30000,MosaicoProtocol.seismicRedirectDurationMs(15000,15000));
  assertEquals(32000,MosaicoProtocol.seismicRedirectDurationMs(32000,0));
  assertEquals(20000,MosaicoProtocol.seismicRedirectDurationMs(20000,-1));
  long now=1700000000000L;
  assertEquals(now+45000+60000,
   MosaicoProtocol.seismicRedirectExpiresAtEpochMs(now,45000));
  assertEquals(60000,MosaicoProtocol.SEISMIC_EXPIRY_GRACE_MS);
 }
 @Test public void serialAllLBitIsThirtyTwo(){
  assertEquals(32,MosaicoProtocol.CAPABILITY_SERIAL_ALL_L);
  assertTrue(MosaicoProtocol.serialAllL(
   MosaicoProtocol.CAP_L|MosaicoProtocol.CAPABILITY_SERIAL_ALL_L));
  assertFalse(MosaicoProtocol.serialAllL(MosaicoProtocol.CAP_L));
  // Bit sozinho nao libera modo; ACK_RECEIVED encerra o timeout
  // (demora de SHOWING na fila do host nao cai para overlay).
  assertFalse(MosaicoProtocol.capabilityAllows(
   MosaicoProtocol.CAPABILITY_SERIAL_ALL_L,MosaicoProtocol.Mode.L));
  assertFalse(MosaicoProtocol.ackTimedOut(0,3600000,true));
  // Validade calculada na vez, nao na chegada.
  long turn=1700000000000L;
  assertEquals(turn+55000+60000,
   MosaicoProtocol.expiresAtForTurnEpochMs(turn,55000));
 }
 @Test public void mapSequenceBitIsSixtyFourAndNeedsRadarFrame(){
  assertEquals(1,MosaicoProtocol.VERSION);
  assertEquals(64,MosaicoProtocol.CAP_MAP_SEQUENCE);
  assertEquals(6,MosaicoProtocol.MAX_SEQUENCE_FRAMES);
  int both=MosaicoProtocol.CAP_RADAR_FRAME|MosaicoProtocol.CAP_MAP_SEQUENCE;
  assertTrue(MosaicoProtocol.mapSequenceAllowed(both));
  // Sem qualquer bit: frame unico de hoje, sem sequencia.
  assertFalse(MosaicoProtocol.mapSequenceAllowed(
   MosaicoProtocol.CAP_RADAR_FRAME));
  assertFalse(MosaicoProtocol.mapSequenceAllowed(
   MosaicoProtocol.CAP_MAP_SEQUENCE));
  assertFalse(MosaicoProtocol.mapSequenceAllowed(0));
 }
 @Test public void sequenceAcceptanceIsByIdAndIndexNotClock(){
  java.util.Set<Integer> accepted=new java.util.HashSet<>(
   Arrays.asList(0,1,2));
  // Duplicado exato nao reenvia; indice novo da mesma sequencia entra
  // mesmo sendo frame historico (at menor nao recusa sequencia).
  assertFalse(MosaicoProtocol.sequenceFrameAccepts(
   "seq-1",accepted,"seq-1",1,6));
  assertTrue(MosaicoProtocol.sequenceFrameAccepts(
   "seq-1",accepted,"seq-1",3,6));
  // Sequencia nova substitui a anterior inteira.
  assertTrue(MosaicoProtocol.sequenceFrameAccepts(
   "seq-1",accepted,"seq-2",0,6));
  // Meta invalida descarta so o frame.
  assertFalse(MosaicoProtocol.sequenceFrameAccepts(
   null,null,"seq-1",6,6));
  assertFalse(MosaicoProtocol.sequenceFrameAccepts(
   null,null,"seq-1",0,7));
  assertFalse(MosaicoProtocol.sequenceFrameAccepts(
   null,null,"",0,6));
 }
}
