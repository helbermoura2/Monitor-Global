package top.monitorglobal.tv;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** Private opt-in diagnostic relay. No SMS permissions, no static credentials in the APK.
 * The detected message is PHONE-OBSERVED, never independently verified by CAP.
 */
final class PhoneCivilRelay {
 private static final String BASE="https://black-sky-9ba0.terrestre.workers.dev/civil-relay/v1/";
 private static final String PREF="argos-civil-tv-relay";
 private static final String FORWARDING="forwardingStableV2";
 // Fingerprints canônicos já reservados/consumidos (6 h), persistidos:
 // a releitura da cortina a cada minuto não reenvia o mesmo aviso.
 private static final String SEEN="civilSeenV1";
 private static final Object DEDUPE_LOCK=new Object();
 private static final ExecutorService IO=Executors.newSingleThreadExecutor();
 private static final Handler MAIN=new Handler(Looper.getMainLooper());
 static SharedPreferences prefs(Context c){return c.getSharedPreferences(PREF,Context.MODE_PRIVATE);}
 static boolean paired(Context c){return PhoneCivilRelayPolicy.isSupportedPackage(c.getPackageName())&&token(c).matches("[0-9a-f]{64}");}
 static boolean forwarding(Context c){return paired(c)&&prefs(c).getBoolean(FORWARDING,false);}
 static void setForwarding(Context c,boolean enabled){if(paired(c))prefs(c).edit().putBoolean(FORWARDING,enabled).apply();}
 static void forget(Context c){PhoneTvLink.forget(c,token(c));
  prefs(c).edit().remove("phoneToken").remove(FORWARDING)
   .remove("forwarding").remove(SEEN)
   .putString("status","Vínculo removido deste celular.").apply();}
 // Voluntary display label only: no IMEI, serial, phone number or location.
 static String deviceLabel(Context c){
  String chosen=prefs(c).getString("deviceLabel","");
  if("Galaxy S25 Ultra".equals(chosen)||"Nothing Phone 1".equals(chosen))return chosen;
  String model=android.os.Build.MODEL==null?"":android.os.Build.MODEL.trim();
  String maker=android.os.Build.MANUFACTURER==null?"":android.os.Build.MANUFACTURER.toLowerCase(java.util.Locale.ROOT);
  if("SM-S938B".equalsIgnoreCase(model)||("samsung".equals(maker)&&model.toUpperCase(java.util.Locale.ROOT).startsWith("SM-S938")))return "Galaxy S25 Ultra";
  if("A063".equalsIgnoreCase(model)||("nothing".equals(maker)&&model.toLowerCase(java.util.Locale.ROOT).contains("phone (1)")))return "Nothing Phone 1";
  return "Celular Android";
 }
 static void setDeviceLabel(Context c,String label){
  if(!label.isEmpty()&&!"Galaxy S25 Ultra".equals(label)&&!"Nothing Phone 1".equals(label))
   throw new IllegalArgumentException("Identificação inválida");
  prefs(c).edit().putString("deviceLabel",label).apply();
 }
 private static String token(Context c){return prefs(c).getString("phoneToken","");}
 private static JSONObject request(String path,String authorization,JSONObject payload) throws Exception {
  HttpURLConnection connection=(HttpURLConnection)new URL(BASE+path).openConnection();
  connection.setRequestMethod("POST");connection.setConnectTimeout(4500);connection.setReadTimeout(6500);
  connection.setInstanceFollowRedirects(false);
  connection.setRequestProperty("Content-Type","application/json; charset=utf-8");
  connection.setRequestProperty("Cache-Control","no-store");
  if(!authorization.isEmpty())connection.setRequestProperty("Authorization","Bearer "+authorization);
  byte[] data=payload.toString().getBytes(StandardCharsets.UTF_8);
  if(data.length>1800)throw new IOException("Mensagem muito longa");
  connection.setDoOutput(true);connection.setFixedLengthStreamingMode(data.length);
  try{
   try(OutputStream output=connection.getOutputStream()){output.write(data);}
   int status=connection.getResponseCode();
   if(status!=200)throw new IOException("Worker HTTP "+status);
   ByteArrayOutputStream bytes=new ByteArrayOutputStream();
   try(InputStream in=connection.getInputStream()){byte[] buf=new byte[1024];int count;
    while((count=in.read(buf))!=-1){if(bytes.size()+count>2048)throw new IOException("Resposta excedeu limite");bytes.write(buf,0,count);}
   }
   return new JSONObject(new String(bytes.toByteArray(),StandardCharsets.UTF_8));
  }finally{connection.disconnect();}
 }
 static void pair(Activity activity,String code,Consumer<String> done){
  if(!PhoneCivilRelayPolicy.isSupportedPackage(activity.getPackageName())){done.accept("Vínculo indisponível nesta variante.");return;}
  if(!PhoneCivilRelayPolicy.validCode(code)){done.accept("O código deve conter 8 dígitos.");return;}
  IO.execute(()->{
   String result;
   try{
    JSONObject response=request("phone/link-pair","",new JSONObject().put("code",code));
    String phoneToken=response.getString("phoneToken");
    if(!phoneToken.matches("[0-9a-f]{64}"))throw new IOException("Vínculo inválido");
    // Vínculo novo é outra TV: a memória de consumidos do vínculo
    // anterior não pode segurar um aviso que esta TV nunca viu.
    prefs(activity).edit().putString("phoneToken",phoneToken).putBoolean(FORWARDING,false).remove("forwarding").remove(SEEN)
     .putString("status","Vinculado à TV. Ative o envio quando desejar.").apply();
    // Codigo unico: o mesmo token vale para Cinema, tarjas e painel.
    PhoneTvLink.store(activity,phoneToken);
    result="Celular vinculado a tudo com um código só: alertas, Modo Cinema, tarjas da TV e painel. Você já pode enviar um teste. O encaminhamento automático continua desativado.";
   }catch(Exception e){result=pairFailure(e);}
   final String text=result;MAIN.post(()->{if(!activity.isDestroyed())done.accept(text);});
  });
 }
 private static String pairFailure(Exception error){
  String message=error.getMessage();
  if("Worker HTTP 404".equals(message))return "Código inválido ou vencido. Gere outro na TV, sem apagar o vínculo dela.";
  if("Worker HTTP 429".equals(message))return "Muitas tentativas. Aguarde antes de tentar novamente.";
  return "Não foi possível falar com a ponte da TV. Confira a conexão e tente novamente.";
 }
 static void test(Activity activity,Consumer<String> done){
  // Teste manual nunca entra no dedupe: o botão pode repetir.
  send(activity,PhoneCivilRelayPolicy.TEST_TEXT,true,"MANUAL_TEST",activity.getPackageName(),System.currentTimeMillis(),null,0,message->{
   if(!activity.isDestroyed()&&!activity.isFinishing())done.accept(message);
  });
 }
 static void forward(Context context,String text,String source,String packageName,long observedAt){
  Context app=context.getApplicationContext();
  long now=System.currentTimeMillis();
  if(!PhoneCivilRelayPolicy.freshObservation(observedAt,now)
    ||!PhoneCivilRelayPolicy.isLiveCapture(source,packageName,text))return;
  // Sem vínculo/envio/captura armados não reserva nada: quando o dono
  // ligar, a próxima releitura ainda entrega o aviso.
  if(!allowed(app,false,token(app))
    ||!AlertProbeDiagnostics.pref(app).getBoolean("armed",false))return;
  String fingerprint=PhoneCivilRelayPolicy.fingerprint(text);
  if(!claim(app,fingerprint,PhoneCivilRelayPolicy.core(text),now)){
   String note="Mesmo aviso já enviado à TV; releitura da cortina ignorada neste celular.";
   if(!note.equals(prefs(app).getString("status","")))
    prefs(app).edit().putString("status",note).apply();
   return;
  }
  send(app,text,false,source,packageName,observedAt,fingerprint,now,null);
 }
 // Claim/ack/release do dedupe persistido. commit() porque a memória
 // precisa sobreviver à morte do processo entre uma releitura e outra.
 private static boolean claim(Context app,String fingerprint,String core,long now){
  synchronized(DEDUPE_LOCK){
   java.util.Map<String,PhoneCivilRelayPolicy.Seen> seen=
    PhoneCivilRelayPolicy.decodeSeen(prefs(app).getString(SEEN,""),now);
   if(!PhoneCivilRelayPolicy.claimSeen(seen,fingerprint,core,now))return false;
   prefs(app).edit().putString(SEEN,PhoneCivilRelayPolicy.encodeSeen(seen,now)).commit();
   return true;
  }
 }
 private static void settleClaim(Context app,String credential,String fingerprint,long claimAt,boolean acked){
  if(fingerprint==null||!credential.equals(token(app)))return;
  synchronized(DEDUPE_LOCK){
   long now=System.currentTimeMillis();
   java.util.Map<String,PhoneCivilRelayPolicy.Seen> seen=
    PhoneCivilRelayPolicy.decodeSeen(prefs(app).getString(SEEN,""),now);
   if(acked)PhoneCivilRelayPolicy.ackSeen(seen,fingerprint,now);
   else PhoneCivilRelayPolicy.releaseSeen(seen,fingerprint,claimAt);
   prefs(app).edit().putString(SEEN,PhoneCivilRelayPolicy.encodeSeen(seen,now)).commit();
  }
 }
 private static void send(Context context,String raw,boolean test,String source,String packageName,long observedAt,String fingerprint,long claimAt,Consumer<String> done){
  Context app=context.getApplicationContext();
  String credential=token(app);
  if(!allowed(app,test,credential)){
   settleClaim(app,credential,fingerprint,claimAt,false);
   if(done!=null)done.accept("Vincule este celular à TV antes de enviar o teste.");
   return;
  }
  IO.execute(()->{
   String result="Envio cancelado ou aviso vencido antes do envio.";
   boolean acked=false;
   int[] pauses=test?new int[]{0}:new int[]{0,4000,12000};
   for(int wait:pauses){
    if(wait>0)try{Thread.sleep(wait);}catch(InterruptedException e){Thread.currentThread().interrupt();break;}
    if(!allowed(app,test,credential)||!PhoneCivilRelayPolicy.freshObservation(observedAt,System.currentTimeMillis())
        ||(!test&&!AlertProbeDiagnostics.pref(app).getBoolean("armed",false)))break;
    try{
     // Texto enviado é o substantivo, sem o chrome da cortina; o
     // protocolo não ganha campo novo (ponte antiga continua válida).
     String clean=PhoneCivilRelayPolicy.clean(raw);
     JSONObject payload=new JSONObject()
      .put("text",clean).put("test",test)
      .put("severity",test?"Severe":PhoneCivilRelayPolicy.severity(clean))
      .put("source",source).put("packageName",packageName)
      .put("observedAt",observedAt).put("deviceLabel",deviceLabel(app));
     JSONObject answer=request("phone/send",credential,payload);
     if(!answer.optBoolean("accepted",false)){result="A ponte não confirmou o envio.";break;}
     // Ack de consumo do protocolo existente: accepted (inclusive
     // duplicate=true) consome o aviso neste celular por 6 h.
     acked=true;
     result=answer.optBoolean("duplicate",false)?"Já recebido pela ponte; duplicata evitada."
        :"Aceito pela ponte. A exibição ainda precisa ser confirmada na TV.";
     break;
    }catch(Exception e){
     String message=e.getMessage();
     if("Worker HTTP 401".equals(message)){result="Vínculo expirado ou inválido. Gere um novo código na TV e vincule este celular de novo.";break;}
     if("Worker HTTP 400".equals(message)){result="A ponte recusou a mensagem. Nenhum alerta foi confirmado na TV.";break;}
     if("Worker HTTP 429".equals(message)){result="Limite da ponte atingido. Aguarde antes de tentar novamente.";break;}
     result="Falha de conexão com a ponte. Não confirmado na TV.";
    }
   }
   // Sem ack, libera o claim: a próxima releitura tenta de novo em
   // vez de o dedupe engolir um aviso crítico que nunca chegou à TV.
   settleClaim(app,credential,fingerprint,claimAt,acked);
   if(credential.equals(token(app)))prefs(app).edit().putString("status",result)
     .putLong("lastSendAttempt",System.currentTimeMillis()).apply();
   if(done!=null){String message=result;MAIN.post(()->done.accept(message));}
  });
 }
 private static boolean allowed(Context c,boolean test,String credential){
  return paired(c)&&credential.equals(token(c))&&(test||forwarding(c));
 }
}
