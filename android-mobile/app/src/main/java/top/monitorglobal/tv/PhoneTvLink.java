package top.monitorglobal.tv;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Vínculo único celular ↔ TV: um código de 8 dígitos gerado na TV
 * (rota phone/link-pair do relay) vincula os quatro escopos de uma vez
 * — alertas Severos/Extremos (civil), Modo Cinema, tarjas da TV e
 * painel Argos TV. O Worker devolve um token só, válido nos quatro
 * escopos; aqui ele é gravado nos quatro lugares onde cada tela já
 * lia o seu token, sem mudar o resto de cada fluxo.
 *
 * Vínculos antigos por escopo continuam funcionando: nada aqui apaga
 * token diferente. Ao remover um vínculo, só saem os lugares que
 * guardam o MESMO token (o unificado); token antigo de outro escopo
 * permanece intacto.
 */
final class PhoneTvLink {
 private PhoneTvLink() {}

 // {arquivo de preferências, chave do token} de cada escopo.
 private static final String[][] SLOTS = {
  {"argos-civil-tv-relay", "phoneToken"},
  {"argos-tv-cinema", "token"},
  {"argos-tv-overlay", "token"},
  {"argos-tv-panel", "token"},
 };

 static boolean isToken(String token) {
  return token != null && token.matches("[0-9a-f]{64}");
 }

 /** Grava o token unificado nos quatro escopos. */
 static void store(Context context, String token) {
  if (!isToken(token)) return;
  for (String[] slot : SLOTS) {
   SharedPreferences prefs =
    context.getSharedPreferences(slot[0], Context.MODE_PRIVATE);
   SharedPreferences.Editor edit = prefs.edit().putString(slot[1], token);
   if ("argos-tv-panel".equals(slot[0])) {
    // Estado em cache e comando pendente eram da TV anterior.
    edit.remove("cachedState").remove("cachedAt")
     .remove("pendingId").remove("pendingKey").remove("pendingRawValue")
     .remove("pendingLabel").remove("pendingValue").remove("pendingAt");
   }
   if ("argos-tv-cinema".equals(slot[0]) || "argos-tv-overlay".equals(slot[0])) {
    edit.remove("command");
   }
   edit.apply();
  }
 }

 /**
  * Remove o vínculo unificado: apaga o token de todos os escopos que
  * guardam este mesmo token. Tokens antigos diferentes ficam.
  */
 static void forget(Context context, String token) {
  if (!isToken(token)) return;
  for (String[] slot : SLOTS) {
   SharedPreferences prefs =
    context.getSharedPreferences(slot[0], Context.MODE_PRIVATE);
   if (token.equals(prefs.getString(slot[1], ""))) {
    prefs.edit().remove(slot[1]).apply();
   }
  }
 }
}
