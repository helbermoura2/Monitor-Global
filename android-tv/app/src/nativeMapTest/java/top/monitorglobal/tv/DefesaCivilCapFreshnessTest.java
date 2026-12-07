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
  DefesaCivilSp.Notice tooLong=new DefesaCivilSp.Notice("over-six","Defesa Civil Nacional",
   "Aviso oficial","Extreme",issued,issued+6*hour+1,"Manaus/AM");
  assertTrue(MonitorService.eligibleCivil(manaus,now,unseen,true));
  assertTrue(MonitorService.eligibleCivil(exact,now,unseen,true));
  assertFalse(MonitorService.eligibleCivil(tooLong,now,unseen,true));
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
 private JSONObject notice(String severity,long sent,long expires)throws Exception{
  return new JSONObject().put("id","cap-"+severity).put("issuer","Defesa Civil Estadual De São Paulo")
   .put("message","Aviso oficial de chuva e risco significativo para a capital.")
   .put("severity",severity).put("sent",sent).put("expires",expires);
 }
}