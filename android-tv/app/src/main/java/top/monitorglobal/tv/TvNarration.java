package top.monitorglobal.tv;

import android.content.Context;
import android.media.*;
import android.os.*;
import android.speech.tts.*;
import java.util.*;

/** Short category announcements, local installed pt-BR voice only. Never changes TV volume. */
final class TvNarration {
 static final String PREF="newsNarration";
 private static final Handler MAIN=new Handler(Looper.getMainLooper());
 private static final Locale PT=Locale.forLanguageTag("pt-BR");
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
 private static final class Session {
  final Context c;final Object owner;final String text;final boolean preview;final AudioManager audio;
  final long expires=SystemClock.uptimeMillis()+8500;
  TextToSpeech tts;AudioFocusRequest focus;
  boolean initialized,closed,spoken;
  final Runnable trySpeak=this::speak,timeout=()->{status("Tempo de resposta da voz excedido.");close();};
  Session(Context c,Object owner,String text,boolean preview){this.c=c;this.owner=owner;this.text=text;this.preview=preview;audio=c.getSystemService(AudioManager.class);}
  void status(String message){Prefs.get(c).edit().putString("narrationStatus",message).apply();}
  boolean usable(){PowerManager p=c.getSystemService(PowerManager.class);return !closed&&active==this&&enabled(c)&&(p==null||p.isInteractive())&&audio!=null&&audio.getStreamVolume(AudioManager.STREAM_MUSIC)>0;}
  void begin(){
   if(!usable()){status("Narração indisponível: verifique volume de mídia e tela ligada.");close();return;}
   status("Preparando voz local…");MAIN.postDelayed(timeout,8500);
   try{tts=new TextToSpeech(c,result->MAIN.post(()->init(result)));}
   catch(RuntimeException unavailable){status("Narração local indisponível.");close();}
  }
  void init(int result){
   if(!usable()||tts==null){close();return;}
   if(result!=TextToSpeech.SUCCESS){status("Motor de voz indisponível.");close();return;}
   try{
    Set<Voice> voices=tts.getVoices();Voice selected=null;
    if(voices!=null)for(Voice voice:voices)if(PT.equals(voice.getLocale())&&!voice.isNetworkConnectionRequired()&&(voice.getFeatures()==null||!voice.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED))){
     if(selected==null||voice.getQuality()>selected.getQuality())selected=voice;
    }
    if(selected==null||tts.setVoice(selected)!=TextToSpeech.SUCCESS){status("Instale uma voz local em português do Brasil nas configurações da TV.");close();return;}
    tts.setSpeechRate(.95f);tts.setPitch(1f);
    AudioAttributes attributes=new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
    tts.setAudioAttributes(attributes);
    tts.setOnUtteranceProgressListener(new UtteranceProgressListener(){
     public void onStart(String id){}
     public void onDone(String id){MAIN.post(()->{if(closed)return;status("Narração enviada ao áudio da TV.");close();});}
     public void onError(String id){MAIN.post(()->{if(closed)return;status("Falha no motor de voz.");close();});}
    });
    initialized=true;MAIN.postDelayed(trySpeak,preview?100:1800);
   }catch(RuntimeException error){status("Voz local indisponível.");close();}
  }
  void speak(){
   if(!usable()||!initialized||spoken||SystemClock.uptimeMillis()>expires-2200){status("Narração cancelada: áudio indisponível ou prazo excedido.");close();return;}
   // Wait for the existing event cue; never overlap two Argos sounds.
   if(TvSounds.playing()){MAIN.postDelayed(trySpeak,150);return;}
   try{
    focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
      .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
      .setOnAudioFocusChangeListener(change->{if(change==AudioManager.AUDIOFOCUS_LOSS||change==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)close();},MAIN).build();
    if(audio.requestAudioFocus(focus)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED){status("A TV não liberou o áudio para narração.");close();return;}
    Bundle options=new Bundle();options.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME,TvSounds.volume(c)/100f);
    spoken=true;
    if(tts.speak(text,TextToSpeech.QUEUE_FLUSH,options,"argos-news")!=TextToSpeech.SUCCESS){status("Narração não iniciada.");close();}
   }catch(RuntimeException error){status("Narração indisponível.");close();}
  }
  void close(){
   if(closed)return;closed=true;MAIN.removeCallbacks(trySpeak);MAIN.removeCallbacks(timeout);
   if(tts!=null){try{tts.stop();tts.shutdown();}catch(RuntimeException ignored){}tts=null;}
   if(focus!=null){try{audio.abandonAudioFocusRequest(focus);}catch(RuntimeException ignored){}focus=null;}
   if(active==this)active=null;
  }
 }
}
