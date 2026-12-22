package top.monitorglobal.tv;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/** CAP feed updatedAt is time of last change, not a timestamp of the latest successful read. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public class DefesaCivilCapFreshnessTest {
 @Test public void localTvNoticesKeepTheirOneHourLimit(){
  long now=1800000000000L,sent=now-600000L;
  DefesaCivilSp.Notice shortNotice=new DefesaCivilSp.Notice("1","Defesa Civil","Aviso","Severe",sent,sent+3600000,"PARANÁ/PR");
  DefesaCivilSp.Notice longNotice=new DefesaCivilSp.Notice("2","Defesa Civil","Aviso","Extreme",sent,sent+3600001,"PARANÁ/PR");
  assertTrue(MonitorService.eligibleCivil(shortNotice,now,java.util.Collections.emptySet(),false));
  // Teto do Helber: validade total acima do limite não entra.
  assertFalse(MonitorService.eligibleCivil(longNotice,now,java.util.Collections.emptySet(),false));
  assertFalse(MonitorService.eligibleCivil(shortNotice,sent+3600000,java.util.Collections.emptySet(),false));
  BrazilGeoStates states=BrazilGeoStates.load(org.robolectric.RuntimeEnvironment.getApplication());
  assertNotNull(states);
  assertEquals("PR",MonitorService.civilRadarScope(states,"PARANÁ/PR").name);
  assertNull(MonitorService.civilRadarScope(states,"PARANÁ/PR; SANTA CATARINA/SC"));
 }

 @Test public void nationalTvNoticesHonorSixHourLimitAndOfficialExpiry(){
  long issued=1800000000000L,hour=3600000L,now=issued+hour;
  java.util.Set<String> unseen=java.util.Collections.emptySet();
  DefesaCivilSp.Notice manaus=new DefesaCivilSp.Notice("202427/2026","Defesa Civil Nacional",
   "Alagamento","Severe",issued,issued+4*hour+30*60000L,"Manaus/AM");
  DefesaCivilSp.Notice exact=new DefesaCivilSp.Notice("six-hours","Defesa Civil Estadual de Minas Gerais",
   "Aviso extremo","Extreme",issued,issued+6*hour,"Campos Altos/MG");
  DefesaCivilSp.Notice longValidity=new DefesaCivilSp.Notice("over-six","Defesa Civil Nacional",
   "Aviso oficial","Extreme",issued,issued+6*hour+1,"Manaus/AM");
  assertTrue(MonitorService.eligibleCivil(manaus,now,unseen,true));
  assertTrue(MonitorService.eligibleCivil(exact,now,unseen,true));
  // Teto do Helber (20:54): 6h+1ms, 12h e 24h não entram.
  assertFalse(MonitorService.eligibleCivil(longValidity,now,unseen,true));
  assertFalse(MonitorService.eligibleCivil(longValidity,longValidity.expires,unseen,true));
  assertFalse(MonitorService.eligibleCivil(exact,exact.expires,unseen,true));
  assertFalse(MonitorService.eligibleCivil(exact,now,java.util.Collections.singleton(
   exact.issuer+"|"+exact.id+"|"+exact.sent+"@"+exact.expires),true));
 }
 @Test public void officialSevereAndExtremeRemainValidWhenFeedDidNotChangeRecently()throws Exception {
  long now=System.currentTimeMillis();
  JSONArray alerts=new JSONArray()
    .put(notice("Severe",now-2*3600000L,now+3600000L))
    .put(notice("Extreme",now-3600000L,now+1800000L));
  JSONObject body=new JSONObject().put("version",1).put("source",DefesaCivilSp.SOURCE)
   .put("municipality","3550308").put("checkedAt",now-60000L)
   .put("updatedAt",now-5*3600000L).put("alerts",alerts);
  DefesaCivilSp parsed=DefesaCivilSp.parse(body,now);
  assertEquals(2,parsed.notices.size());
  assertTrue(parsed.fresh(now));
  assertEquals("Severe",parsed.notices.get(0).severity);
  assertEquals("Extreme",parsed.notices.get(1).severity);
 }
 @Test public void oldCheckStillRefusedEvenWhenAlertValidityLooksFuture()throws Exception{
  long now=System.currentTimeMillis();
  JSONObject body=new JSONObject().put("version",1).put("source",DefesaCivilSp.SOURCE)
   .put("municipality","3550308").put("checkedAt",now-25*60000L)
   .put("updatedAt",now-3600000L).put("alerts",new JSONArray()
     .put(notice("Extreme",now-3600000L,now+3600000L)));
  try{DefesaCivilSp.parse(body,now);fail("Old checkedAt must be rejected");}
  catch(org.json.JSONException expected){assertTrue(expected.getMessage().contains("defasada"));}
 }
 @Test public void inmetShortHeatWaveEntersQueueOnceLongHeatStaysOut()throws Exception {
  // Fixture: onda de calor Grande Perigo BA/PI/TO com janela curta
  // (4h, dentro do teto de 6h do Helber) entra uma vez; a mesma
  // onda com janela de dias fica fora.
  long now=1800000000000L,hour=3600000L;
  JSONObject alert=new JSONObject().put("id","inmet-4242").put("issuer","INMET")
   .put("message","Onda de Calor. Risco à saúde por exposição prolongada ao calor.")
   .put("area","Bahia, Piauí, Tocantins").put("severity","Extreme")
   .put("sent",now-hour).put("expires",now+3*hour)
   .put("municipalities",new JSONArray().put("Salvador").put("Teresina").put("Palmas"))
   .put("safetyInstructions","Hidrate-se e evite exposição ao sol.");
  JSONObject body=new JSONObject().put("version",1).put("source",DefesaCivilBr.INMET_SOURCE)
   .put("scope","BRASIL").put("checkedAt",now-60000L).put("updatedAt",now-60000L)
   .put("total",1).put("truncated",false).put("alerts",new JSONArray().put(alert));
  DefesaCivilBr parsed=DefesaCivilBr.parse(body,now,DefesaCivilBr.INMET_SOURCE);
  assertEquals(1,parsed.alerts.size());
  DefesaCivilBr.Notice n=parsed.alerts.get(0);
  DefesaCivilSp.Notice notice=new DefesaCivilSp.Notice(n.id,n.issuer,n.message,
   n.severity,n.sent,n.expires,n.area,n.municipalities,n.safetyInstructions);
  assertTrue(MonitorService.eligibleCivil(notice,now,java.util.Collections.emptySet(),true));
  assertFalse(MonitorService.eligibleCivil(notice,now,java.util.Collections.singleton(
   "INMET|inmet-4242|"+notice.sent+"@"+notice.expires),true));
  assertFalse(MonitorService.eligibleCivil(notice,notice.expires,
   java.util.Collections.emptySet(),true));
  DefesaCivilSp.Notice longHeat=new DefesaCivilSp.Notice(notice.id,notice.issuer,
   notice.message,notice.severity,now-10*24*hour,now+2*24*hour,notice.area,
   notice.municipalities,notice.safetyInstructions);
  assertFalse(MonitorService.eligibleCivil(longHeat,now,java.util.Collections.emptySet(),true));
  // Mescla CAP+INMET deduplica pela chave existente.
  DefesaCivilBr merged=DefesaCivilBr.merge(parsed,parsed);
  assertEquals(1,merged.alerts.size());
 }
 private JSONObject notice(String severity,long sent,long expires)throws Exception{
  return new JSONObject().put("id","cap-"+severity).put("issuer","Defesa Civil Estadual De São Paulo")
   .put("message","Aviso oficial de chuva e risco significativo para a capital.")
   .put("severity",severity).put("sent",sent).put("expires",expires);
 }
}