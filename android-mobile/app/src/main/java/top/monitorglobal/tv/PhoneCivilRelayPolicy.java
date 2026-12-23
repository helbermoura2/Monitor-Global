package top.monitorglobal.tv;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** Keeps deliberate TV simulations separate from fresh, system-observed alerts. */
final class PhoneCivilRelayPolicy {
 private PhoneCivilRelayPolicy(){}
 static final String TEST_TEXT="Alerta severo Defesa Civil: TESTE SIMULADO do Argos Orbis. Este aviso é fictício e não representa uma emergência.";
 // A notificação do cell broadcast fica na cortina e a acessibilidade a
 // relê a cada minuto, com o tempo relativo do chrome mudando ("Google ·
 // 8 minutos atrás Recolher ..."). Sem identidade canônica e memória
 // longa, o mesmo EXTREMO entrava na TV a cada ~1 min: o dedupe antigo
 // era 1 slot de texto integral por 30 s. Agora o aviso consumido
 // (ack da ponte) fica lembrado por 6 h, em vários slots persistidos.
 static final long DEDUPE_WINDOW_MS=6*60*60_000L;
 // Claim aguardando ack: segura releituras concorrentes, mas se o ack
 // nunca chega (processo morreu no envio) o aviso pode ser reenviado
 // depois desta janela — crítico nunca se perde por dedupe.
 static final long PENDING_WINDOW_MS=120_000L;
 static final int DEDUPE_MAX=64;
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
  // Real Defesa Civil Alerta bodies do not always carry both phrases:
  // the Android dialog title supplies "Alerta severo/extremo" while the
  // body may omit "Defesa Civil" (and vice versa). The trusted system
  // package above is the provenance; either official phrase pair is
  // enough, never neither.
  boolean levelPhrase=n.contains("alerta severo")||n.contains("alerta extremo");
  boolean civilLevel=n.contains("defesa civil")
       &&(n.contains("severo")||n.contains("extremo"));
  return (levelPhrase||civilLevel)
       &&!n.contains("teste simulado")&&!n.contains("nao e um aviso real")&&!n.contains("historico de alertas");
 }
 static String severity(String raw){
  String n=normalized(raw);
  if(n.contains("alerta extremo"))return "Extreme";
  if(n.contains("alerta severo"))return "Severe";
  return n.contains("extremo")?"Extreme":"Severe";
 }

 // ---- Extração do segmento do aviso (causa raiz 2026-12-22) ----
 // A acessibilidade lê a CORTINA INTEIRA: relógio, ajustes rápidos e
 // TODAS as notificações do celular num texto só. Como o filtro só
 // exigia a frase oficial em algum lugar, cada releitura com um
 // subconjunto diferente da cortina (expandindo, rolando, outra
 // notificação chegando) gerava um fingerprint novo e o mesmo
 // SEVERO disparava 1 por 1 na TV (5 vezes). A captura agora entrega
 // os segmentos (um por nó da janela / campo da notificação) e só o
 // segmento do cell broadcast entra: título + corpo vizinho, ou o
 // corpo inteiro quando ele já traz a frase. Notificação alheia,
 // relógio e chrome ficam fora da identidade e do texto enviado.
 private static boolean chromeSegment(String segment){
  String n=normalized(segment).trim();
  return n.isEmpty()||n.matches("recolher|expandir|ok|entendi|dispensar|fechar|mais opcoes")
   ||n.matches("(google|android|sistema)( .*)?")
   ||n.matches("\\d{1,2}:\\d{2}(:\\d{2})?")
   ||n.matches("\\d{1,3}%")
   ||n.matches("(agora( mesmo)?|ha \\d+ (segundos?|minutos?|min|horas?|dias?)|\\d+ (segundos?|minutos?|min|horas?|dias?)( atras)?)");
 }
 private static boolean officialSegment(String segment){
  String n=normalized(segment);
  return n.contains("alerta severo")||n.contains("alerta extremo")
   ||(n.contains("defesa civil")&&(n.contains("severo")||n.contains("extremo")));
 }
 static String extractAlert(java.util.List<String> segments){
  if(segments==null)return "";
  java.util.List<String> clean=new ArrayList<>();
  for(String segment:segments){
   if(segment==null)continue;
   String value=segment.replaceAll("\\s+"," ").trim();
   // Texto e contentDescription do mesmo nó repetem o segmento.
   if(!value.isEmpty()&&!clean.contains(value))clean.add(value);
  }
  String best="";
  for(int i=0;i<clean.size();i++){
   String segment=clean.get(i);
   if(!officialSegment(segment))continue;
   String candidate=segment;
   if(segment.length()<60){
    // Título curto ("Alerta severo"): o corpo é o segmento vizinho
    // seguinte que não é chrome. Sem corpo vizinho, título sozinho
    // não vira aviso (era a cortina sem o corpo legível).
    String body="";
    for(int j=i+1;j<clean.size();j++){
     String next=clean.get(j);
     if(chromeSegment(next))continue;
     if(next.length()>=15){body=next;}
     break;
    }
    if(body.isEmpty())continue;
    candidate=segment+" "+body;
   }
   if(candidate.length()>best.length())best=candidate;
  }
  return best;
 }

 // ---- Texto substantivo sem o chrome volátil da cortina ----
 private static final int FLAGS=Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE;
 private static final String UNIT="(?:segundos?|minutos?|horas?|dias?|seg|min|h)";
 private static final String RELATIVE="(?:agora(?:\\s+mesmo)?|há\\s+\\d+\\s*"+UNIT
   +"|\\d+\\s*"+UNIT+"(?:\\s+atrás)?)(?![\\p{L}\\d])";
 private static final Pattern[] CHROME={
  // Rótulo do app + tempo relativo do cabeçalho, em qualquer posição:
  // "Google · agora", "Google · 8 minutos atrás", "Google · há 8 min".
  Pattern.compile("\\b(?:google|android|sistema)\\s*[·•|]?\\s*"+RELATIVE,FLAGS),
  // Mesmo tempo relativo após separador, sem o rótulo do app.
  Pattern.compile("[·•|]\\s*"+RELATIVE,FLAGS),
  // "N minutos atrás" solto é chrome; duração substantiva não leva
  // "atrás" ("em 1 hora", "chove há 30 minutos" continuam no texto).
  Pattern.compile("\\b\\d+\\s*"+UNIT+"\\s+atrás(?![\\p{L}])",FLAGS),
  // Botões da cortina lidos junto com o corpo do aviso.
  Pattern.compile("\\b(?:recolher|expandir|limpar tudo|deslize para dispensar"
   +"|toque para (?:expandir|abrir|recolher))(?![\\p{L}])",FLAGS),
  // Rótulo do app que sobrou nas bordas.
  Pattern.compile("^(?:google|android|sistema|cell\\s*broadcast"
   +"|alertas?\\s+de\\s+emergência|mensagem\\s+de\\s+emergência)\\s*[·•|:]\\s*",FLAGS),
  Pattern.compile("\\s*[·•|]\\s*(?:google|android|sistema|cell\\s*broadcast"
   +"|alertas?\\s+de\\s+emergência|mensagem\\s+de\\s+emergência)\\s*$",FLAGS),
  // "agora" de chrome só quando encosta no título do aviso; "saia
  // agora" no corpo é instrução e fica.
  Pattern.compile("^agora(?:\\s+mesmo)?\\s+(?=(?:alerta|defesa civil)\\b)",FLAGS),
  // Botões de diálogo/cortina nas bordas, como segmento próprio.
  Pattern.compile("^(?:ok|entendi|dispensar|mostrar (?:mais|menos)|ver mais|mais opções)"
   +"(?![\\p{L}])\\s*(?:[·•|:.-]\\s*)?",FLAGS),
  Pattern.compile("(?:(?<=[.!?])\\s+|\\s*[·•|]\\s*|\\s+)"
   +"(?:ok|entendi|dispensar|fechar|mostrar (?:mais|menos)|ver mais|mais opções)"
   +"(?![\\p{L}])\\s*$",FLAGS),
  // Relógio/bateria da barra de status nas bordas (mudam a cada
  // minuto); horário substantivo ("válido até 18:30") não está na
  // borda solto e fica.
  Pattern.compile("^\\d{1,2}:\\d{2}(?::\\d{2})?\\s*(?:[·•|]\\s*|(?=(?:alerta|defesa civil|google)\\b))",FLAGS),
  Pattern.compile("\\s*[·•|]\\s*\\d{1,2}:\\d{2}(?::\\d{2})?\\s*$",FLAGS),
  Pattern.compile("^\\d{1,3}%\\s*[·•|]\\s*"),
  Pattern.compile("\\s*[·•|]\\s*\\d{1,3}%\\s*$"),
 };
 private static final Pattern REPEATED_TITLE=Pattern.compile(
  "^(alerta\\s+(?:extremo|severo))\\s+\\1(?=[\\s:])",FLAGS);

 /**
  * Conteúdo substantivo do aviso: perigo, localidade, instrução e
  * severidade literais, sem o chrome volátil da notificação. É este
  * texto que vai para a ponte/TV, nunca o "Google · N minutos atrás
  * Recolher ..." cru da cortina.
  */
 static String canonicalText(String raw){
  if(raw==null)return "";
  String text=raw.replaceAll("\\p{Cntrl}+"," ").replaceAll("\\s+"," ").trim();
  boolean changed=true;
  while(changed&&!text.isEmpty()){
   changed=false;
   for(Pattern chrome:CHROME){
    String next=chrome.matcher(text).replaceAll(" ").replaceAll("\\s+"," ").trim();
    if(!next.equals(text)){text=next;changed=true;}
   }
   java.util.regex.Matcher title=REPEATED_TITLE.matcher(text);
   if(title.find()){
    text=(title.group(1)+text.substring(title.end())).trim();
    changed=true;
   }
  }
  text=dropRepeatedSentences(text);
  return text.replaceAll("\\s+([,.!?;:])","$1")
   .replaceAll("^[·•|,;:.-]+\\s*","").replaceAll("\\s*[·•|,;:-]+$","").trim();
 }

 // Título+corpo da notificação repetem a mesma frase (EXTRA_TEXT e
 // EXTRA_BIG_TEXT, título e corpo); fica uma cópia só. Frase curta
 // nunca é descartada, para não mutilar instrução legítima.
 private static String dropRepeatedSentences(String text){
  String[] parts=text.split("(?<=[.!?])\\s+");
  if(parts.length<2)return text;
  List<String> kept=new ArrayList<>();
  List<String> seen=new ArrayList<>();
  for(String part:parts){
   String key=normalized(part).replaceAll("[^a-z0-9]+"," ").trim();
   if(key.split(" ").length>=3&&seen.contains(key))continue;
   seen.add(key);kept.add(part);
  }
  return String.join(" ",kept);
 }

 /**
  * Identidade canônica do aviso: severidade + conteúdo substantivo
  * dobrado (sem acento/caixa/pontuação e sem o título repetido).
  * Releitura com outro tempo de chrome, outra caixa ou título a
  * mais/menos é o mesmo fingerprint; lugar, duração, instrução ou
  * severidade diferentes são avisos diferentes e entram.
  */
 /** Conteúdo substantivo dobrado, sem título/chrome: a identidade comparável. */
 static String core(String raw){
  String folded=normalized(canonicalText(raw)).replaceAll("[^a-z0-9]+"," ").trim();
  for(int i=0;i<3;i++)folded=folded.replaceAll(
   "^(?:alerta (?:extremo|severo|de emergencia) )?(?:defesa civil )?","");
  return folded.replaceAll("\\b(?:google|android|recolher|expandir|ok)\\b"," ")
   .replaceAll("\\s+"," ").trim();
 }
 /**
  * Mesmo aviso em outra roupa de captura: um core contém o outro
  * como sequência de palavras (corpo truncado na cortina, corpo
  * inteiro no diálogo, resíduo antes/depois). Localidade ou
  * instrução diferentes quebram a contenção e continuam avisos
  * distintos. Mínimo de palavras para um fragmento genérico curto
  * nunca engolir um aviso de verdade.
  */
 static boolean sameWarning(String coreA,String coreB){
  if(coreA==null||coreB==null||coreA.isEmpty()||coreB.isEmpty())return false;
  String shorter=coreA.length()<=coreB.length()?coreA:coreB;
  String longer=shorter==coreA?coreB:coreA;
  if(shorter.split(" ").length<8)return shorter.equals(longer);
  return (" "+longer+" ").contains(" "+shorter+" ");
 }
 static String fingerprint(String raw){
  String identity=severity(raw==null?"":raw)+"\n"+core(raw);
  try{
   byte[] digest=MessageDigest.getInstance("SHA-256")
    .digest(identity.getBytes(StandardCharsets.UTF_8));
   StringBuilder out=new StringBuilder(digest.length*2);
   for(byte b:digest)out.append(String.format(Locale.ROOT,"%02x",b&0xff));
   return out.toString();
  }catch(NoSuchAlgorithmException impossible){
   // SHA-256 é obrigatório em toda JVM/Android; sem ele, a forma
   // canônica em si ainda serve de identidade estável.
   return identity;
  }
 }

 static String clean(String text){
  String safe=canonicalText(text);
  if(safe.length()<=500)return safe;
  int end=Character.isHighSurrogate(safe.charAt(499))?499:500;
  return safe.substring(0,end);
 }

 // ---- Memória longa de dedupe (persistida pelo chamador) ----
 /** Um aviso lembrado: claim pendente de ack ou já consumido. */
 static final class Seen{
  final long at;final boolean acked;final String core;
  Seen(long at,boolean acked){this(at,acked,"");}
  Seen(long at,boolean acked,String core){
   this.at=at;this.acked=acked;this.core=core==null?"":core;
  }
 }
 // Contenção (variante truncada/com resíduo) só segura a rajada da
 // mesma captura; passado este prazo, texto contido é aviso novo.
 static final long CONTAINMENT_WINDOW_MS=2*60*60_000L;
 /**
  * Tenta reservar o aviso para envio. Retorna false quando ele já
  * foi consumido dentro de 6 h ou já há um envio aguardando ack;
  * true quando o chamador deve enviar (e depois ackSeen/releaseSeen).
  */
 static boolean claimSeen(Map<String,Seen> seen,String fingerprint,long now){
  return claimSeen(seen,fingerprint,"",now);
 }
 static boolean claimSeen(Map<String,Seen> seen,String fingerprint,String core,long now){
  for(Map.Entry<String,Seen> entry:seen.entrySet()){
   Seen prior=entry.getValue();
   long age=now-prior.at;
   boolean exact=entry.getKey().equals(fingerprint);
   boolean contained=!exact&&sameWarning(core,prior.core);
   if(!exact&&!contained)continue;
   if(prior.acked&&age<(exact?DEDUPE_WINDOW_MS:CONTAINMENT_WINDOW_MS))return false;
   if(!prior.acked&&age<PENDING_WINDOW_MS)return false;
  }
  seen.put(fingerprint,new Seen(now,false,core));
  return true;
 }
 /** Ack de consumo da ponte: o aviso fica lembrado por 6 h. */
 static void ackSeen(Map<String,Seen> seen,String fingerprint,long now){
  ackSeen(seen,fingerprint,"",now);
 }
 static void ackSeen(Map<String,Seen> seen,String fingerprint,String core,long now){
  Seen prior=seen.get(fingerprint);
  String kept=core!=null&&!core.isEmpty()?core:(prior==null?"":prior.core);
  seen.put(fingerprint,new Seen(now,true,kept));
 }
 /**
  * Envio sem ack (rede, recusa, cancelamento): libera o claim para a
  * próxima releitura tentar de novo. Só libera o próprio claim, nunca
  * um claim mais novo nem um aviso já consumido.
  */
 static void releaseSeen(Map<String,Seen> seen,String fingerprint,long claimAt){
  Seen current=seen.get(fingerprint);
  if(current!=null&&!current.acked&&current.at==claimAt)seen.remove(fingerprint);
 }
 /** Diagnóstico: este conteúdo já foi detectado dentro de 6 h? */
 static boolean seenRecently(Map<String,Seen> seen,String fingerprint,long now){
  Seen prior=seen.get(fingerprint);
  return prior!=null&&now-prior.at<DEDUPE_WINDOW_MS;
 }
 static Map<String,Seen> decodeSeen(String encoded,long now){
  Map<String,Seen> seen=new LinkedHashMap<>();
  if(encoded==null||encoded.isEmpty())return seen;
  for(String entry:encoded.split(";")){
   String[] fields=entry.split(":",4);
   if(fields.length<3||!fields[0].matches("[0-9a-f]{64}"))continue;
   try{
    long at=Long.parseLong(fields[1]);
    if(now-at<DEDUPE_WINDOW_MS)seen.put(fields[0],
     new Seen(at,"a".equals(fields[2]),fields.length>3?fields[3]:""));
   }catch(NumberFormatException ignored){/* entrada corrompida não bloqueia aviso */}
  }
  return seen;
 }
 static String encodeSeen(Map<String,Seen> seen,long now){
  List<Map.Entry<String,Seen>> entries=new ArrayList<>();
  for(Map.Entry<String,Seen> entry:seen.entrySet())
   if(now-entry.getValue().at<DEDUPE_WINDOW_MS)entries.add(entry);
  entries.sort((a,b)->Long.compare(a.getValue().at,b.getValue().at));
  while(entries.size()>DEDUPE_MAX)entries.remove(0);
  StringBuilder out=new StringBuilder();
  for(Map.Entry<String,Seen> entry:entries){
   if(out.length()>0)out.append(';');
   out.append(entry.getKey()).append(':').append(entry.getValue().at)
    .append(':').append(entry.getValue().acked?'a':'p');
   // Core dobrado só tem [a-z0-9 ]: cabe no 4º campo sem escapar.
   if(!entry.getValue().core.isEmpty())
    out.append(':').append(entry.getValue().core);
  }
  return out.toString();
 }
}
