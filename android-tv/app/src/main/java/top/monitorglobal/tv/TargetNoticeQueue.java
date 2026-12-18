package top.monitorglobal.tv;
import java.util.*;
/**
 * Fila regional FIFO sem teto e sem descarte por idade (fila
 * serial, 2026-12-18): nenhum aviso perdido. Dedup so de
 * duplicata exata (mesmo id/alias); update com versao nova entra
 * atras. primary() remove o regional ja representado pela tarja
 * principal do mesmo evento (nao e descarte: a principal exibe).
 */
final class TargetNoticeQueue {
 private final ArrayDeque<Alert> pending=new ArrayDeque<>();
 static boolean same(Alert a,Alert b){return a.id.equals(b.id)||a.aliases.contains(b.id)||b.aliases.contains(a.id)||a.aliases.stream().anyMatch(b.aliases::contains);}
 void add(Alert a){
  for(Alert b:pending)if(same(a,b)&&a.version.equals(b.version))return;
  pending.addLast(a);
 }
 void primary(List<Alert> alerts){pending.removeIf(b->alerts.stream().anyMatch(a->same(a,b)));}
 Alert next(long now){return pending.pollFirst();}
 int size(){return pending.size();}
 void clear(){pending.clear();}
}
