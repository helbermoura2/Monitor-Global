package top.monitorglobal.tv;

import static org.junit.Assert.*;
import org.junit.Test;
import java.time.Instant;

public class CivilSourceContextTest {
 @Test public void officialCapShowsIssuerBrasiliaClockAndExpiry(){
  long now=Instant.parse("2026-12-05T19:53:00Z").toEpochMilli();
  DefesaCivilSp.Notice notice=new DefesaCivilSp.Notice("cap-1","Defesa Civil Estadual de Goiás",
   "Chuva forte", "Severe",Instant.parse("2026-12-05T11:22:01Z").toEpochMilli(),
   Instant.parse("2026-12-06T02:59:00Z").toEpochMilli());
  String text=CivilSourceContext.describe(notice,now,false,false,false);
  assertTrue(text.contains("CAP OFICIAL"));
  assertTrue(text.contains(notice.issuer));
  assertTrue(text.contains(" · EMITIDO ÀS 08:22 BRT · "));
  assertFalse(text.contains("EMITIDO HÁ"));
  assertTrue(text.contains("VALIDADE INFORMADA ATÉ 05/12/2026 23:59:00 BRT"));
 }
 @Test public void previousDayKeepsDateAcrossBrasiliaMidnight(){
  long now=Instant.parse("2026-12-06T03:10:00Z").toEpochMilli();
  long sent=Instant.parse("2026-12-06T02:45:00Z").toEpochMilli();
  DefesaCivilSp.Notice notice=new DefesaCivilSp.Notice("cap-2","Emissor oficial",
   "Chuva forte","Severe",sent,now+60_000);
  String text=CivilSourceContext.describe(notice,now,false,false,false);
  assertTrue(text.contains("EMITIDO EM 05/12/2026 ÀS 23:45 BRT"));
  assertFalse(text.contains("EMITIDO HÁ"));
 }
 @Test public void missingOrFutureEmissionStaysUnavailable(){
  long now=Instant.parse("2026-12-05T19:53:00Z").toEpochMilli();
  for(long sent:new long[]{0,now+1}){
   DefesaCivilSp.Notice notice=new DefesaCivilSp.Notice("cap-3","Emissor oficial",
    "Chuva forte","Severe",sent,0);
   String text=CivilSourceContext.describe(notice,now,false,false,false);
   assertTrue(text.contains("HORÁRIO DE EMISSÃO INDISPONÍVEL"));
   assertTrue(text.contains("VALIDADE NÃO INFORMADA"));
  }
 }
 @Test public void phoneRelayIsNeverDescribedAsCapVerified(){
  long now=1800000000000L;
  DefesaCivilSp.Notice notice=new DefesaCivilSp.Notice("phone-1","Celular",
   "Alerta recebido", "Extreme",now-2*60000,now+8*60000);
  String text=CivilSourceContext.describe(notice,now,true,false,false);
  assertTrue(text.contains("ORIGEM CELULAR"));
  assertTrue(text.contains("NÃO VERIFICADO VIA CAP"));
  assertFalse(text.contains("CAP OFICIAL"));
  String replay=CivilSourceContext.describe(notice,now,true,true,false);
  assertTrue(replay.contains("REPLAY HISTÓRICO"));
  assertTrue(replay.contains("ORIGEM CELULAR"));
  assertTrue(replay.contains("NÃO VERIFICADO VIA CAP"));
 }
 @Test public void simulatedPhoneRelayKeepsPhoneProvenance(){
  long now=1800000000000L;
  DefesaCivilSp.Notice notice=new DefesaCivilSp.Notice("phone-demo","Defesa Civil de São Paulo (SP)",
   "Alerta simulado", "Extreme",now-2*60000,now+8*60000);
  String text=CivilSourceContext.describe(notice,now,true,false,true);
  assertTrue(text.contains("SIMULAÇÃO · NÃO É ALERTA REAL"));
  assertTrue(text.contains("ORIGEM CELULAR"));
  assertTrue(text.contains("NÃO VERIFICADO VIA CAP"));
  assertFalse(text.contains("CAP OFICIAL"));
 }
 @Test public void replayAndExpiredValidityRemainExplicit(){
  long now=1800000000000L;
  DefesaCivilSp.Notice notice=new DefesaCivilSp.Notice("cap-old","Defesa Civil Estadual de São Paulo",
   "Aviso antigo", "Severe",now-60*60000,now-5*60000);
  String text=CivilSourceContext.describe(notice,now,false,true,false);
  assertTrue(text.contains("REPLAY HISTÓRICO"));
  assertTrue(text.contains("NÃO É ALERTA ATUAL"));
  assertTrue(text.contains("VALIDADE ENCERRADA EM"));
  assertTrue(text.contains("EMITIDO EM "+BrDates.dateTime(notice.sent)));
  assertFalse(text.contains("EMITIDO HÁ"));
 }
}
