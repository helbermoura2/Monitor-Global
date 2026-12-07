package top.monitorglobal.tv;

import java.text.Normalizer;
import java.util.Locale;

/** Keeps deliberate TV simulations separate from fresh, system-observed alerts. */
final class PhoneCivilRelayPolicy {
 private PhoneCivilRelayPolicy(){}
 static final String TEST_TEXT="Alerta severo Defesa Civil: TESTE SIMULADO do Argos Orbis. Este aviso é fictício e não representa uma emergência.";
 static boolean isSupportedPackage(String pkg){return "top.monitorglobal.mobile.dev".equals(pkg);}
 static boolean validCode(String code){return code!=null&&code.matches("[0-9]{8}");}
 static boolean freshObservation(long observedAt,long now){return observedAt>0&&observedAt<=now&&now-observedAt<=110_000L;}
 static String normalized(String text){
  return Normalizer.normalize(text,Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT);
 }
 static boolean isLiveCapture(String source,String pkg,String text){
  if(!"NOTIFICACAO".equals(source)&&!"ACESSIBILIDADE".equals(source))return false;
  if(pkg==null||text==null)return false;
  if(!("com.android.systemui".equals(pkg)||"com.samsung.android.cellbroadcastreceiver".equals(pkg)
       ||"com.sec.android.cellbroadcastreceiver".equals(pkg)||"com.android.cellbroadcastreceiver".equals(pkg)
       ||"com.google.android.cellbroadcastreceiver".equals(pkg)
       ||pkg.matches("com\\.(?:android|google)\\.cellbroadcastreceiver\\.[a-z0-9_.]+")))return false;
  String n=normalized(text);
  return n.contains("defesa civil")&&(n.contains("alerta severo")||n.contains("alerta extremo"))
       &&!n.contains("teste simulado")&&!n.contains("nao e um aviso real")&&!n.contains("historico de alertas");
 }
 static String severity(String raw){return normalized(raw).contains("alerta extremo")?"Extreme":"Severe";}
 static String clean(String text){
  String safe=text.replaceAll("\\p{Cntrl}+"," ").replaceAll(" +"," ").trim();
  if(safe.length()<=500)return safe;
  int end=Character.isHighSurrogate(safe.charAt(499))?499:500;
  return safe.substring(0,end);
 }
}
