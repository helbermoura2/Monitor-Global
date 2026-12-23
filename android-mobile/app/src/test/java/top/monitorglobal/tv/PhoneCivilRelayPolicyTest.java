package top.monitorglobal.tv;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.Map;

public class PhoneCivilRelayPolicyTest {
 private static final String REAL="Alerta extremo da Defesa Civil. Mensagem pública de risco elevado.";
 @Test public void realSevereAndExtremeAreReadOnlyFromTrustedAndroidOrigins(){
  assertTrue(PhoneCivilRelayPolicy.isLiveCapture("NOTIFICACAO","com.samsung.android.cellbroadcastreceiver",REAL));
  assertTrue(PhoneCivilRelayPolicy.isLiveCapture("ACESSIBILIDADE","com.android.cellbroadcastreceiver.module",
   "Alerta severo da Defesa Civil. Mensagem pública de risco elevado."));
  assertTrue(PhoneCivilRelayPolicy.isLiveCapture("NOTIFICACAO","com.google.android.cellbroadcastreceiver",REAL));
  assertEquals("Extreme",PhoneCivilRelayPolicy.severity(REAL));
  assertFalse(PhoneCivilRelayPolicy.isLiveCapture("NOTIFICACAO","com.android.cellbroadcastreceiverfake",REAL));
 }
 @Test public void realBodiesWithoutBothPhrasesStillForward(){
  // Dialog title supplies the level; body may omit "Defesa Civil".
  String severe="Alerta severo Chuva forte nas zonas oeste e norte. Tem raios e vento. Busque abrigo.";
  assertTrue(PhoneCivilRelayPolicy.isLiveCapture("ACESSIBILIDADE",
   "com.google.android.cellbroadcastreceiver",severe));
  assertEquals("Severe",PhoneCivilRelayPolicy.severity(severe));
  // Body carries Defesa Civil + level word without the exact phrase.
  String civil="Defesa Civil: risco severo de chuva forte. Busque abrigo.";
  assertTrue(PhoneCivilRelayPolicy.isLiveCapture("NOTIFICACAO",
   "com.android.cellbroadcastreceiver",civil));
  // Neither official phrase: never forwards, even from the system.
  assertFalse(PhoneCivilRelayPolicy.isLiveCapture("ACESSIBILIDADE",
   "com.google.android.cellbroadcastreceiver","Chuva forte. Busque abrigo."));
  assertFalse(PhoneCivilRelayPolicy.isLiveCapture("ACESSIBILIDADE",
   "com.google.android.cellbroadcastreceiver","Defesa Civil: chuva forte. Busque abrigo."));
 }
 @Test public void historyAndLocalSimulationsCannotBecomeTvAlerts(){
  assertFalse(PhoneCivilRelayPolicy.isLiveCapture("ACESSIBILIDADE","com.android.settings",REAL));
  assertFalse(PhoneCivilRelayPolicy.isLiveCapture("ACESSIBILIDADE","top.monitorglobal.mobile.dev",REAL));
  assertFalse(PhoneCivilRelayPolicy.isLiveCapture("NOTIFICACAO","com.android.systemui",PhoneCivilRelayPolicy.TEST_TEXT));
  assertFalse(PhoneCivilRelayPolicy.isLiveCapture("MANUAL_TEST","com.android.systemui",REAL));
  assertFalse(PhoneCivilRelayPolicy.isLiveCapture("ACESSIBILIDADE","com.android.cellbroadcastreceiver","Histórico de alertas. "+REAL));
 }
 @Test public void validatesPairCodeAndFreshObservation(){
  assertTrue(PhoneCivilRelayPolicy.validCode("01234567"));
  assertFalse(PhoneCivilRelayPolicy.validCode("01234a67"));
  assertFalse(PhoneCivilRelayPolicy.validCode("1234567"));
  assertTrue(PhoneCivilRelayPolicy.freshObservation(1800000000000L,1800000110000L));
  assertFalse(PhoneCivilRelayPolicy.freshObservation(1800000000000L,1800000110001L));
  assertFalse(PhoneCivilRelayPolicy.freshObservation(1800000000001L,1800000000000L));
  assertTrue(PhoneCivilRelayPolicy.isSupportedPackage("top.monitorglobal.mobile.dev"));
  assertFalse(PhoneCivilRelayPolicy.isSupportedPackage("top.monitorglobal.mobile"));
 }
 private static final String BODY="Alerta extremo Defesa Civil: Chuva extrema em São Paulo, risco de alagamento. Busque abrigo imediatamente.";
 @Test public void curtainChromeDoesNotChangeIdentityOrSentText(){
  String fingerprint=PhoneCivilRelayPolicy.fingerprint(BODY);
  String[] variants={
   "Google · agora Recolher "+BODY,
   "Google · agora mesmo Expandir "+BODY,
   "Google · 0 minutos atrás Recolher "+BODY,
   "Google · 1 minuto atrás Recolher "+BODY,
   "Google · 8 minutos atrás Recolher "+BODY,
   "Google · há 8 min Recolher "+BODY,
   "Google · 1 hora atrás Recolher "+BODY,
   "8 minutos atrás Recolher "+BODY,
   BODY+" Google · 3 minutos atrás Recolher",
   BODY+" Recolher OK",
   "17:03 · Google · 8 minutos atrás Recolher "+BODY,
   // Título repetido e caixa/acento diferentes: mesmo aviso.
   "ALERTA EXTREMO "+BODY,
   BODY.replace("São Paulo","Sao Paulo").replace("imediatamente","imediatamente")
  };
  for(String variant:variants){
   assertEquals(variant,fingerprint,PhoneCivilRelayPolicy.fingerprint(variant));
   String clean=PhoneCivilRelayPolicy.clean(variant);
   assertFalse(clean,clean.contains("Google"));
   assertFalse(clean,clean.contains("Recolher"));
   assertFalse(clean,clean.contains("atrás"));
   assertTrue(clean,clean.contains("risco de alagamento"));
   assertTrue(clean,clean.contains("Busque abrigo imediatamente"));
  }
  assertEquals(BODY,PhoneCivilRelayPolicy.clean("Google · 8 minutos atrás Recolher "+BODY));
 }
 @Test public void substantiveDifferencesStayDistinct(){
  String fingerprint=PhoneCivilRelayPolicy.fingerprint(BODY);
  // Localidade, instrução e severidade distinguem avisos.
  assertNotEquals(fingerprint,PhoneCivilRelayPolicy.fingerprint(BODY.replace("São Paulo","Campinas")));
  assertNotEquals(fingerprint,PhoneCivilRelayPolicy.fingerprint(BODY.replace("Busque abrigo","Evite sair de casa")));
  assertNotEquals(fingerprint,PhoneCivilRelayPolicy.fingerprint(BODY.replace("extremo","severo")));
  // Duração e tempo decorrido substantivos não são chrome.
  String duration="Alerta extremo Defesa Civil: Rio pode transbordar em 1 hora em São Paulo. Busque abrigo.";
  assertNotEquals(PhoneCivilRelayPolicy.fingerprint(duration),
   PhoneCivilRelayPolicy.fingerprint(duration.replace("1 hora","2 horas")));
  String elapsed="Alerta extremo Defesa Civil: Chuva intensa há 30 minutos em São Paulo. Busque abrigo.";
  assertNotEquals(PhoneCivilRelayPolicy.fingerprint(elapsed),
   PhoneCivilRelayPolicy.fingerprint(elapsed.replace("30 minutos","40 minutos")));
  assertTrue(PhoneCivilRelayPolicy.clean(elapsed).contains("há 30 minutos"));
 }
 @Test public void replayZeroToEightMinutesEntersOnlyOnce(){
  long start=1800000000000L;
  String persisted="";
  int entered=0;
  for(int minute=0;minute<=8;minute++){
   String chrome=minute==0?"Google · agora Recolher "
    :"Google · "+minute+(minute==1?" minuto":" minutos")+" atrás Recolher ";
   long now=start+minute*60_000L;
   // Cada releitura relê a memória persistida, como após reiniciar
   // o processo entre um minuto e outro.
   Map<String,PhoneCivilRelayPolicy.Seen> seen=PhoneCivilRelayPolicy.decodeSeen(persisted,now);
   String fingerprint=PhoneCivilRelayPolicy.fingerprint(chrome+BODY);
   if(PhoneCivilRelayPolicy.claimSeen(seen,fingerprint,now)){
    entered++;
    // Ack de consumo da ponte na primeira entrega.
    PhoneCivilRelayPolicy.ackSeen(seen,fingerprint,now);
   }
   persisted=PhoneCivilRelayPolicy.encodeSeen(seen,now);
  }
  assertEquals("replay 0..8 min só entra uma vez",1,entered);
  // Aviso diferente no meio entra, e não apaga a memória do primeiro
  // (o dedupe antigo tinha 1 slot só).
  long later=start+9*60_000L;
  Map<String,PhoneCivilRelayPolicy.Seen> seen=PhoneCivilRelayPolicy.decodeSeen(persisted,later);
  String other=PhoneCivilRelayPolicy.fingerprint(BODY.replace("São Paulo","Campinas"));
  assertTrue(PhoneCivilRelayPolicy.claimSeen(seen,other,later));
  PhoneCivilRelayPolicy.ackSeen(seen,other,later);
  persisted=PhoneCivilRelayPolicy.encodeSeen(seen,later);
  seen=PhoneCivilRelayPolicy.decodeSeen(persisted,later+60_000L);
  assertFalse(PhoneCivilRelayPolicy.claimSeen(seen,
   PhoneCivilRelayPolicy.fingerprint("Google · 10 minutos atrás Recolher "+BODY),later+60_000L));
  // Depois de 6 h o mesmo texto é um aviso novo e entra de novo.
  long afterWindow=start+PhoneCivilRelayPolicy.DEDUPE_WINDOW_MS+1;
  seen=PhoneCivilRelayPolicy.decodeSeen(persisted,afterWindow);
  assertTrue(PhoneCivilRelayPolicy.claimSeen(seen,
   PhoneCivilRelayPolicy.fingerprint(BODY),afterWindow));
 }
 @Test public void claimWithoutAckNeverLosesTheWarning(){
  long start=1800000000000L;
  String fingerprint=PhoneCivilRelayPolicy.fingerprint(BODY);
  Map<String,PhoneCivilRelayPolicy.Seen> seen=PhoneCivilRelayPolicy.decodeSeen("",start);
  assertTrue(PhoneCivilRelayPolicy.claimSeen(seen,fingerprint,start));
  // Releitura concorrente enquanto aguarda ack: não duplica o envio.
  assertFalse(PhoneCivilRelayPolicy.claimSeen(seen,fingerprint,start+30_000L));
  // Envio falhou e liberou o claim: próxima releitura tenta de novo.
  PhoneCivilRelayPolicy.releaseSeen(seen,fingerprint,start);
  assertTrue(PhoneCivilRelayPolicy.claimSeen(seen,fingerprint,start+60_000L));
  // Ack nunca chegou (processo morreu): passado o claim, reenvia.
  assertTrue(PhoneCivilRelayPolicy.claimSeen(seen,fingerprint,
   start+60_000L+PhoneCivilRelayPolicy.PENDING_WINDOW_MS));
  // Release atrasado não apaga claim mais novo nem aviso consumido.
  PhoneCivilRelayPolicy.ackSeen(seen,fingerprint,start+300_000L);
  PhoneCivilRelayPolicy.releaseSeen(seen,fingerprint,start+60_000L);
  assertFalse(PhoneCivilRelayPolicy.claimSeen(seen,fingerprint,start+360_000L));
 }
 @Test public void seenMemoryPrunesAndCaps(){
  long start=1800000000000L;
  Map<String,PhoneCivilRelayPolicy.Seen> seen=PhoneCivilRelayPolicy.decodeSeen("",start);
  for(int i=0;i<PhoneCivilRelayPolicy.DEDUPE_MAX+10;i++)
   PhoneCivilRelayPolicy.ackSeen(seen,String.format("%064x",i),start+i);
  String encoded=PhoneCivilRelayPolicy.encodeSeen(seen,start+1000);
  assertEquals(PhoneCivilRelayPolicy.DEDUPE_MAX,
   PhoneCivilRelayPolicy.decodeSeen(encoded,start+1000).size());
  // Entrada vencida/corrompida não bloqueia aviso novo.
  assertTrue(PhoneCivilRelayPolicy.decodeSeen(encoded,
   start+PhoneCivilRelayPolicy.DEDUPE_WINDOW_MS+1000).isEmpty());
  assertTrue(PhoneCivilRelayPolicy.decodeSeen("lixo;zz:1:a",start).isEmpty());
 }

