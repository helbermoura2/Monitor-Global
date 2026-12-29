package top.monitorglobal.tv;
import java.util.Locale;
/**
 * Fase 0/1 do Argos dentro do Mosaico: contrato v1 entre Argos TV (cerebro)
 * e Mosaico TV (tela). Logica pura, sem Android, para teste unitario.
 * Transporte: bound service exportado no Mosaico, Messenger + Bundle.
 * Fase 1 (tarja oficial): VERSION continua 1 e handshake/ack/fallback/
 * anti-dupla nao mudam; o SHOW_EVENT ganha campos opcionais
 * (MosaicoEventDetails, sempre enviados, beta88 ignora) e o HELLO_ACK
 * pode anunciar o bit CAP_OFFICIAL_TARJA quando a fachada do core esta
 * no APK do Mosaico.
 * Fase 3 rodada 1 (mapa oficial na coluna do L, SEM ducking: o volume do
 * canal nao abaixa): VERSION continua 1; o SHOW_EVENT ganha os campos
 * opcionais do mapa (mapJson, companion com lat/lon/magnitude/
 * profundidade/mapJson, provider/catalog/officialEventId/aliases
 * saneados) e o HELLO_ACK pode anunciar CAP_OFFICIAL_MAP quando o mapa
 * do core esta no APK do Mosaico. Mosaico antigo ignora os campos.
 * Fase 3 rodada 2 (radar civil na lateral do L + inset storm, SEM
 * ducking) + pendencia chuva: VERSION continua 1; SHOW_EVENT ganha a
 * meta opcional do frame (MosaicoEventDetails.frame*) e, so quando o
 * HELLO_ACK anuncia CAP_RADAR_FRAME, o EVENT_FRAME leva o JPEG do
 * frame real (teto 256 KB). Chuva: frameExpected reserva o inset e o
 * EVENT_FRAME pode chegar tarde, quando o supplier vivo entrega o
 * frame real, com a meta dele. Mosaico antigo nunca recebe
 * EVENT_FRAME; falha de frame nunca afeta ack/fallback/narracao.
 * Cotacao/chuva/temperatura no L (Helber, 2026-12-16): cotacao e
 * chuva/temperatura pedem squeeze/L como os eventos importantes
 * (toggle de recolher do Mosaico e fallback overlay sem ack valem
 * igual; narracao/ack/fila/anti-repeticao/som inalterados, sem
 * ducking). SHOW_EVENT ganha os campos opcionais de mercado
 * (marketLabels/Values/Changes/Series paralelos, marketAsOf,
 * marketSource; so dado real, ausencia honesta) e os campos de
 * tempo do boletim; a tarja inferior de cotacao no redirect e so
 * "COTAÇÕES" (variante minima do core), os valores vao na lateral.
 * Chuva/temperatura: nenhum efeito de tela toda; a animacao fica
 * contida na lateral com o frame radar/satelite do EVENT_FRAME.
 * Sismo vivo no L (Helber, 2026-12-18): estar em L nao encurta
 * nada -- durationMs do sismo redirecionado e o slot da tarja +
 * tail do overlay inteiro (SeismicInsetModel.tail: M6 +25s,
 * M7 +35s, M8 +45s, demais +15s; pareado/tsunami tail 0), igual
 * ao tempo que era no overlay. expiresAtEpochMs e validade
 * separada (agora + durationMs + 60s): latencia de entrega nao
 * come tempo de tela; quem ancora a contagem e a exibicao, com
 * durationMs inteiro. SHOW_EVENT ganha seismicMmi opcional
 * (MMI estimado no epicentro, modelo Gen2 do core; NaN =
 * ausencia) e os resumos reais do rodape sismico
 * (population/nearby/felt), para a tarja no L nao perder
 * informacao que o overlay mostra.
 */
