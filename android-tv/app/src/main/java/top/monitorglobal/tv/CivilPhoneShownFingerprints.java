package top.monitorglobal.tv;

import java.util.ArrayList;
import java.util.List;

/**
 * Fingerprints de Cell Broadcast já exibidos nesta TV, persistidos
 * como lista CSV ordenada (mais antigo primeiro) nas preferências.
 *
 * Só entra aqui na exibição CONFIRMADA (ACK do L ou overlay): quem
 * enfileira, consulta ou grava histórico não marca nada, logo aviso
 * que não exibiu volta na próxima consulta e nunca se perde — e a
 * primeira captura, mesmo velha ("8 minutos atrás"), mostra uma
 * vez. Depois de exibido, o mesmo fingerprint (releitura da
 * acessibilidade com tempo de chrome novo e UUID novo) não reentra
 * na fila. Teto generoso com despejo do mais antigo: são só hashes.
 */
final class CivilPhoneShownFingerprints {
 static final String PREF_KEY="civilPhoneShownFingerprintsV1";
 static final int MAX_REMEMBERED=200;
 private CivilPhoneShownFingerprints(){}

 static boolean contains(String stored,String fingerprint){
  return fingerprint!=null&&!fingerprint.isEmpty()
   &&parse(stored).contains(fingerprint);
 }

 /** Nova lista persistível com o fingerprint exibido no fim. */
 static String remember(String stored,String fingerprint){
  if(fingerprint==null||fingerprint.isEmpty())return stored==null?"":stored;
  List<String> kept=parse(stored);
  kept.remove(fingerprint);
  kept.add(fingerprint);
  while(kept.size()>MAX_REMEMBERED)kept.remove(0);
  return String.join(",",kept);
 }

 private static List<String> parse(String stored){
  List<String> out=new ArrayList<>();
  if(stored==null||stored.isEmpty()||stored.length()>MAX_REMEMBERED*80)return out;
  for(String item:stored.split(",")){
   String value=item.trim();
   if(value.matches("[0-9a-f]{64}")&&!out.contains(value))out.add(value);
  }
  return out;
 }
}
