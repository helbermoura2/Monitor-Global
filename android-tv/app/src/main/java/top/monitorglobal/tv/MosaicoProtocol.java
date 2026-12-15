package top.monitorglobal.tv;
import java.util.Locale;
/**
 * Fase 0 do Argos dentro do Mosaico: contrato v1 entre Argos TV (cerebro)
 * e Mosaico TV (tela). Logica pura, sem Android, para teste unitario.
 * Transporte: bound service exportado no Mosaico, Messenger + Bundle.
 */
final class MosaicoProtocol {
 static final String ACTION="br.com.mosaicotv.action.ARGOS_EVENT_SINK";
 static final String MOSAICO_PACKAGE="br.com.mosaicotv";
 static final int VERSION=1;
 static final int HELLO=1,HEARTBEAT=2,SHOW_EVENT=3,HIDE_EVENT=4,BYE=5;
 static final int HELLO_ACK=101,HEARTBEAT_ACK=102,ACK_RECEIVED=103,ACK_SHOWING=104,ACK_DONE=105;
 static final int CAP_L=1,CAP_OVERLAY=2;
 static final long HEARTBEAT_MS=5000L,TTL_MS=12000L,ACK_TIMEOUT_MS=1500L;
 private MosaicoProtocol(){}

 enum Mode { NONE,L,OVERLAY }
 static String modeName(Mode mode){return mode==Mode.L?"L":mode==Mode.OVERLAY?"OVERLAY":"NONE";}
 static boolean capabilityAllows(int capabilities,Mode mode){
  if(mode==Mode.L)return (capabilities&CAP_L)!=0;
  if(mode==Mode.OVERLAY)return (capabilities&CAP_OVERLAY)!=0;
  return false;
 }

 /** Defesa Civil: somente SEVERO/EXTREMO recolhe em L. */
 static Mode civilMode(String severity){
  return "Severe".equalsIgnoreCase(severity)||"Extreme".equalsIgnoreCase(severity)?Mode.L:Mode.NONE;
 }
 /**
  * Sismo/tsunami da fila principal e regional.
  * L: tsunami warning/threat (proprio ou companion) e Breaking News M6+.
  * OVERLAY: sismo no Brasil e regional M5,0-5,9. O resto nao redireciona
  * nesta fase (overlay atual do Argos), incluindo tsunami watch/advisory/
  * ended/noThreat sem sismo M6+ associado.
  */
 static Mode alertMode(String kind,String state,double magnitude,boolean brazil,boolean regional,
                       String companionKind,String companionState){
  if(isTsunamiL(kind,state)||isTsunamiL(companionKind,companionState))return Mode.L;
  if("earthquake".equals(kind)&&Double.isFinite(magnitude)&&magnitude>=6.0)return Mode.L;
  if(regional&&"earthquake".equals(kind))return Mode.OVERLAY;
  if(brazil&&"earthquake".equals(kind))return Mode.OVERLAY;
  return Mode.NONE;
 }
 private static boolean isTsunamiL(String kind,String state){
  return "tsunami".equals(kind)&&("warning".equals(state)||"threat".equals(state));
 }
 static boolean isBrazil(String countryCode,String catalog){
  return "BR".equalsIgnoreCase(countryCode)||"USGS_BR".equalsIgnoreCase(catalog)
   ||"USP".equalsIgnoreCase(catalog);
 }
 /** Chuva forte: mesma escala de RainForecast.intensity (forte a partir de 7,5 mm/h). */
 static Mode rainMode(String level,double rate){
  if("forte".equalsIgnoreCase(level)||"muito forte".equalsIgnoreCase(level))return Mode.OVERLAY;
  return Double.isFinite(rate)&&rate>=7.5?Mode.OVERLAY:Mode.NONE;
 }
 /** Storm/granizo (hail, potencial severo, observacao, nucleo) sobrepoe sem recolher. */
 static Mode stormMode(){return Mode.OVERLAY;}

 /** Canal vivo e assistindo: heartbeat ack dentro do TTL. */
 static boolean channelAliveWatching(boolean bound,boolean helloAck,boolean watching,
                                     long lastHeartbeatAckUptime,long nowUptime){
  return bound&&helloAck&&watching&&lastHeartbeatAckUptime>0
   &&nowUptime-lastHeartbeatAckUptime<=TTL_MS;
 }
 /** Sem ACK_RECEIVED no prazo: fallback overlay, sem perder o evento. */
 static boolean ackTimedOut(long sentUptime,long nowUptime,boolean received){
  return !received&&nowUptime-sentUptime>=ACK_TIMEOUT_MS;
 }
 /** ACK_DONE que exige fallback overlay (evento nao foi exibido no Mosaico). */
 static boolean doneNeedsFallback(String reason){
  return "not_watching".equals(reason)||"error".equals(reason);
 }
 /**
  * ACK_DONE que encerra sem overlay depois: finished (exibiu o tempo todo),
  * dismissed (usuario dispensou no Mosaico), replaced/hidden (preemptado).
  */
 static boolean doneSuppressesOverlay(String reason){
  return "finished".equals(reason)||"dismissed".equals(reason)
   ||"replaced".equals(reason)||"hidden".equals(reason);
 }
 /**
  * Fingerprint SHA-256 do certificado, normalizado (sem dois-pontos/espacos,
  * minusculo). Esperado vazio = TODO conhecido: vale so a verificacao de
  * pacote, nunca um fingerprint inventado.
  */
 static boolean fingerprintMatches(String expected,Iterable<String> actual){
  String wanted=normalizeFingerprint(expected);
  if(wanted.isEmpty())return true;
  if(actual==null)return false;
  for(String candidate:actual)if(wanted.equals(normalizeFingerprint(candidate)))return true;
  return false;
 }
 static String normalizeFingerprint(String value){
  if(value==null)return "";
  return value.replace(":","").replace(" ","").trim().toLowerCase(Locale.ROOT);
 }

 /** Evento redirecionado; os campos sao exatamente os do Bundle SHOW_EVENT. */
 static final class Event {
  final String eventId,title,detail,severity,category,displayMode;
  final long durationMs,expiresAtEpochMs;
  Event(String eventId,String title,String detail,String severity,String category,
        Mode mode,long durationMs,long expiresAtEpochMs){
   this.eventId=eventId==null?"":eventId;
   this.title=title==null?"":title;
   this.detail=detail==null?"":detail;
   this.severity=severity==null?"":severity;
   this.category=category==null?"":category;
   this.displayMode=modeName(mode);
   this.durationMs=Math.max(0,durationMs);
   this.expiresAtEpochMs=expiresAtEpochMs;
  }
 }
}
