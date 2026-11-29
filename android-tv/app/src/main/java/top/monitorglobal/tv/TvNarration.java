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
 static String seismic(Alert a,boolean demo,boolean replay,boolean regional){
  if(a==null||demo||replay)return "";
  Alert t="tsunami".equals(a.kind)?a:a.companion;
  if(t!=null&&"tsunami".equals(t.kind)){
   if("noThreat".equals(t.state))return "";
   if("warning".equals(t.state)||"watch".equals(t.state)||"advisory".equals(t.state))return "Boletim de tsunami.";
   if("ended".equals(t.state))return "Atualização do boletim de tsunami.";
   return "Informação de tsunami.";
  }
  if(!"earthquake".equals(a.kind))return "";
  if(regional)return "Sismo regional.";
  if("BR".equalsIgnoreCase(a.countryCode)||"USGS_BR".equalsIgnoreCase(a.catalog)||"USP".equalsIgnoreCase(a.catalog))return "Sismo no Brasil.";
  return "Breaking News. Alerta sísmico.";
 }
 static String category(String words,boolean demo,boolean replay){return demo||replay?"":words;}
 static boolean enabled(Context c){return Prefs.get(c).getBoolean(PREF,false)&&Prefs.get(c).getBoolean("sound",true)&&TvSounds.volume(c)>0;}
 static void announce(Context c,Object owner,String text,boolean preview){
  if(text==null||text.isEmpty())return;
  Context app=c.getApplicationContext();
  if(!enabled(app))return;
  if(active!=null)active.close();
  Session session=new Session(app,owner,text,preview);active=session;
  session.begin();
 }
 static void cancel(Object owner){if(active!=null&&active.owner==owner)active.close();}
 static void stop(){if(active!=null)active.close();}
 static String clip(String text){
  switch(text){
   case "Breaking News. Alerta sísmico.":return "global";
   case "Sismo no Brasil.":return "brasil";
   case "Sismo regional.":return "regional";
   case "Boletim de tsunami.":return "tsunami";
   case "Atualização do boletim de tsunami.":return "tsunami_update";
   case "Informação de tsunami.":return "tsunami_info";
   case "Temperatura. Boletim do tempo.":return "weather";
   case "Chuva.":return "rain";
   case "Cotação. Brent e dólar.":return "market";
   case "Resumo sísmico diário.":return "summary";
   case "Teste de narração. Breaking News. Argos Orbis.":return "test";
   default:return "";
  }
 }
 static void interruptPlaying(){if(active!=null&&active.spoken)active.close();}
 private static final class Session {
  final Context c;final Object owner;final String text;final boolean preview;final AudioManager audio;
  final long expires=SystemClock.uptimeMillis()+8500;
  MediaPlayer player;AudioFocusRequest focus;
  boolean initialized,closed,spoken;
  final Runnable trySpeak=this::speak,timeout=()->{status("Prazo de reprodução excedido.");close();};
  Session(Context c,Object owner,String text,boolean preview){this.c=c;this.owner=owner;this.text=text;this.preview=preview;audio=c.getSystemService(AudioManager.class);}
  void status(String message){Prefs.get(c).edit().putString("narrationStatus",message).apply();}
  boolean usable(){PowerManager p=c.getSystemService(PowerManager.class);return !closed&&active==this&&enabled(c)&&(p==null||p.isInteractive())&&audio!=null&&audio.getStreamVolume(AudioManager.STREAM_MUSIC)>0;}
  void begin(){
   if(!usable()){status("Verifique o som, volume de mídia e tela ligada.");close();return;}
   String name=clip(text);
   if(name.isEmpty()){status("Categoria sem áudio gravado.");close();return;}
   status("Preparando narração integrada…");MAIN.postDelayed(timeout,8500);
   try(AssetFileDescriptor fd=c.getAssets().openFd("narration/"+name+".wav")){
    player=new MediaPlayer();
    player.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
    player.setDataSource(fd.getFileDescriptor(),fd.getStartOffset(),fd.getLength());
    player.setOnPreparedListener(p->{if(closed||p!=player)return;initialized=true;MAIN.postDelayed(trySpeak,preview?0:1200);});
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
    float volume=TvSounds.volume(c)/100f;player.setVolume(volume,volume);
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
