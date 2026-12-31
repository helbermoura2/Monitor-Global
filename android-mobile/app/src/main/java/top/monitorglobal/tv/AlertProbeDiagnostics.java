package top.monitorglobal.tv;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.text.Normalizer;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Opt-in local capture of emergency messages exposed by Android.
 * A simulated dialog / old alert history is NOT evidence of live Cell Broadcast access.
 */
public final class AlertProbeDiagnostics extends Activity {
 private static final String PREF="argos-alert-probe-local";
 private static final int DARK=0xff061018, LIGHT=0xffe8f4f4, MUTED=0xffadc4cb, ACCENT=0xff8adbe7;
 private LinearLayout root;
 private SharedPreferences prefs(){return getSharedPreferences(PREF,MODE_PRIVATE);}
 static SharedPreferences pref(Context c){return c.getSharedPreferences(PREF,MODE_PRIVATE);}
 static String normalized(String s){
  return Normalizer.normalize(s,Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
 }
 static boolean sourceAllowed(String pkg,String self){
  if(pkg==null)return false;
  return pkg.equals(self)||pkg.equals("com.android.settings")||pkg.equals("com.google.android.settings")||
   pkg.equals("com.android.systemui")||pkg.equals("com.samsung.android.cellbroadcastreceiver")||
   pkg.equals("com.sec.android.cellbroadcastreceiver")||pkg.equals("com.android.cellbroadcastreceiver")||
   pkg.equals("com.google.android.cellbroadcastreceiver")||
   pkg.startsWith("com.android.cellbroadcastreceiver.")||
   pkg.startsWith("com.google.android.cellbroadcastreceiver.");
 }
 static boolean hasOfficialWords(String s){
  String n=normalized(s);
  // Same rule as PhoneCivilRelayPolicy: real bodies do not always
  // carry both phrases (title supplies the level, body may omit
  // "Defesa Civil"). Trusted system package is the provenance.
  return n.contains("alerta severo")||n.contains("alerta extremo")
   ||(n.contains("defesa civil")&&(n.contains("severo")||n.contains("extremo")));
 }
 private static void rejected(Context c,String pkg,String value){
  // Diagnostic only (no message text stored): why a candidate from a
  // trusted package did not become a detection, so the next real
  // alert leaves evidence instead of silence.
  if(!pref(c).getBoolean("armed",false)||!sourceAllowed(pkg,c.getPackageName()))return;
  String n=normalized(value==null?"":value);
  String reason=value==null||value.trim().isEmpty()?"janela sem texto legível"
   :!(n.contains("severo")||n.contains("extremo"))?"sem nível severo/extremo no texto"
   :"texto sem frase oficial reconhecida";
  pref(c).edit().putLong("rejectedAt",System.currentTimeMillis())
   .putString("rejectedPackage",pkg).putString("rejectedReason",reason).apply();
 }
 private static String display(String safe){
  return safe.length()>650?safe.substring(0,650):safe;
 }
 static void found(Context c,String source,String pkg,String value){
  found(c,source,pkg,java.util.Collections.singletonList(value),
   System.currentTimeMillis());
 }
 // Segmentos: um por nó da janela (acessibilidade) ou campo da
 // notificação. Só o segmento do cell broadcast vira aviso; o resto
 // da cortina (relógio, ajustes, notificações alheias) nunca entra
 // no texto nem na identidade — era ele que mudava a cada releitura
 // e fazia o mesmo SEVERO disparar 1 por 1 na TV (2026-12-22).
 private static void found(Context c,String source,String pkg,
     java.util.List<String> segments,long observedAt){
  SharedPreferences p=pref(c);
  if(!p.getBoolean("armed",false)||!sourceAllowed(pkg,c.getPackageName()))return;
  String value=PhoneCivilRelayPolicy.extractAlert(segments);
  if(value.isEmpty()||!hasOfficialWords(value)){
   rejected(c,pkg,String.join(" ",segments));return;
  }
  boolean simulation=pkg.equals(c.getPackageName());
  long now=System.currentTimeMillis();
  if(simulation && (p.getLong("simulationUntil",0)<now))return;
  String kind=simulation?"SIMULACAO":pkg.contains("settings")?"HISTORICO":"SISTEMA";
  // Identidade e texto pelo conteúdo substantivo: o chrome volátil da
  // cortina ("Google · 8 minutos atrás Recolher ...") muda a cada
  // minuto e furava o dedupe antigo de 1 slot/30 s, repetindo o
  // EXTREMO na TV. O texto guardado/encaminhado já vai limpo.
  String safe=PhoneCivilRelayPolicy.canonicalText(value);
  if(safe.isEmpty()){rejected(c,pkg,value);return;}
  String fingerprint=PhoneCivilRelayPolicy.fingerprint(value);
  if(simulation){
   // Simulação local continua repetível: só a rajada da mesma janela
   // é ignorada, sem memória longa.
   if(fingerprint.equals(p.getString("fingerprint",""))&&now-p.getLong("last",0)<30_000)return;
   p.edit().putString("fingerprint",fingerprint)
    .putLong("last",now).putString("source",source).putString("package",pkg)
    .putString("type",kind).putString("text",display(safe))
    .putInt("count",p.getInt("count",0)+1).putLong("simulationUntil",0).apply();
   return;
  }
  // Diagnóstico com memória longa multi-slot (6 h persistidas): a
  // releitura do mesmo aviso não infla a contagem nem troca a última
  // detecção, e um aviso diferente no meio não apaga o anterior.
  java.util.Map<String,PhoneCivilRelayPolicy.Seen> seen=
   PhoneCivilRelayPolicy.decodeSeen(p.getString("seenV2",""),now);
  if(!PhoneCivilRelayPolicy.seenRecently(seen,fingerprint,now)){
   PhoneCivilRelayPolicy.ackSeen(seen,fingerprint,
    PhoneCivilRelayPolicy.core(value),now);
   p.edit().putString("seenV2",PhoneCivilRelayPolicy.encodeSeen(seen,now))
    .putString("fingerprint",fingerprint)
    .putLong("last",now).putString("source",source).putString("package",pkg)
    .putString("type",kind).putString("text",display(safe))
    .putInt("count",p.getInt("count",0)+1).commit();
  }
  // Encaminhar não é gated pelo diagnóstico: quem decide é o dedupe
  // com ack do relay. Se o envio falhou ou o envio estava desligado,
  // a releitura ainda entrega; se já foi consumido, o relay ignora.
  if("SISTEMA".equals(kind)){
   PhoneCivilRelay.forward(c,safe,source,pkg,observedAt);
   // Mesmo cell broadcast no Mosaico Mobile em L, 20 s, uma vez
   // só (ordem do Helber: todos os alertas da TV no celular).
   PhoneTvAlertsJob.sendCellBroadcast(c,safe,
    PhoneCivilRelayPolicy.severity(safe),observedAt);
  }
 }
 public static final class WindowCapture extends AccessibilityService {
  private final android.os.Handler handler=
   new android.os.Handler(android.os.Looper.getMainLooper());
  @Override public void onAccessibilityEvent(AccessibilityEvent event){
   if(event==null||!pref(this).getBoolean("armed",false))return;
   int t=event.getEventType();
   if(t!=AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED&&t!=AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED&&
      t!=AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED)return;
   String from=String.valueOf(event.getPackageName());
   if(!sourceAllowed(from,getPackageName()))return;
   java.util.List<String> body=new java.util.ArrayList<>();
   for(CharSequence s:event.getText())append(body,s);
   try{
    AccessibilityNodeInfo source=event.getSource();
    if(source!=null){int[] seen={0};walk(source,body,seen,0);}
   }catch(RuntimeException ignored){/* System can protect its emergency dialog. */}
   readWindows(from,body);
   // Screen already on/unlocked: the alert dialog can win the window
   // race after this event, so the first read may still see the app
   // underneath and the static dialog may never fire another content
   // event. Re-read the windows a few times instead of one shot;
   // the relay's canonical-fingerprint dedupe (6 h, ack-aware) keeps
   // this from forwarding twice.
   for(long delay:new long[]{350,1000,2500,5000})
    handler.postDelayed(()->{
     if(pref(this).getBoolean("armed",false))
      readWindows(from,java.util.Collections.emptyList());
    },delay);
  }
  private void readWindows(String from,java.util.List<String> seed){
   java.util.List<String> body=new java.util.ArrayList<>(seed);
   try{
    AccessibilityNodeInfo node=getRootInActiveWindow();
    if(node!=null&&sourceAllowed(String.valueOf(node.getPackageName()),getPackageName())){
     int[] seen={0};walk(node,body,seen,0);
     found(this,"ACESSIBILIDADE",String.valueOf(node.getPackageName()),body,
      System.currentTimeMillis());
     return;
    }
   }catch(RuntimeException ignored){/* System can protect its emergency dialog. */}
   try{
    // flagRetrieveInteractiveWindows is declared in the service
    // config: walk every interactive window from a trusted package,
    // not only the active one (dialog may not hold focus yet).
    for(android.view.accessibility.AccessibilityWindowInfo window:getWindows()){
     if(window==null)continue;
     AccessibilityNodeInfo root=window.getRoot();
     if(root==null)continue;
     String pkg=String.valueOf(root.getPackageName());
     if(!sourceAllowed(pkg,getPackageName()))continue;
     java.util.List<String> text=new java.util.ArrayList<>(seed);
     int[] seen={0};walk(root,text,seen,0);
     found(this,"ACESSIBILIDADE",pkg,text,System.currentTimeMillis());
    }
   }catch(RuntimeException ignored){/* System can protect its emergency dialog. */}
   if(!body.isEmpty())found(this,"ACESSIBILIDADE",from,body,
    System.currentTimeMillis());
  }
  @Override public void onDestroy(){handler.removeCallbacksAndMessages(null);super.onDestroy();}
  private static void append(java.util.List<String> out,CharSequence s){
   // Um segmento por nó: é a fronteira que separa o aviso do resto
   // da cortina. Teto de segmentos, não de texto concatenado.
   if(s!=null&&s.length()>0&&out.size()<160)out.add(s.toString());
  }
  private static void walk(AccessibilityNodeInfo n,java.util.List<String> out,int[] count,int depth){
   if(n==null||++count[0]>240||depth>12||out.size()>=160)return;
   append(out,n.getText());append(out,n.getContentDescription());
   int limit=Math.min(40,n.getChildCount());
   for(int i=0;i<limit;i++)walk(n.getChild(i),out,count,depth+1);
  }
  @Override public void onInterrupt(){}
 }
 public static final class NoticeCapture extends NotificationListenerService {
  @Override public void onListenerConnected(){
   // Listener (re)connected after the alert posted: scan what is
   // still active; freshness in the relay rejects anything old.
   try{
    StatusBarNotification[] active=getActiveNotifications();
    if(active!=null)for(StatusBarNotification sbn:active)onNotificationPosted(sbn);
   }catch(RuntimeException ignored){}
  }
  @Override public void onNotificationPosted(StatusBarNotification sbn){
   if(!pref(this).getBoolean("armed",false)||sbn==null||sbn.getNotification()==null||!sourceAllowed(sbn.getPackageName(),getPackageName()))return;
   Bundle x=sbn.getNotification().extras;
   if(x==null)return;
   // Campos separados, corpo inteiro (BIG_TEXT) antes do truncado:
   // concatenar tudo duplicava o corpo e mudava a identidade.
   java.util.List<String> s=new java.util.ArrayList<>();
   for(String key:new String[]{Notification.EXTRA_TITLE,Notification.EXTRA_BIG_TEXT,
       Notification.EXTRA_TEXT,Notification.EXTRA_TITLE_BIG}){
    CharSequence value=x.getCharSequence(key,"");
    if(value!=null&&value.length()>0)s.add(value.toString());
   }
   found(this,"NOTIFICACAO",sbn.getPackageName(),s,sbn.getPostTime());
  }
 }
 @Override public void onCreate(Bundle b){super.onCreate(b);draw();}
 @Override protected void onResume(){super.onResume();draw();}
 private TextView text(String value,int size,int color){
  TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(color);t.setPadding(8,10,8,10);return t;
 }
 private void line(String s){root.addView(text(s,15,LIGHT));}
 private void button(String s,Runnable action){
  Button b=new Button(this);b.setText(s);b.setAllCaps(false);root.addView(b);
  b.setOnClickListener(v->action.run());
 }
 private boolean accessibilityOn(){
  AccessibilityManager m=(AccessibilityManager)getSystemService(ACCESSIBILITY_SERVICE);
  if(m==null)return false;
  List<AccessibilityServiceInfo> services=m.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK);
  for(AccessibilityServiceInfo s:services)
   if(s.getResolveInfo()!=null&&s.getResolveInfo().serviceInfo!=null&&
      new ComponentName(this,WindowCapture.class).equals(new ComponentName(s.getResolveInfo().serviceInfo.packageName,s.getResolveInfo().serviceInfo.name)))return true;
  return false;
 }
 private boolean noticeOn(){
  NotificationManager nm=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
  return nm!=null&&nm.isNotificationListenerAccessGranted(
   new ComponentName(this,NoticeCapture.class));
 }
 private void drawTvRelay(){
  if(!PhoneCivilRelayPolicy.isSupportedPackage(getPackageName()))return;
  root.addView(text("ENVIAR PARA A TV",19,ACCENT));
  boolean linked=PhoneCivilRelay.paired(this);
  boolean forwarding=PhoneCivilRelay.forwarding(this);
  line("Vínculo salvo neste celular: "+(linked?"SIM":"NÃO"));
  line("Envio automático: "+(forwarding?"ATIVADO":"DESATIVADO"));
  line("Última tentativa: "+PhoneCivilRelay.prefs(this).getString("status","Nenhum teste ou envio."));
  button(linked?"Vincular novamente com o código único da TV":"Vincular à TV (código único de 8 dígitos)",()->{
   android.widget.EditText input=new android.widget.EditText(this);
   input.setSingleLine(true);
   input.setHint("Código de 8 dígitos");
   input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
   input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(8)});
   new AlertDialog.Builder(this).setTitle("Vincular este celular à TV")
    .setMessage("Na TV, abra Início rápido → Vincular celular · código único para tudo e gere um código. Um código só vincula alertas, Modo Cinema, tarjas e painel. Não apague o receptor da TV.")
    .setView(input).setNegativeButton("Cancelar",null)
    .setPositiveButton("Vincular",(d,w)->PhoneCivilRelay.pair(this,input.getText().toString().trim(),this::relayResult)).show();
  });
  button("Enviar TESTE para a TV",()->PhoneCivilRelay.test(this,this::relayResult));
  line("O teste remoto é identificado como SIMULAÇÃO. Ele não ativa o envio automático nem testa a captura do Android.");
  if(linked){
   button(forwarding?"Desativar envio automático":"Ativar envio automático",()->{
    if(forwarding){PhoneCivilRelay.setForwarding(this,false);draw();return;}
    new AlertDialog.Builder(this).setTitle("Enviar alertas detectados à sua TV?")
     .setMessage("Com a captura local armada, o Argos Orbis só encaminha alertas severos ou extremos que o Android exibir, pelo serviço Cloudflare, para a TV vinculada. O histórico e a simulação local não são enviados.")
     .setNegativeButton("Cancelar",null)
     .setPositiveButton("Ativar",(d,w)->{PhoneCivilRelay.setForwarding(this,true);draw();}).show();
   });
   button("Remover vínculo deste celular",()->new AlertDialog.Builder(this)
    .setMessage("Só o vínculo salvo neste celular será removido (se for o código único, sai de alertas, Cinema, tarjas e painel). O receptor da TV não muda.")
    .setNegativeButton("Cancelar",null)
    .setPositiveButton("Remover",(d,w)->{PhoneCivilRelay.forget(this);draw();}).show());
  }
 }
 private void relayResult(String message){
  if(isFinishing()||isDestroyed())return;
  new AlertDialog.Builder(this).setTitle("Defesa Civil · TV").setMessage(message)
   .setPositiveButton("OK",(d,w)->draw()).show();
 }
 private void draw(){
  if(isFinishing())return;
  ScrollView screen=new ScrollView(this);screen.setFillViewport(true);screen.setBackgroundColor(DARK);
  root=new LinearLayout(this);root.setPadding(22,22,22,40);root.setOrientation(LinearLayout.VERTICAL);screen.addView(root);
  root.addView(text("CAPTURA LOCAL · DEFESA CIVIL",21,ACCENT));
  line("Captura experimental de alertas severos e extremos da Defesa Civil que o Android disponibiliza. A detecção fica neste aparelho; o envio à TV só ocorre se você o ativar.");
  SharedPreferences p=prefs();
  boolean enabled=p.getBoolean("armed",false);
  root.addView(text("Monitoramento: "+(enabled?"ATIVADO":"DESATIVADO"),18,enabled?ACCENT:MUTED));
  line("Acessibilidade: "+(accessibilityOn()?"AUTORIZADA":"NÃO AUTORIZADA"));
  line("Notificações do sistema: "+(noticeOn()?"AUTORIZADAS":"NÃO AUTORIZADAS"));
  button(enabled?"Desativar captura":"Ativar captura local",()->{p.edit().putBoolean("armed",!enabled).apply();draw();});
  button("Conceder acessibilidade",()->startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
  button("Conceder acesso às notificações",()->startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
  button("SIMULAR janela (não é um alerta real)",()->{
   if(!p.getBoolean("armed",false)){new AlertDialog.Builder(this).setMessage("Ative primeiro a captura local.").setPositiveButton("OK",null).show();return;}
   p.edit().putLong("simulationUntil",System.currentTimeMillis()+15_000).apply();
   new AlertDialog.Builder(this).setTitle("Alerta severo")
    .setMessage("Defesa Civil: TESTE SIMULADO de chuva nas zonas Oeste e Norte. Não é um aviso real. Não requer nenhuma ação.")
    .setPositiveButton("OK",(a,b)->draw()).show();
  });
  drawTvRelay();
  root.addView(text("ÚLTIMA DETECÇÃO",19,ACCENT));
  long last=p.getLong("last",0);
  if(last==0)line("Nenhuma janela ou notificação compatível foi detectada.");
  else{
   line("Ocorrências: "+p.getInt("count",0));
   line("Horário: "+new SimpleDateFormat("dd/MM HH:mm:ss",Locale.forLanguageTag("pt-BR")).format(new Date(last)));
   line("Origem: "+p.getString("type","")+" • "+p.getString("source","")+" • "+p.getString("package",""));
   line("Trecho lido: "+p.getString("text",""));
  }
  long rejectedAt=p.getLong("rejectedAt",0);
  if(rejectedAt>0)line("Última janela do sistema não aproveitada: "
   +new SimpleDateFormat("dd/MM HH:mm:ss",Locale.forLanguageTag("pt-BR")).format(new Date(rejectedAt))
   +" • "+p.getString("rejectedPackage","")+" • "+p.getString("rejectedReason",""));
  button("Atualizar resultado",this::draw);
  // Limpar o diagnóstico não apaga a memória de consumidos do relay:
  // isso reabriria a repetição do mesmo aviso na TV.
  button("Limpar resultados locais",()->{p.edit().remove("last").remove("count").remove("fingerprint").remove("seenV2").remove("text").remove("source").remove("type").remove("package").apply();draw();});
  root.addView(text("COMO TESTAR",17,ACCENT));
  line("1. Ative o diagnóstico e autorize Acessibilidade e, opcionalmente, Acesso às notificações.");
  line("2. Use SIMULAR para confirmar que o serviço funciona. Este teste não confirma a leitura do Cell Broadcast.");
  line("3. Abra no Android o histórico de alertas de emergência e volte aqui para verificar se o texto apareceu. O histórico não prova recepção durante um novo alerta.");
  line("4. No próximo alerta real, confira se o Android disponibilizou o texto para a captura.");
  setContentView(screen);
 }
}