final class MosaicoProtocol {
 static final String ACTION="br.com.mosaicotv.action.ARGOS_EVENT_SINK";
 static final String MOSAICO_PACKAGE="br.com.mosaicotv";
 static final int VERSION=1;
 static final int HELLO=1,HEARTBEAT=2,SHOW_EVENT=3,HIDE_EVENT=4,BYE=5,EVENT_FRAME=6;
 static final int HELLO_ACK=101,HEARTBEAT_ACK=102,ACK_RECEIVED=103,ACK_SHOWING=104,ACK_DONE=105;
 static final int CAP_L=1,CAP_OVERLAY=2,CAP_OFFICIAL_TARJA=4,CAP_OFFICIAL_MAP=8,
  CAP_RADAR_FRAME=16;
 /** Host aceita EVENT_FRAME repetido (sequencia do mapa animado). */
 static final int CAP_MAP_SEQUENCE=64;
 /** Teto da fila de frames da sequencia (produtor e host). */
 static final int MAX_SEQUENCE_FRAMES=6;
 /**
  * Host com fila serial FIFO sem teto e tudo em L (regra do Helber,
  * 2026-12-18). Com o bit, ACK_RECEIVED = aceito/enfileirado (nao
  * implica exibicao), ACK_SHOWING so na exibicao real e ACK_DONE no
  * fim do tempo inteiro. O Argos NAO cai para overlay por demora de
  * ACK_SHOWING depois de ACK_RECEIVED enquanto o host declara
  * watching=1: o evento esta na fila do host esperando a vez, e o
  * som/narracao esperam o SHOWING. Excecao de defesa (1.0.269,
  * defeito "Nuvio na frente, ouve alerta, nenhuma tarja"): se o
  * heartbeat passar a declarar watching=0 com evento aceito ainda
  * sem ACK_SHOWING, ele nao esta exibindo nem vai exibir -- cai
  * para o fallback overlay em vez de esperar para sempre, e um
  * ACK_SHOWING tardio depois do fallback e ignorado (anti-dupla).
  */
 static final int CAPABILITY_SERIAL_ALL_L=32;
 static boolean serialAllL(int capabilities){
  return (capabilities&CAPABILITY_SERIAL_ALL_L)!=0;
 }
 /** EVENT_FRAME so sai com o bit anunciado; o bit sozinho nao libera modo. */
 static boolean radarFrameAllowed(int capabilities){
  return (capabilities&CAP_RADAR_FRAME)!=0;
 }
 /**
  * Sequencia so sai com CAP_MAP_SEQUENCE E CAP_RADAR_FRAME: sem
  * qualquer um dos bits o host recebe o frame unico de hoje.
  */
 static boolean mapSequenceAllowed(int capabilities){
  return radarFrameAllowed(capabilities)
   &&(capabilities&CAP_MAP_SEQUENCE)!=0;
 }
 /**
  * Aceitacao de frame de sequencia por (sequenceId,index): meta
  * valida e identidade nova para o evento. Frame historico com at
  * menor que o exibido NAO e recusado (quem recusa at menor e o
  * frame unico tardio, lateFrameAccepts). Duplicado exato do ja
  * aceito nao reenvia; sequenceId novo substitui a sequencia.
  */
 static boolean sequenceFrameAccepts(String acceptedSequenceId,
     java.util.Set<Integer> acceptedIndexes,String sequenceId,
     int frameIndex,int frameCount){
  if(!MapSequencePlan.sequenceMetaValid(sequenceId,frameIndex,frameCount))
   return false;
  if(!sequenceId.equals(acceptedSequenceId))return true;
  return acceptedIndexes==null||!acceptedIndexes.contains(frameIndex);
 }
 /**
  * Frame tardio da chuva (supplier vivo): so sai frame novo de verdade
  * e nunca mais velho que o ja enviado (last-good-never-erases, mesma
  * regra do painel/core). Mesmo at+fonte = mesmo frame, nao reenvia;
  * mesmo at de outra fonte (radar substituindo satelite) sai.
  */
 static boolean lateFrameAccepts(long lastAt,String lastSource,
                                 long at,String source){
  if(at<=0||source==null||source.isEmpty())return false;
  if(lastAt<=0)return true;
  if(at<lastAt)return false;
  return at>lastAt||!source.equals(lastSource);
 }
 static final long HEARTBEAT_MS=5000L,TTL_MS=12000L,ACK_TIMEOUT_MS=1500L;
 /** Folga de validade do evento sismico alem do slot inteiro. */
 static final long SEISMIC_EXPIRY_GRACE_MS=60000L;
 private MosaicoProtocol(){}

