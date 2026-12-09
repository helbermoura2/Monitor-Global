package top.monitorglobal.tv;

import java.util.List;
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
 @Test public void ageLabels(){
  long now=1_800_000_000_000L;
  assertEquals("há 30 min",PhoneWidgetProvider.age(now-30*60_000L,now));
  assertEquals("há 5 h",PhoneWidgetProvider.age(now-5*3_600_000L,now));
  assertEquals("há 2 d",PhoneWidgetProvider.age(now-2*86_400_000L,now));
 }
}
