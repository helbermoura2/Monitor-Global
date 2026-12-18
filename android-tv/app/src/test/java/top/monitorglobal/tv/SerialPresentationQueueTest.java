package top.monitorglobal.tv;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
/**
 * Fila serial unica (Helber, 2026-12-18): tudo em L, FIFO, tempo
 * inteiro, nada atropela, nenhum perdido -- critico espera a vez.
 */
public class SerialPresentationQueueTest {
 private static List<String> drainAll(SerialPresentationQueue<String> q){
  List<String> shown=new ArrayList<>();
  SerialPresentationQueue.Item<String> item;
  while((item=q.startNext())!=null){
   shown.add(item.value);
   q.completeActive();
  }
  return shown;
 }
 @Test public void realEpisodeFifoNothingPreemptsNothingLost(){
  // Episodio real: tsunami sem ameaca exibindo, depois nova
  // estimativa de outra agencia, chuva e Defesa Civil severo.
  // Nada atropela o sem-ameaca; todos exibem na ordem de chegada.
  SerialPresentationQueue<String> q=new SerialPresentationQueue<>();
  q.enqueue("alert:tsunami-1:v1",null,"tsunami-sem-ameaca");
  assertEquals("tsunami-sem-ameaca",q.startNext().value);
  q.enqueue("alert:quake-1:usgs-v2",null,"nova-estimativa-usgs");
  q.enqueue(null,"rain","chuva");
  q.enqueue("civil:civil_defense:cap-1:100",null,"defesa-civil-severo");
  q.enqueue("alert:tsunami-2:warning",null,"tsunami-warning");
  // Ativo continua o sem-ameaca: critico espera a vez.
  assertEquals("tsunami-sem-ameaca",q.active().value);
  assertEquals(Arrays.asList(
   "alert:quake-1:usgs-v2","", "civil:civil_defense:cap-1:100",
   "alert:tsunami-2:warning"),q.pendingKeys());
  q.completeActive();
  assertEquals(Arrays.asList("nova-estimativa-usgs","chuva",
   "defesa-civil-severo","tsunami-warning"),drainAll(q));
 }
 @Test public void noSilentCapBeyondEight(){
  SerialPresentationQueue<String> q=new SerialPresentationQueue<>();
  for(int i=0;i<25;i++)
   assertEquals(SerialPresentationQueue.Admission.ACCEPTED,
    q.enqueue("alert:"+i+":v1",null,"evento-"+i));
  assertEquals(25,q.pendingCount());
  List<String> shown=drainAll(q);
  assertEquals(25,shown.size());
  assertEquals("evento-0",shown.get(0));
  assertEquals("evento-24",shown.get(24));
 }
 @Test public void exactDuplicateDedupedUpdateIsNewItem(){
  SerialPresentationQueue<String> q=new SerialPresentationQueue<>();
  q.enqueue("alert:q1:v1",null,"original");
  q.startNext();
  // Duplicata exata do ativo e do pendente: dedup.
  assertEquals(SerialPresentationQueue.Admission.DUPLICATE_EXACT,
   q.enqueue("alert:q1:v1",null,"original-de-novo"));
  q.enqueue("alert:q2:v1",null,"segundo");
  assertEquals(SerialPresentationQueue.Admission.DUPLICATE_EXACT,
   q.enqueue("alert:q2:v1",null,"segundo-de-novo"));
  // Update (outra versao/agencia) nao e duplicata: entra atras.
  assertEquals(SerialPresentationQueue.Admission.ACCEPTED,
   q.enqueue("alert:q1:v2-outra-agencia",null,"update"));
  q.completeActive();
  assertEquals(Arrays.asList("segundo","update"),drainAll(q));
 }
 @Test public void periodicCoalescesOnePendingRefreshed(){
  SerialPresentationQueue<String> q=new SerialPresentationQueue<>();
  q.enqueue("alert:q1:v1",null,"sismo");
  q.startNext();
  q.enqueue(null,"rain","chuva-velha");
  q.enqueue("civil:c1:1",null,"civil");
  // Chuva refrescada coalesce no pendente, mantendo a posicao.
  assertEquals(SerialPresentationQueue.Admission.COALESCED,
   q.enqueue(null,"rain","chuva-nova"));
  assertEquals(2,q.pendingCount());
  q.completeActive();
  assertEquals(Arrays.asList("chuva-nova","civil"),drainAll(q));
 }
 @Test public void replacedOrHiddenRequeuesFrontNotDisplayed(){
  SerialPresentationQueue<String> q=new SerialPresentationQueue<>();
  q.enqueue("alert:q1:v1",null,"primeiro");
  q.enqueue("alert:q2:v1",null,"segundo");
  assertEquals("primeiro",q.startNext().value);
  // Host devolveu replaced/hidden: nao encerra como exibido.
  q.requeueActiveFront();
  assertEquals("primeiro",q.startNext().value);
  q.completeActive();
  assertEquals(Arrays.asList("segundo"),drainAll(q));
 }
 @Test public void explicitOwnerCancelRemovesOnlyItsPending(){
  SerialPresentationQueue<String> q=new SerialPresentationQueue<>();
  q.enqueue("alert:q1:v1",null,"sismo");
  q.enqueue(null,"rain","chuva");
  q.enqueue("civil:c1:1",null,"civil");
  assertEquals("sismo",q.startNext().value);
  // Produtor da chuva retira so o pendente dele; civil mantem a vez.
  assertTrue(q.removePending("chuva"));
  assertFalse(q.removePending("chuva"));
  assertEquals(1,q.pendingCount());
  q.completeActive();
  assertEquals(Arrays.asList("civil"),drainAll(q));
 }
 @Test public void advanceOnlyOnConfirmedEnd(){
  SerialPresentationQueue<String> q=new SerialPresentationQueue<>();
  q.enqueue("a:1",null,"a");
  q.enqueue("b:1",null,"b");
  assertEquals("a",q.startNext().value);
  // Sem fim confirmado, proximo nao comeca.
  assertNull(q.startNext());
  assertEquals("a",q.active().value);
  q.completeActive();
  assertEquals("b",q.startNext().value);
 }
}