 /**
  * Tempo de tela do sismo redirecionado: slot da tarja + tail do
  * overlay, inteiro, tambem em L (Helber: "Como esta em L nao
  * importa, tem que ter o tempo"). tail vem de
  * SeismicInsetModel.tail (M6 +25s, M7 +35s, M8 +45s, demais
  * +15s; pareado/tsunami 0). Nunca encurta o slot.
  */
 static long seismicRedirectDurationMs(long slotMs,long tailMs){
  return Math.max(0,slotMs)+Math.max(0,tailMs);
 }
 /**
  * Validade no fio separada do slot: agora + duracao inteira +
  * folga. A latencia entre montar o evento e exibir nao come
  * tempo de tela; a contagem ancora na exibicao.
  */
 static long seismicRedirectExpiresAtEpochMs(long nowEpochMs,long durationMs){
  return nowEpochMs+Math.max(0,durationMs)+SEISMIC_EXPIRY_GRACE_MS;
 }

 enum Mode { NONE,L,OVERLAY }
 static String modeName(Mode mode){return mode==Mode.L?"L":mode==Mode.OVERLAY?"OVERLAY":"NONE";}
 static boolean capabilityAllows(int capabilities,Mode mode){
  if(mode==Mode.L)return (capabilities&CAP_L)!=0;
  if(mode==Mode.OVERLAY)return (capabilities&CAP_OVERLAY)!=0;
  return false;
 }

