package top.monitorglobal.tv;
import org.junit.Test;
import static org.junit.Assert.*;
/** Regional: FIFO sem teto, sem descarte por idade, nenhum perdido. */
public class TargetNoticeQueueTest {
 private static Alert alert(String id,String version,long issuedAt){
  Alert a=new Alert(id,"earthquake",version,"M5,4 · Lugar","",
   "earthquake",issuedAt,issuedAt,true);
  a.magnitude=5.4;
  return a;
 }
 @Test public void noCapNoAgeDropFifo(){
  TargetNoticeQueue q=new TargetNoticeQueue();
  long now=1700000000000L;
  for(int i=0;i<12;i++)q.add(alert("r"+i,"v1",now-3600000L));
  assertEquals(12,q.size());
  for(int i=0;i<12;i++)assertEquals("r"+i,q.next(now).id);
  assertNull(q.next(now));
 }
 @Test public void exactDuplicateDedupedUpdateKept(){
  TargetNoticeQueue q=new TargetNoticeQueue();
  long now=1700000000000L;
  q.add(alert("r1","v1",now));
  q.add(alert("r1","v1",now));
  q.add(alert("r1","v2",now));
  assertEquals(2,q.size());
  assertEquals("v1",q.next(now).version);
  assertEquals("v2",q.next(now).version);
 }
}
