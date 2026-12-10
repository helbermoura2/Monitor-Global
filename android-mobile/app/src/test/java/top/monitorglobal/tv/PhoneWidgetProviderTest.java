package top.monitorglobal.tv;

import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;
import org.junit.Test;
import static org.junit.Assert.*;

public class PhoneWidgetProviderTest {
 private Alert quake(String id,double magnitude,long at){
  Alert a=new Alert(id,"earthquake","1","M"+magnitude+" · Local","","earthquake",at,at,false);
  a.magnitude=magnitude;a.originLatitude=0;a.originLongitude=0;
  return a;
 }
 @Test public void mostRecentWinsRegardlessOfCountryOrMagnitude(){
  long now=1_800_000_000_000L;
  Alert recent=quake("aaa111",5.1,now-3_600_000L);
  Alert strong=quake("bbb222",6.8,now-5*3_600_000L);
  assertSame(recent,PhoneWidgetProvider.relevant(List.of(recent,strong),now));
  Alert brazil=quake("usp1",1.8,now-5*3_600_000L);brazil.countryCode="BR";brazil.provider="USP";brazil.source="USP/RSBR";brazil.originLatitude=-23.5;brazil.originLongitude=-46.6;
  Alert foreign=quake("ccc333",5.0,now-3_600_000L);foreign.countryCode="BO";foreign.provider="USP";foreign.originLatitude=-18;foreign.originLongitude=-65;
  // Foreign most recent beats older Brazilian: no Brazil priority in the widget.
  assertSame(foreign,PhoneWidgetProvider.relevant(List.of(brazil,foreign),now));
  Alert brazilRecent=quake("usp2",0.4,now-1_800_000L);brazilRecent.countryCode="BR";brazilRecent.provider="USP";brazilRecent.originLatitude=-23.5;brazilRecent.originLongitude=-46.6;
  assertSame(brazilRecent,PhoneWidgetProvider.relevant(List.of(foreign,brazilRecent),now));
 }
 @Test public void ignoresBelowFloorOutsideBrazilAndOldBrazil(){
  long now=1_800_000_000_000L;
  Alert smallForeign=quake("aaa111",4.6,now-3_600_000L);smallForeign.countryCode="BO";smallForeign.provider="USP";smallForeign.originLatitude=-18;smallForeign.originLongitude=-65;
  Alert week=quake("bbb222",5.4,now-3*86_400_000L);
  assertSame(week,PhoneWidgetProvider.relevant(List.of(smallForeign,week),now));
  assertNull(PhoneWidgetProvider.relevant(List.of(smallForeign),now));
  Alert oldBrazil=quake("usp2",2.4,now-4*86_400_000L);oldBrazil.countryCode="BR";oldBrazil.originLatitude=-23.5;oldBrazil.originLongitude=-46.6;
  assertSame(week,PhoneWidgetProvider.relevant(List.of(week,oldBrazil),now));
 }
 @Test public void duplicateAcrossCatalogsCollapsesToOne(){
  long now=1_800_000_000_000L;
  Alert usp=quake("usp9",5.0,now-3_600_000L);usp.provider="USP";usp.countryCode="CL";usp.originLatitude=-27.0;usp.originLongitude=-70.0;
  Alert usgs=quake("us7000abcd",5.0,now-3_600_000L-4000);usgs.provider="USGS";usgs.originLatitude=-27.1;usgs.originLongitude=-70.1;
  assertTrue(PhoneQuakeData.sameEvent(usp,usgs));
  assertSame(usgs,PhoneWidgetProvider.relevant(List.of(usp,usgs),now));
 }
 @Test public void ageLabels(){
  long now=1_800_000_000_000L;
  assertEquals("há 30 min",PhoneWidgetProvider.age(now-30*60_000L,now));
  assertEquals("há 5 h",PhoneWidgetProvider.age(now-5*3_600_000L,now));
  assertEquals("há 2 d",PhoneWidgetProvider.age(now-2*86_400_000L,now));
 }
 private List<PhoneClimateForecast.Hour> hours(long start,double... chances){
  List<PhoneClimateForecast.Hour> list=new ArrayList<>();
  for(int i=0;i<chances.length;i++)
   list.add(new PhoneClimateForecast.Hour(start+i*3_600_000L,20,20,chances[i],50,10,0));
  return list;
 }
 @Test public void rainLinesPhraseAndNextHours(){
  TimeZone utc=TimeZone.getTimeZone("UTC");
  long start=1_800_000_000_000L; // 2027-01-15T08:00:00Z
  String[] rain=PhoneWidgetProvider.rainLines(hours(start,40,80,60,40,10,10),utc);
  assertEquals("Chuva provável a partir das 09h",rain[0]);
  assertEquals("08h 40% · 09h 80% · 10h 60% · 11h 40%",rain[1]);
  assertEquals("Chuva provável agora e nas próximas horas",
   PhoneWidgetProvider.rainLines(hours(start,90,80,60,40),utc)[0]);
  assertEquals("Chance de chuva nas próximas horas",
   PhoneWidgetProvider.rainLines(hours(start,10,30,10,10),utc)[0]);
  assertEquals("Sem chuva prevista nas próximas horas",
   PhoneWidgetProvider.rainLines(hours(start,0,10,10,10),utc)[0]);
 }
}
