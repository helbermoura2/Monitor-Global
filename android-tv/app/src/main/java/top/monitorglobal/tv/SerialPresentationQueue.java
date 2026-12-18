package top.monitorglobal.tv;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
/**
 * Fila serial unica de apresentacao (regra do Helber, 2026-12-18):
 * tudo entra em L, um de cada vez, tempo inteiro, nada atropela,
 * nenhum perdido -- inclusive severo/extremo e tsunami warning
 * esperam a vez. FIFO estrito pela ordem de chegada, sem teto
 * silencioso, sem prioridade e sem preempcao.
 *
 * Dedup so de duplicata EXATA (mesma chave exata ja ativa ou
 * pendente): update de outra agencia/versao/estado e item novo e
 * entra atras, nunca substitui nem e descartado. Periodico
 * (chuva/temperatura/cotacao/storm/satelite) coalesce: no maximo
 * um pendente por categoria, com o dado refrescado no lugar
 * (posicao original mantida); o ativo nunca e coalescido.
 *
 * Avanco so no fim confirmado do ativo (completeActive). Se o host
 * devolver replaced/hidden (preempcao que nao deveria acontecer),
 * o item volta para a frente (requeueActiveFront): nao foi exibido
 * o tempo inteiro, entao nao encerra como exibido.
 *
 * Logica pura, sem Android, para teste unitario. Quem usa (Banner)
 * roda tudo na thread principal.
 */
final class SerialPresentationQueue<T> {
 enum Admission { ACCEPTED, DUPLICATE_EXACT, COALESCED }
 static final class Item<T> {
  final String exactKey;
  final String coalesceKey;
  T value;
  Item(String exactKey,String coalesceKey,T value){
   this.exactKey=exactKey==null?"":exactKey;
   this.coalesceKey=coalesceKey;
   this.value=value;
  }
 }
 private final ArrayDeque<Item<T>> pending=new ArrayDeque<>();
 private Item<T> active;

 /**
  * Enfileira no fim (FIFO). exactKey vazia = sem dedup (cada
  * chamada e um item). coalesceKey nao vazia = periodico: se ja
  * houver pendente da categoria, refresca o valor dele e nao cria
  * outro; se o ativo for da categoria e nao houver pendente, o
  * novo entra como o unico pendente da categoria.
  */
 Admission enqueue(String exactKey,String coalesceKey,T value){
  if(exactKey!=null&&!exactKey.isEmpty()){
   if(active!=null&&exactKey.equals(active.exactKey))
    return Admission.DUPLICATE_EXACT;
   for(Item<T> item:pending)
    if(exactKey.equals(item.exactKey))return Admission.DUPLICATE_EXACT;
  }
  if(coalesceKey!=null&&!coalesceKey.isEmpty()){
   for(Item<T> item:pending){
    if(coalesceKey.equals(item.coalesceKey)){
     item.value=value;
     return Admission.COALESCED;
    }
   }
  }
  pending.addLast(new Item<>(exactKey,coalesceKey,value));
  return Admission.ACCEPTED;
 }
 /** Promove o proximo pendente a ativo, se nao houver ativo. */
 Item<T> startNext(){
  if(active!=null)return null;
  active=pending.pollFirst();
  return active;
 }
 Item<T> active(){return active;}
 boolean busy(){return active!=null||!pending.isEmpty();}
 int pendingCount(){return pending.size();}
 /** Chaves pendentes na ordem FIFO (diagnostico/teste). */
 List<String> pendingKeys(){
  List<String> keys=new ArrayList<>();
  for(Item<T> item:pending)keys.add(item.exactKey);
  return keys;
 }
 List<T> pendingValues(){
  List<T> values=new ArrayList<>();
  for(Item<T> item:pending)values.add(item.value);
  return values;
 }
 boolean containsExact(String exactKey){
  if(exactKey==null||exactKey.isEmpty())return false;
  if(active!=null&&exactKey.equals(active.exactKey))return true;
  for(Item<T> item:pending)if(exactKey.equals(item.exactKey))return true;
  return false;
 }
 /** Fim confirmado do ativo: libera a vez para o proximo. */
 Item<T> completeActive(){
  Item<T> done=active;
  active=null;
  return done;
 }
 /**
  * Ativo nao exibido o tempo inteiro (replaced/hidden do host):
  * volta para a frente da fila, antes de qualquer pendente, para
  * ser exibido inteiro na sua vez. Nenhum perdido.
  */
 Item<T> requeueActiveFront(){
  Item<T> item=active;
  if(item==null)return null;
  active=null;
  pending.addFirst(item);
  return item;
 }
 /** Remove um pendente especifico (cancelamento explicito do
  *  produtor dono; nunca remove item de outro produtor). */
 boolean removePending(T value){
  return pending.removeIf(item->item.value==value);
 }
 /** Remove pendentes de uma categoria coalescida (cancelamento
  *  explicito do produtor periodico, nunca preempcao de outro). */
 int removePendingCoalesced(String coalesceKey){
  int before=pending.size();
  pending.removeIf(item->coalesceKey!=null
   &&coalesceKey.equals(item.coalesceKey));
  return before-pending.size();
 }
 void clear(){pending.clear();active=null;}
}