 @Test public void shadeWithOtherNotificationsExtractsOnlyTheWarning(){
  // Regressão 2026-12-22: a cortina inteira (relógio, ajustes e
  // todas as notificações) virava o "aviso"; cada subconjunto
  // relido tinha fingerprint novo e o SEVERO disparou 5 vezes.
  String body="Defesa Civil: Chuva forte nas Zonas Sul e Oeste de São Paulo. "
   +"Tem raios, vento e condição para granizo. Abrigue-se e ligue 199.";
  java.util.List<String> shade=java.util.Arrays.asList(
   "15:59","Wi-Fi","Bluetooth","Lanterna",
   "WhatsApp","Mãe","Chegou em casa?","15:57",
   "Google","agora","Alerta severo",body,"Recolher",
   "Gmail","Promoção imperdível só hoje, aproveite","15:40",
   "Banco","Compra aprovada no cartão final 1234");
  String extracted=PhoneCivilRelayPolicy.extractAlert(shade);
  assertEquals("Alerta severo "+body,extracted);
  // Cortina relida com outro subconjunto/ordem de alheias: mesmo aviso.
  java.util.List<String> reread=java.util.Arrays.asList(
   "16:00","Google","1 minuto atrás","Alerta severo",body,"Expandir",
   "WhatsApp","Mãe","Chegou em casa?","E o almoço de domingo?");
  assertEquals(PhoneCivilRelayPolicy.fingerprint(extracted),
   PhoneCivilRelayPolicy.fingerprint(PhoneCivilRelayPolicy.extractAlert(reread)));
  // Diálogo do sistema: título, corpo, botão.
  assertEquals(extracted,PhoneCivilRelayPolicy.extractAlert(
   java.util.Arrays.asList("Alerta severo",body,"OK")));
  // Notificação: título + corpo inteiro; resumo/alheia fora.
  assertEquals(extracted,PhoneCivilRelayPolicy.extractAlert(
   java.util.Arrays.asList("Alerta severo",body,"Defesa Civil")));
  // Sem segmento oficial, nada vira aviso; título sozinho também não.
  assertEquals("",PhoneCivilRelayPolicy.extractAlert(
   java.util.Arrays.asList("WhatsApp","Alerta de promoção severo desconto")));
  assertEquals("",PhoneCivilRelayPolicy.extractAlert(
   java.util.Arrays.asList("Google","agora","Alerta severo","Recolher")));
 }
 @Test public void captureVariantsOfSameWarningEnterOnlyOnce(){
  String full="Alerta severo Defesa Civil: Chuva forte nas Zonas Sul e Oeste "
   +"de São Paulo. Tem raios, vento e condição para granizo. Abrigue-se e ligue 199.";
  String truncated="Alerta severo Defesa Civil: Chuva forte nas Zonas Sul e Oeste de São Paulo. Tem raios…";
  String withResidue="Compra aprovada no cartão. "+full+" Promoção imperdível só hoje.";
  long start=1800000000000L;
  Map<String,PhoneCivilRelayPolicy.Seen> seen=PhoneCivilRelayPolicy.decodeSeen("",start);
  assertTrue(PhoneCivilRelayPolicy.claimSeen(seen,
   PhoneCivilRelayPolicy.fingerprint(truncated),
   PhoneCivilRelayPolicy.core(truncated),start));
  PhoneCivilRelayPolicy.ackSeen(seen,PhoneCivilRelayPolicy.fingerprint(truncated),
   PhoneCivilRelayPolicy.core(truncated),start);
  // Persistido e relido: variante inteira e com resíduo não reentram.
  String persisted=PhoneCivilRelayPolicy.encodeSeen(seen,start);
  seen=PhoneCivilRelayPolicy.decodeSeen(persisted,start+60_000L);
  assertFalse(PhoneCivilRelayPolicy.claimSeen(seen,
   PhoneCivilRelayPolicy.fingerprint(full),PhoneCivilRelayPolicy.core(full),start+60_000L));
  assertFalse(PhoneCivilRelayPolicy.claimSeen(seen,
   PhoneCivilRelayPolicy.fingerprint(withResidue),
   PhoneCivilRelayPolicy.core(withResidue),start+120_000L));
  // Outra localidade quebra a contenção: aviso distinto entra.
  String other=full.replace("São Paulo","Campinas");
  assertTrue(PhoneCivilRelayPolicy.claimSeen(seen,
   PhoneCivilRelayPolicy.fingerprint(other),PhoneCivilRelayPolicy.core(other),start+180_000L));
 }
}
