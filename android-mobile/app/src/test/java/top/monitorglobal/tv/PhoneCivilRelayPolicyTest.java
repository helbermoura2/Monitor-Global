package top.monitorglobal.tv;

import org.junit.Test;
import static org.junit.Assert.*;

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
}
