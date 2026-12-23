package top.monitorglobal.tv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

/**
 * Controle remoto da TV pelo celular, um escopo do relay por instancia:
 * Modo Cinema e, desde a Fase 2 do Argos no Mosaico, as tarjas da TV
 * (escopo overlay, estado versionado). O vinculo e unico: o codigo de
 * 8 digitos da TV vincula civil, Cinema, tarjas e painel de uma vez
 * (PhoneTvLink); vinculos antigos por escopo continuam valendo.
 */
final class PhoneCinemaControl implements AutoCloseable {
 enum Scope {
  CINEMA("cinema","argos-tv-cinema","Modo Cinema da TV","Modo Cinema",
   "Na TV, abra Início rápido → Vincular celular · código único para tudo. Um código só vincula alertas, Cinema, tarjas e painel.",
   "Ligar Modo Cinema","Desligar Modo Cinema",""),
  OVERLAY("overlay","argos-tv-overlay","Tarjas da TV","Tarjas da TV",
   "Na TV, abra Início rápido → Vincular celular · código único para tudo. Um código só vincula alertas, Cinema, tarjas e painel.",
   "Ligar tarjas da TV","Desligar tarjas da TV (só no Mosaico)",
   "Desligado, as tarjas só aparecem dentro do Mosaico TV. "
   +"Alerta crítico de verdade (tsunami, Defesa Civil EXTREMO, sismo M6+) "
   +"ainda aparece na TV se o Mosaico não confirmar a exibição, "
   +"para nunca perder o alerta.");
  final String route,prefsName,title,label,pairHint,onLabel,offLabel,note;
  Scope(String route,String prefsName,String title,String label,String pairHint,
        String onLabel,String offLabel,String note){
   this.route=route;this.prefsName=prefsName;this.title=title;this.label=label;
   this.pairHint=pairHint;this.onLabel=onLabel;this.offLabel=offLabel;this.note=note;
  }
 }
 private final Scope scope;
 private long knownVersion=-1;
 private static final String BASE="https://black-sky-9ba0.terrestre.workers.dev/civil-relay/v1/phone/";
 private static final String TOKEN="token",PENDING="command";
 private final Activity activity;
 private final SharedPreferences prefs;
 private final Handler main=new Handler(Looper.getMainLooper());
 private final ExecutorService network=Executors.newSingleThreadExecutor();
 private final AlertDialog dialog;
 private final EditText pin;
 private final TextView status;
 private final Button pair,on,off,refresh,forget;
 private boolean closed,busy,canControl;
 private final Runnable refreshPending=this::refresh;

