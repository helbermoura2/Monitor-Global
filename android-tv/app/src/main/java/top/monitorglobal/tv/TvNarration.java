package top.monitorglobal.tv;

import android.content.Context;
import android.media.*;
import android.os.*;
import android.content.res.AssetFileDescriptor;
import java.util.*;

/** Bundled Portuguese neural audio clips. No device TTS or runtime network. */
final class TvNarration {
 static final String PREF="newsNarration";
 private static final Handler MAIN=new Handler(Looper.getMainLooper());
 private static Session active;
 static final String REPLAY_PREF="newsNarrationReplay",VOICE_PREF="newsNarrationVoice";
 static final String[] VOICES={"thiago","miro","razo"};
 static final String[] PHRASES={"Atenção. Tsunami. Ameaça internacional.","Breaking News. Argos Orbis.","Sismo no Brasil.","Sismo regional.","Atualização sísmica.","Nova estimativa de magnitude.","Atenção. Tsunami. Alerta vermelho.","Atenção. Tsunami. Alerta amarelo.","Atenção. Tsunami. Alerta laranja.","Atenção. Tsunami. Aviso encerrado.","Atenção. Tsunami. Sem ameaça para as regiões indicadas.","Situação de tsunami não confirmada.","Atenção. Tsunami. Boletim informativo.","Temperatura.","Chuva.","Previsão do tempo.","Storm Tracker.","Possibilidade de granizo.","Defesa Civil. Alerta severo.","Defesa Civil. Alerta extremo.","Cotações.","Resumo diário."};
 static String seismic(Alert a,boolean demo,boolean replay,boolean regional){
  if(a==null||demo)return "";
  Alert t="tsunami".equals(a.kind)?a:a.companion;
  if(t!=null&&"tsunami".equals(t.kind)){
   if(t==a||!"noThreat".equals(t.state)){
    String phrase;
    switch(t.state){case "threat":phrase="Atenção. Tsunami. Ameaça internacional.";break;case "warning":phrase="Atenção. Tsunami. Alerta vermelho.";break;case "watch":phrase="Atenção. Tsunami. Alerta amarelo.";break;case "advisory":phrase="Atenção. Tsunami. Alerta laranja.";break;case "ended":phrase="Atenção. Tsunami. Aviso encerrado.";break;case "noThreat":phrase="Atenção. Tsunami. Sem ameaça para as regiões indicadas.";break;case "unknown":phrase="Situação de tsunami não confirmada.";break;default:phrase="Atenção. Tsunami. Boletim informativo.";}
    return category(phrase,false,replay);
   }
  }
  if(!"earthquake".equals(a.kind))return "";
  if(a.revision!=null&&!a.revision.isEmpty())return category(a.revision.startsWith("Nova estimativa")?"Nova estimativa de magnitude.":"Atualização sísmica.",false,replay);
  if(regional)return category("Sismo regional.",false,replay);
  if("BR".equalsIgnoreCase(a.countryCode)||"USGS_BR".equalsIgnoreCase(a.catalog)||"USP".equalsIgnoreCase(a.catalog))return category("Sismo no Brasil.",false,replay);
  return a.magnitude>=6?category("Breaking News. Argos Orbis.",false,replay):"";
 }
 static String category(String words,boolean demo,boolean replay){return demo?"":replay?"replay:"+words:words;}
 static String civil(DefesaCivilSp.Notice notice,boolean demo,boolean replay){
  if(notice==null||demo)return "";
  if("Extreme".equalsIgnoreCase(notice.severity))return category("Defesa Civil. Alerta extremo.",false,replay);
  if("Severe".equalsIgnoreCase(notice.severity))return category("Defesa Civil. Alerta severo.",false,replay);
  return "";
 }
 static String voice(Context c){String name=Prefs.get(c).getString(VOICE_PREF,"thiago");for(String v:VOICES)if(v.equals(name))return v;return "thiago";}
 static int speedPercent(Context c,String v){return Math.max(70,Math.min(130,Prefs.get(c).getInt("narrationSpeed_"+v,90)));}
 static int volume(Context c,String v){return Math.max(0,Math.min(100,Prefs.get(c).getInt("narrationVolume_"+v,85)));}
 static boolean enabled(Context c){return Prefs.get(c).getBoolean(PREF,false);}
 static boolean allowed(Context c,String text,boolean preview){return (preview|| (text.startsWith("replay:")?Prefs.get(c).getBoolean(REPLAY_PREF,enabled(c)):enabled(c)))&&volume(c,voice(c))>0;}
 static void announce(Context c,Object owner,String text,boolean preview){
  if(text==null||text.isEmpty()||!allowed(c,text,preview))return;
  Context app=c.getApplicationContext();
  if(active!=null)active.close();
  Session session=new Session(app,owner,text,preview);active=session;
  session.begin();
 }
 static void cancel(Object owner){if(active!=null&&active.owner==owner)active.close();}
 static void stop(){if(active!=null)active.close();}
 static String clip(String text){
  if(text==null)return "";
  if(text.startsWith("replay:"))text=text.substring(7);
  switch(text){
   case "Breaking News. Argos Orbis.":return "global";
   case "Sismo no Brasil.":return "brasil";
   case "Sismo regional.":return "regional";
   case "Atualização sísmica.":return "seismic_update";
   case "Nova estimativa de magnitude.":return "seismic_estimate";
   case "Atenção. Tsunami. Ameaça internacional.":return "tsunami_threat";
   case "Atenção. Tsunami. Alerta vermelho.":return "tsunami_warning";
   case "Atenção. Tsunami. Alerta amarelo.":return "tsunami_watch";
   case "Atenção. Tsunami. Alerta laranja.":return "tsunami_advisory";
   case "Atenção. Tsunami. Aviso encerrado.":return "tsunami_ended";
   case "Atenção. Tsunami. Sem ameaça para as regiões indicadas.":return "tsunami_no_threat";
   case "Situação de tsunami não confirmada.":return "tsunami_unknown";
   case "Atenção. Tsunami. Boletim informativo.":return "tsunami_info";
   case "Temperatura.":return "weather";
   case "Chuva.":return "rain";
   case "Previsão do tempo.":return "forecast";
   case "Storm Tracker.":return "storm";
   case "Possibilidade de granizo.":return "hail";
   case "Defesa Civil. Alerta severo.":return "civil_severe";
   case "Defesa Civil. Alerta extremo.":return "civil_extreme";
   case "Cotações.":return "market";
   case "Resumo diário.":return "summary";
   default:return "";
  }
 }
 static void refreshControls(Context c){Session s=active;if(s==null||!s.spoken||s.player==null||!s.voice.equals(voice(c)))return;try{float level=volume(c,s.voice)/100f;s.player.setVolume(level,level);s.player.setPlaybackParams(new PlaybackParams().allowDefaults().setSpeed(speedPercent(c,s.voice)/100f).setPitch(1f));}catch(RuntimeException ignored){s.status("O aparelho não aceitou o ajuste durante a reprodução; tente ouvir novamente.");}}
 static void interruptPlaying(){if(active!=null&&active.spoken)active.close();}
 private static final class Session {
  final Context c;final Object owner;final String text;final boolean preview;final AudioManager audio;final String voice;
  final long expires=SystemClock.uptimeMillis()+13000;
  MediaPlayer player;AudioFocusRequest focus;
  boolean initialized,closed,spoken;
  final Runnable trySpeak=this::speak,timeout=()->{status("Prazo de reprodução excedido.");close();};
  Session(Context c,Object owner,String text,boolean preview){this.c=c;this.owner=owner;this.text=text;this.preview=preview;voice=TvNarration.voice(c);audio=c.getSystemService(AudioManager.class);}
  void status(String message){Prefs.get(c).edit().putString("narrationStatus",message).apply();}
  boolean usable(){PowerManager p=c.getSystemService(PowerManager.class);return !closed&&active==this&&allowed(c,text,preview)&&(p==null||p.isInteractive())&&audio!=null&&audio.getStreamVolume(AudioManager.STREAM_MUSIC)>0;}
  void begin(){
   if(!usable()){status("Verifique o som, volume de mídia e tela ligada.");close();return;}
   String name=clip(text);
   if(name.isEmpty()){status("Categoria sem áudio gravado.");close();return;}
   status("Preparando narração integrada…");MAIN.postDelayed(timeout,13000);
   try(AssetFileDescriptor fd=c.getAssets().openFd("narration/"+voice+"/"+name+".mp3")){
    player=new MediaPlayer();
    player.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
    player.setDataSource(fd.getFileDescriptor(),fd.getStartOffset(),fd.getLength());
    player.setOnPreparedListener(p->{if(closed||p!=player)return;initialized=true;MAIN.postDelayed(trySpeak,preview?150:1600);});
    player.setOnCompletionListener(p->{if(closed||p!=player)return;status("Áudio integrado reproduzido.");close();});
    player.setOnErrorListener((p,what,extra)->{if(!closed){status("Falha na reprodução de mídia: "+what+"/"+extra);close();}return true;});
    player.prepareAsync();
   }catch(Exception unavailable){status("Não foi possível abrir o áudio integrado.");close();}
  }
  void speak(){
   if(!usable()||!initialized||spoken||SystemClock.uptimeMillis()>expires-1200){status("Narração cancelada: áudio indisponível ou prazo excedido.");close();return;}
   if(TvSounds.playing()){MAIN.postDelayed(trySpeak,150);return;}
   try{
    focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
     .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
     .setOnAudioFocusChangeListener(change->{if(change==AudioManager.AUDIOFOCUS_LOSS||change==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)close();},MAIN).build();
    if(audio.requestAudioFocus(focus)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED){status("A TV não liberou o áudio de mídia.");close();return;}
    float level=TvNarration.volume(c,voice)/100f;player.setVolume(level,level);
    try{player.setPlaybackParams(new PlaybackParams().allowDefaults().setSpeed(speedPercent(c,voice)/100f).setPitch(1f));}catch(RuntimeException ignored){status("Velocidade personalizada indisponível neste aparelho.");}
    spoken=true;player.start();status("Reproduzindo voz integrada.");
   }catch(RuntimeException error){status("Falha ao iniciar a reprodução de mídia.");close();}
  }
  void close(){
   if(closed)return;closed=true;MAIN.removeCallbacks(trySpeak);MAIN.removeCallbacks(timeout);
   if(player!=null){try{player.release();}catch(RuntimeException ignored){}player=null;}
   if(focus!=null){try{audio.abandonAudioFocusRequest(focus);}catch(RuntimeException ignored){}focus=null;}
   if(active==this)active=null;
  }
 }
}
