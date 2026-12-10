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
 @Test public void strongestTodayWinsOverMostRecent(){
  long now=1_800_000_000_000L;
  Alert recent=quake("aaa111",5.1,now-3_600_000L);
  Alert strong=quake("bbb222",6.8,now-5*3_600_000L);
  Alert old=quake("ccc333",7.5,now-3*86_400_000L);
  assertSame(strong,PhoneWidgetProvider.relevant(List.of(recent,strong,old),now));
 }
 @Test public void fallsBackToMostRecentOfWeekAndIgnoresBelowM5(){
  long now=1_800_000_000_000L;
  Alert small=quake("aaa111",4.9,now-3_600_000L);
  Alert week=quake("bbb222",5.4,now-3*86_400_000L);
  assertSame(week,PhoneWidgetProvider.relevant(List.of(small,week),now));
  assertNull(PhoneWidgetProvider.relevant(List.of(small),now));
 }
 @Test public void brazilianRecordWithoutFloorWinsOverWorldM5(){
  long now=1_800_000_000_000L;
  Alert brazil=quake("usp1",1.8,now-5*3_600_000L);brazil.countryCode="BR";brazil.provider="USP";brazil.source="USP/RSBR";
  Alert world=quake("aaa111",5.9,now-3_600_000L);
  assertSame(brazil,PhoneWidgetProvider.relevant(List.of(world,brazil),now));
  Alert big=quake("bbb222",6.8,now-2*3_600_000L);
  assertSame(big,PhoneWidgetProvider.relevant(List.of(world,brazil,big),now));
  Alert oldBrazil=quake("usp2",2.4,now-4*86_400_000L);oldBrazil.countryCode="BR";
  assertSame(world,PhoneWidgetProvider.relevant(List.of(world,oldBrazil),now));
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