 PhoneCinemaControl(Activity activity){this(activity,Scope.CINEMA);}
 PhoneCinemaControl(Activity activity,Scope scope){
  this.activity=activity;this.scope=scope;
  prefs=activity.getSharedPreferences(scope.prefsName,Context.MODE_PRIVATE);
  LinearLayout body=new LinearLayout(activity);body.setOrientation(LinearLayout.VERTICAL);
  int padding=Math.round(20*activity.getResources().getDisplayMetrics().density);
  body.setPadding(padding,padding/2,padding,0);
  status=new TextView(activity);status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
  body.addView(status);
  if(!scope.note.isEmpty()){
   TextView note=new TextView(activity);note.setText(scope.note);body.addView(note);
  }
  pin=new EditText(activity);pin.setSingleLine(true);pin.setInputType(InputType.TYPE_CLASS_NUMBER);
  pin.setFilters(new InputFilter[]{new InputFilter.LengthFilter(8)});pin.setHint("Código de 8 dígitos da TV");
  body.addView(pin);
  pair=button(body,"Vincular à TV",this::pair);
  on=button(body,scope.onLabel,()->send(true));
  off=button(body,scope.offLabel,()->send(false));
  refresh=button(body,"Consultar estado da TV",this::refresh);
  forget=button(body,"Remover vínculo deste celular",()->{
   PhoneTvLink.forget(activity,prefs.getString(TOKEN,""));
   prefs.edit().remove(TOKEN).remove(PENDING).apply();
   main.removeCallbacks(refreshPending);showPairing();
  });
  dialog=new AlertDialog.Builder(activity).setTitle(scope.title).setView(body)
   .setNegativeButton("Fechar",null).create();
  dialog.setOnDismissListener(d->close());
  showPairing();
 }
 void show(){dialog.show();if(paired())refresh();}
 private Button button(LinearLayout body,String label,Runnable click){
  Button button=new Button(activity);button.setText(label);button.setAllCaps(false);
  button.setOnClickListener(v->click.run());body.addView(button);return button;
 }
 private boolean paired(){return prefs.getString(TOKEN,"").matches("[a-f0-9]{64}");}
 private void showPairing(){
  canControl=false;
  status.setText(paired()?"Consultando a TV…":scope.pairHint);
  controls();
 }
 private void controls(){
  boolean linked=paired();
  pin.setVisibility(linked?View.GONE:View.VISIBLE);pin.setEnabled(!busy);
  pair.setVisibility(linked?View.GONE:View.VISIBLE);pair.setEnabled(!busy);
  for(Button button:new Button[]{on,off,refresh,forget})button.setVisibility(linked?View.VISIBLE:View.GONE);
  on.setEnabled(!busy&&canControl);off.setEnabled(!busy&&canControl);
  refresh.setEnabled(!busy);forget.setEnabled(!busy);
 }
 private void pair(){
  String code=pin.getText().toString().trim();
  if(!code.matches("[0-9]{8}")){status.setText("Digite os 8 dígitos exibidos na TV.");return;}
  submit(()->request("link-pair","",new JSONObject().put("code",code)),data->{
   String token=data.optString("phoneToken");
   if(!token.matches("[a-f0-9]{64}")){status.setText("A TV não confirmou o vínculo.");return;}
   prefs.edit().putString(TOKEN,token).remove(PENDING).apply();
   PhoneTvLink.store(activity,token);
   pin.setText("");showPairing();refresh();
  });
 }
 private void send(boolean enabled){
  if(!canControl)return;
  String token=prefs.getString(TOKEN,"");
  submit(()->{
   JSONObject command=new JSONObject().put("enabled",enabled);
   if(scope==Scope.OVERLAY&&knownVersion>=0)command.put("baseVersion",knownVersion);
   return request(scope.route,token,command);
  },data->{
   String id=data.optString("commandId");
   if(!id.matches("[a-f0-9-]{36}")){status.setText("Não foi possível confirmar o envio.");return;}
   prefs.edit().putString(PENDING,id).apply();
   canControl=false;controls();
   status.setText("Comando enviado. Aguardando confirmação da TV…");
   scheduleRefresh();
  });
 }
 private void refresh(){
  if(!paired())return;
  String token=prefs.getString(TOKEN,"");
  submit(()->request(scope.route,token,null),this::updateStatus);
 }
 private void updateStatus(JSONObject data){
  if(scope==Scope.OVERLAY)knownVersion=data.optLong("version",knownVersion);
  boolean available=data.optBoolean("online")&&data.optBoolean("allowed");
  JSONObject command=data.optJSONObject("command");
  String pending=prefs.getString(PENDING,"");
  boolean same=command!=null&&command.optString("id").equals(pending);
  String state=command==null?"":command.optString("state");
  canControl=available&&(!same||!"pending".equals(state));
  if(same&&"pending".equals(state)){
   status.setText("Comando enviado. Aguardando confirmação da TV…");scheduleRefresh();
  }else{
   prefs.edit().remove(PENDING).apply();
   String mode=data.optBoolean("enabled")?(scope==Scope.OVERLAY?"Ligadas":"Ativo"):(scope==Scope.OVERLAY?"Desligadas (só no Mosaico)":"Desligado");
   if(!data.optBoolean("online"))status.setText("TV sem contato recente. Verifique se está ligada e monitorando.");
   else if(!available)status.setText("O controle pelo celular está desativado na TV.");
   else if(!pending.isEmpty()&&same&&"applied".equals(state))status.setText("Confirmado pela TV · "+scope.label+" · "+mode);
   else if(!pending.isEmpty())status.setText("Comando sem confirmação · estado informado pela TV: "+mode);
   else status.setText(scope.label+" · "+mode);
  }
  controls();
 }
 private void scheduleRefresh(){main.removeCallbacks(refreshPending);main.postDelayed(refreshPending,4500);}
 private interface Request {JSONObject run()throws Exception;}
 private void submit(Request request,java.util.function.Consumer<JSONObject> success){
  if(closed||busy)return;
  main.removeCallbacks(refreshPending);busy=true;controls();
  network.execute(()->{
   JSONObject data=null;String error=null;
   try{data=request.run();}catch(IOException unavailable){error=unavailable.getMessage();}catch(Exception invalid){error="Resposta inválida da ponte da TV.";}
   JSONObject result=data;String problem=error;
   main.post(()->{
    if(closed)return;
    busy=false;
    if(result!=null)success.accept(result);
    else{canControl=false;status.setText(problem==null?"Não foi possível falar com a TV. Consulte novamente.":problem);}
    controls();
   });
  });
 }
 private static JSONObject request(String route,String token,JSONObject data)throws Exception{
  HttpURLConnection http=(HttpURLConnection)new URL(BASE+route).openConnection();
  try{
   http.setConnectTimeout(4000);http.setReadTimeout(5500);http.setInstanceFollowRedirects(false);
   http.setRequestMethod(data==null?"GET":"POST");http.setRequestProperty("Accept","application/json");
   if(!token.isEmpty())http.setRequestProperty("Authorization","Bearer "+token);
   if(data!=null){
    byte[] payload=data.toString().getBytes(StandardCharsets.UTF_8);
    http.setDoOutput(true);http.setRequestProperty("Content-Type","application/json");http.setFixedLengthStreamingMode(payload.length);
    try(OutputStream output=http.getOutputStream()){output.write(payload);}
   }
   int code=http.getResponseCode();
   if(code==401)throw new IOException("Vínculo expirado. Remova o vínculo e use um novo código da TV.");
   if(code==404)throw new IOException("Código expirado ou serviço indisponível. Gere um novo código na TV.");
   if(code==409)throw new IOException("TV indisponível para controle remoto. Consulte o estado da TV.");
   if(code!=200)throw new IOException();
   try(InputStream input=http.getInputStream();ByteArrayOutputStream output=new ByteArrayOutputStream()){
    byte[] chunk=new byte[512];int count;
    while((count=input.read(chunk))!=-1){if(output.size()+count>4096)throw new IOException();output.write(chunk,0,count);}
    return new JSONObject(new String(output.toByteArray(),StandardCharsets.UTF_8));
   }
  }finally{http.disconnect();}
 }
 @Override public void close(){
  if(closed)return;closed=true;main.removeCallbacksAndMessages(null);network.shutdownNow();
  if(dialog.isShowing())dialog.dismiss();
 }
}
