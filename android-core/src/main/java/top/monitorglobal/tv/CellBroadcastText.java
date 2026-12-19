package top.monitorglobal.tv;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Texto substantivo do Cell Broadcast capturado no celular, sem o
 * chrome volátil da notificação.
 *
 * A acessibilidade relê a mesma notificação a cada minuto e o texto
 * capturado carrega o cabeçalho da interface ("Google · 8 minutos
 * atrás Recolher ..."): só o tempo relativo muda, mas isso furava
 * todos os dedupes por texto/UUID e o EXTREMO repetia na TV a cada
 * ~1 min. Aqui o chrome de borda (app, tempo relativo, relógio,
 * botões Recolher/Expandir/Dispensar) sai do texto exibido e o
 * fingerprint canônico (severidade + conteúdo dobrado, sem acento/
 * caixa/pontuação e sem título/chrome residual) identifica o aviso:
 * releitura do mesmo aviso tem o mesmo fingerprint; severo/extremo
 * ou texto substantivo distinto têm fingerprint distinto.
 */
final class CellBroadcastText {
 private CellBroadcastText(){}

 private static final int FLAGS=Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE;
 private static final String UNIT="(?:segundos?|minutos?|horas?|dias?|seg|min|h|s)";
 private static final String RELATIVE_TIME=
  "(?:agora\\s+mesmo|agora(?=\\s*[·•|])"
  +"|há\\s+\\d+\\s*"+UNIT+"(?![\\p{L}\\d])"
  +"|\\d+\\s*"+UNIT+"\\s+atrás(?![\\p{L}])"
  +"|(?:ontem|hoje)(?=\\s*[·•|]))";
 private static final String HEADER=
  "(?:google|android|sistema|cell\\s*broadcast"
  +"|alertas?\\s+de\\s+emergência|mensagem\\s+de\\s+emergência"
  +"|notificação|emergência)";
 private static final String BUTTON=
  "(?:recolher|expandir|dispensar|fechar|entendi|mais\\s+opções"
  +"|deslize\\s+para\\s+dispensar|toque\\s+para\\s+(?:expandir|abrir)|ok)";

 private static final Pattern[] LEADING_CHROME={
  Pattern.compile("^"+HEADER+"\\s*[·•|]\\s*",FLAGS),
  Pattern.compile("^"+HEADER+"\\s+(?=(?:\\d|agora|há|recolher|expandir|dispensar))",FLAGS),
  Pattern.compile("^[·•|]\\s*"),
  Pattern.compile("^"+RELATIVE_TIME+"\\s*(?:[·•|]\\s*)?",FLAGS),
  Pattern.compile("^"+BUTTON+"(?![\\p{L}])\\s*(?:[·•|:]\\s*)?",FLAGS),
  Pattern.compile("^\\d{1,2}:\\d{2}(?::\\d{2})?\\s*[·•|]\\s*"),
  // Título da notificação repetido antes do corpo ("Alerta extremo
  // Alerta extremo Defesa Civil: ..."): fica uma cópia só.
  Pattern.compile("^(alerta\\s+(?:extremo|severo))\\s+\\1(?=[\\s:])",FLAGS),
 };
 private static final Pattern[] TRAILING_CHROME={
  // Botão no fim só sai como segmento próprio (após separador ou
  // fim de frase), nunca como verbo do texto substantivo.
  Pattern.compile("(?:[·•|]\\s*|(\\.)\\s+)"+BUTTON+"(?![\\p{L}])\\s*$",FLAGS),
  Pattern.compile("\\s*[·•|]\\s*"+RELATIVE_TIME+"\\s*$",FLAGS),
  Pattern.compile("(\\.)\\s+\\d+\\s*"+UNIT+"\\s+atrás(?![\\p{L}])\\s*$",FLAGS),
  Pattern.compile("\\s*[·•|]\\s*"+HEADER+"\\s*$",FLAGS),
 };

 /**
  * Texto para exibição/narração: só o chrome das bordas sai; o
  * corpo do aviso (inclusive "Alerta extremo Defesa Civil:") fica
  * literal. Sem chrome, devolve o texto normalizado em espaços.
  */
 static String clean(String message){
  if(message==null)return "";
  String text=message.replaceAll("\\p{Cntrl}"," ").replaceAll("\\s+"," ").trim();
  boolean changed=true;
  while(changed&&!text.isEmpty()){
   changed=false;
   for(Pattern chrome:LEADING_CHROME){
    Matcher m=chrome.matcher(text);
    if(m.find()&&m.end()>0&&m.end()<=text.length()){
     // No padrão do título repetido o grupo 1 é a cópia que fica.
     text=(m.groupCount()>=1&&m.group(1)!=null
      ?m.group(1)+text.substring(m.end())
      :text.substring(m.end())).trim();
     changed=true;
    }
   }
   for(Pattern chrome:TRAILING_CHROME){
    Matcher m=chrome.matcher(text);
    if(m.find()&&m.start()>0){
     text=(text.substring(0,m.start())
      +(m.groupCount()>=1&&m.group(1)!=null?m.group(1):"")).trim();
     changed=true;
    }
   }
  }
  return text;
 }

 /**
  * Forma canônica para identidade: limpa, dobrada (minúsculas, sem
  * acento nem pontuação) e sem o título de severidade/"Defesa
  * Civil:" inicial nem chrome residual, para a captura com título
  * da notificação e a sem título serem o mesmo aviso. Números do
  * corpo (199, quantidades, horários) são substantivos e ficam.
  */
 static String canonical(String message){
  String folded=Normalizer.normalize(clean(message),Normalizer.Form.NFD)
   .replaceAll("\\p{Mn}+","").toLowerCase(Locale.ROOT)
   .replaceAll("[^a-z0-9]+"," ").trim();
  for(int i=0;i<3;i++)folded=folded.replaceFirst(
   "^(?:alerta (?:extremo|severo|de emergencia) |defesa civil )","");
  // Chrome que sobrou no meio (título antes do cabeçalho, botão
  // entre segmentos): palavras que não são do corpo do aviso.
  folded=folded.replaceAll(
   "\\b(?:google|android|cell broadcast|recolher|expandir|dispensar|entendi|ok)\\b"," ");
  folded=stripEdgeRelativeTime(folded);
  return folded.replaceAll("\\s+"," ").trim();
 }

 // Tempo relativo só é chrome perto das bordas; no meio do corpo
 // ("chove ha 2 horas") é conteúdo e diferencia avisos.
 private static final Pattern FOLDED_RELATIVE=Pattern.compile(
  "\\b(?:agora mesmo|\\d+ (?:segundos?|minutos?|horas?|dias?|seg|min|h|s) atras)\\b");
 private static final Pattern FOLDED_SINCE=Pattern.compile(
  "\\bha \\d+ (?:segundos?|minutos?|horas?|dias?|seg|min|h|s)\\b");

 private static String stripEdgeRelativeTime(String folded){
  String text=stripRelative(folded,FOLDED_RELATIVE,48);
  return stripRelative(text,FOLDED_SINCE,2);
 }

 private static String stripRelative(String folded,Pattern pattern,int edge){
  String text=folded;
  boolean changed=true;
  while(changed){
   changed=false;
   Matcher m=pattern.matcher(text);
   while(m.find()){
    if(m.start()<=edge||m.end()>=text.length()-edge){
     text=(text.substring(0,m.start())+" "+text.substring(m.end()))
      .replaceAll("\\s+"," ").trim();
     changed=true;
     break;
    }
   }
  }
  return text;
 }

 /**
  * Hash persistível do aviso: severidade entra na identidade, logo
  * o mesmo texto como severo e como extremo são avisos distintos e
  * os dois entram; a releitura com outro tempo de chrome, outro
  * UUID ou outra caixa/acento é o mesmo fingerprint.
  */
 static String fingerprint(String severity,String message){
  String identity=(severity==null?"":severity.trim().toLowerCase(Locale.ROOT))
   +"\n"+canonical(message);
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
}