 /**
  * Defesa Civil: TODA severidade recolhe em L (regra do Helber,
  * 2026-12-18: tudo entra em L). Overlay so como fallback quando o
  * L e impossivel (sem ack/host ausente, toggle desligado).
  */
 static Mode civilMode(String severity){
  return Mode.L;
 }
 /**
  * Sismo/tsunami da fila principal e regional: TUDO em L (regra do
  * Helber, 2026-12-18). Todos os estados de tsunami (warning,
  * threat, watch, advisory, ended, noThreat/sem ameaca,
  * information, unknown), Brasil de qualquer magnitude, regional
  * M5,0-5,9 e Breaking News M6+ recolhem em L, na fila serial.
  * NONE so para kind que nao e sismo nem tsunami (nada a exibir).
  * Overlay so como fallback quando o L e impossivel.
  */
 static Mode alertMode(String kind,String state,double magnitude,boolean brazil,boolean regional,
                       String companionKind,String companionState){
  if("earthquake".equals(kind)||"tsunami".equals(kind))return Mode.L;
  if("tsunami".equals(companionKind)||"earthquake".equals(companionKind))
   return Mode.L;
  return Mode.NONE;
 }
 private static boolean isTsunamiL(String kind,String state){
  return "tsunami".equals(kind)&&("warning".equals(state)||"threat".equals(state));
 }
 /**
  * Critico de verdade (Fase 2): mesmo sem confirmacao do Mosaico e com as
  * tarjas da TV desligadas pelo celular, ainda cai para o overlay.
  * Tsunami warning/threat, Defesa Civil SEVERO e EXTREMO (CAP e
  * cell broadcast do celular: requisito duro, nunca suprimido nem
  * perdido -- sem confirmacao do L cai para o overlay) e Breaking
  * News M6+ (categoria breaking_news so nasce de sismo M6+ ou
  * tsunami L). Demo/simulacao nao e critica: quem monta o evento
  * civil passa critical=false para teste ficticio.
  */
 static boolean isCritical(String category,String severity){
  if("tsunami".equals(category))
   return "warning".equals(severity)||"threat".equals(severity);
  if("breaking_news".equals(category))return true;
  return category!=null&&category.startsWith("civil")
   &&("Extreme".equalsIgnoreCase(severity==null?"":severity)
    ||"Severe".equalsIgnoreCase(severity==null?"":severity));
 }
 /** Critico a partir do alerta real: tsunami warning/threat (proprio ou
  * companion) ou sismo M6+ (mesmo com companion tsunami watch). */
 static boolean alertCritical(String kind,String state,double magnitude,
                              String companionKind,String companionState){
  return isTsunamiL(kind,state)||isTsunamiL(companionKind,companionState)
   ||"earthquake".equals(kind)&&Double.isFinite(magnitude)&&magnitude>=6.0;
 }
 static boolean isBrazil(String countryCode,String catalog){
  return "BR".equalsIgnoreCase(countryCode)||"USGS_BR".equalsIgnoreCase(catalog)
   ||"USP".equalsIgnoreCase(catalog);
 }
 /**
  * Chuva exibida pede squeeze/L (Helber, 2026-12-16), nao so a forte:
  * quem decide exibir e o RainMonitor (elegibilidade/anti-repeticao
  * inalterados); aqui so o modo. Sem nivel nem taxa reais nao ha
  * evento de chuva: NONE (overlay atual decide, nada inventado).
  */
 static Mode rainMode(String level,double rate){
  if(level!=null&&!level.trim().isEmpty())return Mode.L;
  return Double.isFinite(rate)?Mode.L:Mode.NONE;
 }
 /** Boletim de temperatura exibido pede squeeze/L, idem chuva. */
 static Mode weatherMode(boolean hasWeather){
  return hasWeather?Mode.L:Mode.NONE;
 }
 /**
  * Cotacao exibida pede squeeze/L estilo CNN Money: tarja inferior
  * so "COTAÇÕES", painel de valores na lateral. Sem cotacao real
  * nenhuma os arrays vao vazios (ausencia honesta), nunca valor
  * inventado para preencher a lateral.
  */
 static Mode marketMode(){return Mode.L;}
 /** Storm/granizo (hail, potencial severo, observacao, nucleo):
  *  tambem em L, na fila serial (tudo em L, 2026-12-18). */
 static Mode stormMode(){return Mode.L;}
 /** Resumo diario/previsao/voz/satelite/cotacao pendente: em L. */
 static Mode summaryMode(){return Mode.L;}
 static Mode infoMode(){return Mode.L;}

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
 /**
  * Defesa 1.0.269: heartbeat declarou watching=0 (host fora da
  * frente/nao assistindo) com evento ja aceito (ACK_RECEIVED) e
  * ainda sem ACK_SHOWING. Aceito nao e exibido: sem watching o
  * SHOWING nao vem, entao o evento cai para o fallback overlay
  * (toggle/critico decidem no Banner, como hoje) em vez de
  * esperar para sempre com som/narracao refens do ack. Evento ja
  * exibindo (showing), terminal ou ja em fallback nao cai de novo.
  */
 static boolean watchingLostNeedsFallback(boolean received,boolean showing,
                                          boolean terminal,boolean fallbackSent){
  return received&&!showing&&!terminal&&!fallbackSent;
 }
 /**
  * Som imediato do critico real (severo/extremo cell/CAP, tsunami
  * warning/threat, Breaking M6+): toca uma unica vez ja na
  * tentativa de exibicao, na vez da fila serial, sem esperar o
  * ACK_SHOWING; a tarja vem logo em seguida pelo caminho que
  * confirmar (L ou overlay) e a narracao so na exibicao real,
  * sem som duplicado na confirmacao. Demo/simulacao e replay
  * nunca sao criticos de verdade para o som imediato, mesmo com
  * event.critical ligado pelo caminho do replay civil. Nao
  * critico: som e narracao so na exibicao confirmada, como hoje.
  */
 static boolean immediateCriticalSound(boolean critical,boolean demo,
                                       boolean replay){
  return critical&&!demo&&!replay;
 }
 /** ACK_DONE que exige fallback overlay (evento nao foi exibido no Mosaico). */
 static boolean doneNeedsFallback(String reason){
  return "not_watching".equals(reason)||"error".equals(reason);
 }
 /**
  * ACK_DONE que encerra sem overlay depois: finished (exibiu o
  * tempo inteiro) e dismissed (usuario dispensou no Mosaico).
  * replaced/hidden NAO encerram como exibido: na fila serial nada
  * atropela, entao se o host devolver isso o evento nao teve o
  * tempo inteiro e volta para a fila (doneNeedsRequeue).
  */
 static boolean doneSuppressesOverlay(String reason){
  return "finished".equals(reason)||"dismissed".equals(reason);
 }
 /** ACK_DONE que exige reenfileirar: nao exibiu o tempo inteiro. */
 static boolean doneNeedsRequeue(String reason){
  return "replaced".equals(reason)||"hidden".equals(reason);
 }
 /**
  * Validade no fio calculada NA VEZ (quando o evento sai da fila
  * serial para o host), nao na chegada: espera na fila nao vence
  * o evento. Duracao inteira + folga, igual ao sismo.
  */
 static long expiresAtForTurnEpochMs(long nowEpochMs,long durationMs){
  return nowEpochMs+Math.max(0,durationMs)+SEISMIC_EXPIRY_GRACE_MS;
 }
 /**
  * Fingerprint SHA-256 do certificado, normalizado (sem dois-pontos/espacos,
  * minusculo). Esperado vazio = sem conferencia de fingerprint (so pacote).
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

 /**
  * Titulo como vai no fio. Decisao Fase 1: o Banner monta title/detail
  * como na Fase 0 (prefixo TESTE/REPLAY no titulo, revisao no detalhe),
  * porque a beta88 desenha title/detail como vierem e um teste ficticio
  * nunca pode parecer alerta real nela. Com demo/replay booleanos e o
  * bit CAP_OFFICIAL_TARJA anunciado, a tarja oficial monta os rotulos
  * dela (TESTE FICTICIO/REPLAY no cabecalho, revisao a partir do campo
  * revision): ai o prefixo sai aqui, uma vez, para nao duplicar. Sem o
  * bit, vai exatamente como na Fase 0.
  */
 static String wireTitle(String title,boolean demo,boolean replay,int capabilities){
  String value=title==null?"":title;
  if((capabilities&CAP_OFFICIAL_TARJA)==0)return value;
  if(demo&&value.startsWith("TESTE · "))return value.substring("TESTE · ".length());
  if(replay&&value.startsWith("REPLAY · "))return value.substring("REPLAY · ".length());
  return value;
 }
 /** Detalhe como vai no fio: idem, prefixo de revisao so sem tarja oficial. */
 static String wireDetail(String detail,String revision,int capabilities){
  String value=detail==null?"":detail;
  if((capabilities&CAP_OFFICIAL_TARJA)==0)return value;
  if(revision!=null&&!revision.isEmpty()&&value.startsWith(revision+" · "))
   return value.substring(revision.length()+3);
  return value;
 }

