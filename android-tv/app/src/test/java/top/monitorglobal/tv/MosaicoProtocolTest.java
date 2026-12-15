package top.monitorglobal.tv;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.Collections;
/** Fase 0 Argos no Mosaico: decisao de displayMode e regras de ack/fallback. */
public class MosaicoProtocolTest {
 @Test public void civilSevereAndExtremeShrinkInL(){
  assertEquals(MosaicoProtocol.Mode.L,MosaicoProtocol.civilMode("Severe"));
  assertEquals(MosaicoProtocol.Mode.L,MosaicoProtocol.civilMode("Extreme"));
  assertEquals(MosaicoProtocol.Mode.L,MosaicoProtocol.civilMode("extreme"));
  assertEquals(MosaicoProtocol.Mode.NONE,MosaicoProtocol.civilMode("Moderate"));
  assertEquals(MosaicoProtocol.Mode.NONE,MosaicoProtocol.civilMode(null));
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
 @Test public void brazilAndRegionalOverlayWithoutShrinking(){
  assertEquals(MosaicoProtocol.Mode.OVERLAY,
   MosaicoProtocol.alertMode("earthquake","earthquake",3.8,true,false,null,null));
  assertEquals(MosaicoProtocol.Mode.OVERLAY,
   MosaicoProtocol.alertMode("earthquake","earthquake",5.4,false,true,null,null));
  assertTrue(MosaicoProtocol.isBrazil("BR",""));
  assertTrue(MosaicoProtocol.isBrazil("","USGS_BR"));
  assertTrue(MosaicoProtocol.isBrazil(null,"USP"));
  assertFalse(MosaicoProtocol.isBrazil("JP","GEOFON_GLOBAL"));
 }
 @Test public void otherEventsDoNotRedirectInPhaseZero(){
  // Sismo global abaixo de M6 fora do Brasil/regional: overlay atual.
  assertEquals(MosaicoProtocol.Mode.NONE,
   MosaicoProtocol.alertMode("earthquake","earthquake",5.9,false,false,null,null));
  // Tsunami sem warning/threat nao recolhe nem redireciona sozinho.
  for(String state:new String[]{"watch","advisory","ended","noThreat","information","unknown"})
   assertEquals(state,MosaicoProtocol.Mode.NONE,
    MosaicoProtocol.alertMode("tsunami",state,Double.NaN,false,false,null,null));
  assertEquals(MosaicoProtocol.Mode.NONE,
   MosaicoProtocol.alertMode(null,null,Double.NaN,false,false,null,null));
 }
 @Test public void onlyHeavyRainAndStormOverlay(){
  assertEquals(MosaicoProtocol.Mode.OVERLAY,MosaicoProtocol.rainMode("forte",8));
  assertEquals(MosaicoProtocol.Mode.OVERLAY,MosaicoProtocol.rainMode("muito forte",60));
  assertEquals(MosaicoProtocol.Mode.OVERLAY,MosaicoProtocol.rainMode("",7.5));
  assertEquals(MosaicoProtocol.Mode.NONE,MosaicoProtocol.rainMode("moderada",7.4));
  assertEquals(MosaicoProtocol.Mode.NONE,MosaicoProtocol.rainMode("fraca",1));
  assertEquals(MosaicoProtocol.Mode.NONE,MosaicoProtocol.rainMode(null,Double.NaN));
  assertEquals(MosaicoProtocol.Mode.OVERLAY,MosaicoProtocol.stormMode());
 }
 @Test public void ackTimeoutFallsBackOnlyWithoutReceived(){
  long sent=100000L;
  assertFalse(MosaicoProtocol.ackTimedOut(sent,sent+1499,false));
  assertTrue(MosaicoProtocol.ackTimedOut(sent,sent+1500,false));
  assertFalse(MosaicoProtocol.ackTimedOut(sent,sent+60000,true));
 }
 @Test public void doneReasonsDecideFallbackVersusNoOverlay(){
  assertTrue(MosaicoProtocol.doneNeedsFallback("not_watching"));
  assertTrue(MosaicoProtocol.doneNeedsFallback("error"));
  assertFalse(MosaicoProtocol.doneNeedsFallback("dismissed"));
  // Dispensado no Mosaico: nunca mostrar overlay depois.
  assertTrue(MosaicoProtocol.doneSuppressesOverlay("dismissed"));
  assertTrue(MosaicoProtocol.doneSuppressesOverlay("finished"));
  assertTrue(MosaicoProtocol.doneSuppressesOverlay("replaced"));
  assertTrue(MosaicoProtocol.doneSuppressesOverlay("hidden"));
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
 @Test public void fingerprintNormalizationAndTodoFallback(){
  // Constante TODO vazia: vale a verificacao de pacote, sem inventar hash.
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
 }
}