 /** Evento redirecionado; os campos sao exatamente os do Bundle SHOW_EVENT. */
 static final class Event {
  final String eventId,title,detail,severity,category,displayMode;
  /** Critico calculado do objeto real no chamador (nao parsear categoria). */
  final boolean critical;
  final long durationMs;
  /** Recalculado na vez, no envio ao host (espera nao vence). */
  long expiresAtEpochMs;
  /** Campos opcionais da tarja oficial (Fase 1); nunca null. */
  final MosaicoEventDetails details;
  Event(String eventId,String title,String detail,String severity,String category,
        Mode mode,long durationMs,long expiresAtEpochMs){
   this(eventId,title,detail,severity,category,mode,durationMs,expiresAtEpochMs,null);
  }
  Event(String eventId,String title,String detail,String severity,String category,
        Mode mode,long durationMs,long expiresAtEpochMs,MosaicoEventDetails details){
   this(eventId,title,detail,severity,category,mode,durationMs,expiresAtEpochMs,details,
    isCritical(category,severity));
  }
  Event(String eventId,String title,String detail,String severity,String category,
        Mode mode,long durationMs,long expiresAtEpochMs,MosaicoEventDetails details,
        boolean critical){
   this.eventId=eventId==null?"":eventId;
   this.title=title==null?"":title;
   this.detail=detail==null?"":detail;
   this.severity=severity==null?"":severity;
   this.category=category==null?"":category;
   this.displayMode=modeName(mode);
   this.durationMs=Math.max(0,durationMs);
   this.expiresAtEpochMs=expiresAtEpochMs;
   this.details=details==null?new MosaicoEventDetails():details;
   this.critical=critical;
  }
 }
}
