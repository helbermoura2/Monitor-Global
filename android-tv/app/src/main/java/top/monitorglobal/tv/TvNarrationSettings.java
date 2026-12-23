package top.monitorglobal.tv;
import android.app.*;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.function.BiConsumer;

/**
 * Central de Áudio embutida na página Áudio das Configurações, no mesmo
 * padrão visual da interface nova (fundo OLED, dourado, cartões
 * arredondados e foco do controle com borda dourada). Só apresentação:
 * preferências e comportamento da narração são os mesmos de antes.
 */
final class TvNarrationSettings {
 // Mesma paleta da interface nova de Configurações (MainActivity).
 private static final int SURFACE=0xff111113,EDGE=0xff292729,GOLD=0xffc4a16a,
  INK=0xfff2eee8,MUTED=0xffaaa8a5,TEAL=0xff5fd4c4;
 private TvNarrationSettings(){}

 private static int dp(Activity a,int n){return Math.round(n*a.getResources().getDisplayMetrics().density);}
 private static GradientDrawable glass(Activity a,boolean focus,boolean selected,int radius){
  int top=focus?0xff2b2117:selected?0xff1c1711:0xff131415;
  int middle=focus?0xff17130f:selected?0xff100d09:0xff08090a;
  int bottom=focus?0xff0a0806:0xff030304;
  GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{top,middle,bottom});
  d.setCornerRadius(dp(a,radius));d.setStroke(dp(a,focus?2:1),focus?GOLD:selected?0xff705638:0xff333031);
  return d;
 }
 private static GradientDrawable card(Activity a){
  GradientDrawable d=new GradientDrawable();d.setColor(SURFACE);
  d.setCornerRadius(dp(a,16));d.setStroke(dp(a,1),EDGE);return d;
 }
 private static TextView header(Activity a,String s){
  TextView t=new TextView(a);t.setText(s);t.setTextColor(GOLD);t.setTextSize(15);
  t.setTypeface(null,Typeface.BOLD);t.setLetterSpacing(.08f);
  t.setPadding(dp(a,2),dp(a,10),dp(a,2),dp(a,5));return t;
 }
 private static LinearLayout panel(Activity a,LinearLayout parent){
  LinearLayout box=new LinearLayout(a);box.setOrientation(LinearLayout.VERTICAL);
  box.setBackground(card(a));box.setPadding(dp(a,14),dp(a,10),dp(a,14),dp(a,12));
  LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
  lp.setMargins(0,dp(a,3),0,dp(a,7));parent.addView(box,lp);return box;
 }
 private static void focusable(Activity a,View v,List<View> chain,BiConsumer<View,Boolean> track,boolean leftmost){
  v.setId(View.generateViewId());v.setFocusable(true);
  if(track!=null)track.accept(v,leftmost);
  chain.add(v);
 }
 private static void chainFocus(List<View> chain){
  for(int i=0;i<chain.size();i++){
   if(i>0)chain.get(i).setNextFocusUpId(chain.get(i-1).getId());
   if(i+1<chain.size())chain.get(i).setNextFocusDownId(chain.get(i+1).getId());
  }
 }
 private static Button actionButton(Activity a,String text){
  Button b=new Button(a);b.setText(text);b.setAllCaps(false);b.setTextSize(17);
  b.setTextColor(INK);b.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
  b.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
  b.setMinHeight(dp(a,56));b.setPadding(dp(a,15),dp(a,9),dp(a,15),dp(a,9));
  b.setBackgroundTintList(null);b.setStateListAnimator(null);
  b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
  b.setBackground(glass(a,false,false,12));
  b.setOnFocusChangeListener((v,focused)->{
   int l=b.getPaddingLeft(),t=b.getPaddingTop(),r=b.getPaddingRight(),bt=b.getPaddingBottom();
   b.setBackground(glass(a,focused,false,12));b.setPadding(l,t,r,bt);
  });
  return b;
 }
 private static LinearLayout valueRow(Activity a,String name,TextView value){
  LinearLayout row=new LinearLayout(a);row.setOrientation(LinearLayout.HORIZONTAL);
  row.setGravity(Gravity.CENTER_VERTICAL);
  TextView label=new TextView(a);label.setText(name);label.setTextColor(INK);label.setTextSize(17);
  row.addView(label,new LinearLayout.LayoutParams(0,-2,1f));
  value.setTextColor(GOLD);value.setTextSize(17);value.setTypeface(null,Typeface.BOLD);
  row.addView(value);return row;
 }
 private static SeekBar slider(Activity a,int max,int increment){
  SeekBar bar=new SeekBar(a);bar.setMax(max);bar.setKeyProgressIncrement(increment);
  bar.setProgressTintList(ColorStateList.valueOf(TEAL));
  bar.setThumbTintList(ColorStateList.valueOf(TEAL));
  bar.setProgressBackgroundTintList(ColorStateList.valueOf(EDGE));
  bar.setMinimumHeight(dp(a,44));bar.setPadding(dp(a,8),dp(a,6),dp(a,8),dp(a,6));
  bar.setBackground(glass(a,false,false,12));
  bar.setOnFocusChangeListener((v,focused)->{
   int l=bar.getPaddingLeft(),t=bar.getPaddingTop(),r=bar.getPaddingRight(),b=bar.getPaddingBottom();
   bar.setBackground(glass(a,focused,false,12));bar.setPadding(l,t,r,b);
  });
  return bar;
 }

 /** Adiciona os controles da Central de Áudio ao painel da página Áudio. */
 static void addTo(Activity a,LinearLayout content,BiConsumer<View,Boolean> track){
  List<View> chain=new ArrayList<>();

  // Narracao por tipo: seis chaves independentes (padrao ligado), por
  // cima da chave geral e da de replays. Desligar Severo/extremo nao
  // silencia os outros tipos.
  content.addView(header(a,"NARRAÇÃO POR TIPO"));
  for(int i=0;i<TvNarration.TYPE_KEYS.length;i++){
   String key=TvNarration.TYPE_KEYS[i];
   Switch type=new Switch(a);
   type.setText(TvNarration.TYPE_LABELS[i]);
   type.setTextColor(Color.WHITE);type.setTextSize(17);
   type.setPadding(dp(a,18),dp(a,10),dp(a,18),dp(a,10));
   type.setBackground(card(a));type.setMinHeight(dp(a,64));
   type.setThumbTintList(ColorStateList.valueOf(GOLD));
   type.setChecked(Prefs.get(a).getBoolean(key,true));
   type.setTag("narration-type-"+key);
   type.setOnFocusChangeListener((v,focused)->{
    GradientDrawable d=new GradientDrawable();
    d.setColor(focused?0xff392e23:SURFACE);d.setCornerRadius(dp(a,12));
    d.setStroke(dp(a,focused?2:1),focused?GOLD:EDGE);v.setBackground(d);
   });
   type.setOnCheckedChangeListener((b,on)->{
    Prefs.get(a).edit().putBoolean(key,on).apply();
    if(!on)TvNarration.stop();
   });
   focusable(a,type,chain,track,true);
   LinearLayout.LayoutParams typeLp=new LinearLayout.LayoutParams(-1,-2);
   typeLp.setMargins(0,dp(a,3),0,dp(a,7));content.addView(type,typeLp);
  }
  TextView typeHint=new TextView(a);
  typeHint.setText("Cada tipo liga e desliga sozinho, nos avisos ao vivo e nos replays. Desligar Severo e extremo não silencia sismo, tsunami, temperatura, cotações nem chuva e tempestades.");
  typeHint.setTextColor(MUTED);typeHint.setTextSize(14);
  typeHint.setPadding(dp(a,2),dp(a,2),dp(a,2),dp(a,8));content.addView(typeHint);

  content.addView(header(a,"LOCUTOR"));
  LinearLayout voices=panel(a,content);
  RadioGroup group=new RadioGroup(a);group.setOrientation(RadioGroup.VERTICAL);
  String[] names={"Thiago · Amazon Polly","Miro · Piper (uso não comercial)","Razo · Piper"};
  List<RadioButton> radios=new ArrayList<>();
  for(int i=0;i<TvNarration.VOICES.length;i++){
   RadioButton r=new RadioButton(a);r.setText(names[i]);r.setTextColor(INK);r.setTextSize(17);
   r.setTag(TvNarration.VOICES[i]);r.setMinHeight(dp(a,54));
   r.setPadding(dp(a,14),dp(a,8),dp(a,14),dp(a,8));
   r.setButtonTintList(ColorStateList.valueOf(GOLD));
   r.setOnFocusChangeListener((v,focused)->styleRadio(a,r,focused));
   focusable(a,r,chain,track,true);
   LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
   lp.setMargins(0,dp(a,3),0,dp(a,3));group.addView(r,lp);radios.add(r);
   if(TvNarration.voice(a).equals(r.getTag()))group.check(r.getId());
  }
  voices.addView(group);

  content.addView(header(a,"VELOCIDADE E VOLUME DA VOZ"));
  LinearLayout adjust=panel(a,content);
  TextView speedValue=new TextView(a);adjust.addView(valueRow(a,"Velocidade",speedValue));
  SeekBar speed=slider(a,12,1);focusable(a,speed,chain,track,true);adjust.addView(speed);
  TextView volumeValue=new TextView(a);adjust.addView(valueRow(a,"Volume da voz",volumeValue));
  SeekBar volume=slider(a,100,5);focusable(a,volume,chain,track,true);adjust.addView(volume);
  TextView hint=new TextView(a);hint.setText("← → ajustam o controle focado. Velocidade e volume são salvos por locutor.");
  hint.setTextColor(MUTED);hint.setTextSize(14);hint.setPadding(dp(a,2),dp(a,6),dp(a,2),dp(a,2));
  adjust.addView(hint);
  Button restore=actionButton(a,"Restaurar 1,00x e 85%");
  focusable(a,restore,chain,track,true);
  LinearLayout.LayoutParams restoreLp=new LinearLayout.LayoutParams(-1,-2);
  restoreLp.setMargins(0,dp(a,8),0,0);adjust.addView(restore,restoreLp);

  content.addView(header(a,"RESUMO DINÂMICO"));
  Switch summary=new Switch(a);
  summary.setText("Resumo dinâmico após a frase fixa (voz neural Camila, Dora offline de reserva)");
  summary.setTextColor(Color.WHITE);summary.setTextSize(17);
  summary.setPadding(dp(a,18),dp(a,10),dp(a,18),dp(a,10));
  summary.setBackground(card(a));summary.setMinHeight(dp(a,64));
  summary.setThumbTintList(ColorStateList.valueOf(GOLD));
  summary.setChecked(TvNarration.summaryEnabled(a));
  summary.setOnFocusChangeListener((v,focused)->{
   GradientDrawable d=new GradientDrawable();
   d.setColor(focused?0xff392e23:SURFACE);d.setCornerRadius(dp(a,12));
   d.setStroke(dp(a,focused?2:1),focused?GOLD:EDGE);v.setBackground(d);
  });
  summary.setOnCheckedChangeListener((b,on)->Prefs.get(a).edit().putBoolean(TvNarration.SUMMARY_PREF,on).apply());
  focusable(a,summary,chain,track,true);
  LinearLayout.LayoutParams summaryLp=new LinearLayout.LayoutParams(-1,-2);
  summaryLp.setMargins(0,dp(a,3),0,dp(a,7));content.addView(summary,summaryLp);
  Switch summaryServer=new Switch(a);
  summaryServer.setText("Voz neural do servidor (Camila); sem internet usa a Dora");
  summaryServer.setTextColor(Color.WHITE);summaryServer.setTextSize(17);
  summaryServer.setPadding(dp(a,18),dp(a,10),dp(a,18),dp(a,10));
  summaryServer.setBackground(card(a));summaryServer.setMinHeight(dp(a,64));
  summaryServer.setThumbTintList(ColorStateList.valueOf(GOLD));
  summaryServer.setChecked(TvNarration.summaryServerEnabled(a));
  summaryServer.setOnFocusChangeListener((v,focused)->{
   GradientDrawable d=new GradientDrawable();
   d.setColor(focused?0xff392e23:SURFACE);d.setCornerRadius(dp(a,12));
   d.setStroke(dp(a,focused?2:1),focused?GOLD:EDGE);v.setBackground(d);
  });
  summaryServer.setOnCheckedChangeListener((b,on)->Prefs.get(a).edit().putBoolean(TvNarration.SUMMARY_SERVER_PREF,on).apply());
  focusable(a,summaryServer,chain,track,true);
  LinearLayout.LayoutParams summaryServerLp=new LinearLayout.LayoutParams(-1,-2);
  summaryServerLp.setMargins(0,dp(a,3),0,dp(a,7));content.addView(summaryServer,summaryServerLp);
  LinearLayout summaryAdjust=panel(a,content);
  TextView summarySpeedValue=new TextView(a);
  summaryAdjust.addView(valueRow(a,"Velocidade do resumo",summarySpeedValue));
  SeekBar summarySpeed=slider(a,8,1);focusable(a,summarySpeed,chain,track,true);
  summaryAdjust.addView(summarySpeed);
  TextView summaryHint=new TextView(a);
  summaryHint.setText("← → ajustam a fala do resumo (0,70x a 1,10x). Padrão 0,90x, mais calmo que 1,00x.");
  summaryHint.setTextColor(MUTED);summaryHint.setTextSize(14);
  summaryHint.setPadding(dp(a,2),dp(a,6),dp(a,2),dp(a,2));
  summaryAdjust.addView(summaryHint);

  content.addView(header(a,"TESTAR UMA DAS 22 FRASES"));
  LinearLayout test=panel(a,content);
  int[] phraseIndex={0};
  Button phrase=actionButton(a,"");
  phrase.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
  Runnable showPhrase=()->phrase.setText("◀  "+TvNarration.PHRASES[phraseIndex[0]]
   +"\nFrase "+(phraseIndex[0]+1)+" de "+TvNarration.PHRASES.length+" · ← → trocar  ▶");
  showPhrase.run();
  phrase.setContentDescription("Frase de teste. Use esquerda e direita para trocar.");
  phrase.setOnKeyListener((v,key,event)->{
   if(event.getAction()!=KeyEvent.ACTION_DOWN)return false;
   if(key==KeyEvent.KEYCODE_DPAD_LEFT||key==KeyEvent.KEYCODE_DPAD_RIGHT){
    int step=key==KeyEvent.KEYCODE_DPAD_RIGHT?1:-1;
    phraseIndex[0]=(phraseIndex[0]+step+TvNarration.PHRASES.length)%TvNarration.PHRASES.length;
    showPhrase.run();return true;
   }
   return false;
  });
  phrase.setOnClickListener(v->{
   phraseIndex[0]=(phraseIndex[0]+1)%TvNarration.PHRASES.length;showPhrase.run();
  });
  focusable(a,phrase,chain,track,false);
  test.addView(phrase,new LinearLayout.LayoutParams(-1,-2));
  LinearLayout testRow=new LinearLayout(a);testRow.setOrientation(LinearLayout.HORIZONTAL);
  LinearLayout.LayoutParams rowLp=new LinearLayout.LayoutParams(-1,-2);
  rowLp.setMargins(0,dp(a,8),0,0);test.addView(testRow,rowLp);
  Button play=actionButton(a,"Ouvir frase selecionada");
  play.setGravity(Gravity.CENTER);play.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
  focusable(a,play,chain,track,true);
  LinearLayout.LayoutParams playLp=new LinearLayout.LayoutParams(0,-2,1f);
  playLp.setMargins(0,0,dp(a,3),0);testRow.addView(play,playLp);
  Button stop=actionButton(a,"Parar teste");
  stop.setGravity(Gravity.CENTER);stop.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
  focusable(a,stop,chain,track,false);
  LinearLayout.LayoutParams stopLp=new LinearLayout.LayoutParams(0,-2,1f);
  stopLp.setMargins(dp(a,3),0,0,0);testRow.addView(stop,stopLp);
  play.setNextFocusRightId(stop.getId());stop.setNextFocusLeftId(play.getId());

  TextView credits=new TextView(a);
  credits.setText("Thiago: áudio fornecido pelo titular da conta AWS. Resumo: Camila neural (Amazon Polly) via servidor do Argos; sem internet, Dora offline (Kokoro, Apache 2.0). Miro: TigreGotico Lda, CC BY-NC-ND 4.0. Razo: Lucasllfs, MIT.");
  credits.setTextColor(MUTED);credits.setTextSize(14);
  credits.setPadding(dp(a,2),dp(a,4),dp(a,2),dp(a,8));content.addView(credits);

  boolean[] syncing={false};
  Runnable sync=()->{
   syncing[0]=true;String v=TvNarration.voice(a);
   int s=TvNarration.speedPercent(a,v),level=TvNarration.volume(a,v);
   speed.setProgress((s-70)/5);volume.setProgress(level);
   int summaryS=TvNarration.summarySpeedPercent(a);
   summarySpeed.setProgress((summaryS-70)/5);
   summarySpeedValue.setText(String.format(Locale.ROOT,"%.2fx",summaryS/100f));
   speedValue.setText(String.format(Locale.ROOT,"%.2fx",s/100f));
   volumeValue.setText(level+"%");
   for(RadioButton r:radios)styleRadio(a,r,r.hasFocus());
   syncing[0]=false;
  };
  group.setOnCheckedChangeListener((g,id)->{
   View v=g.findViewById(id);if(v==null)return;
   TvNarration.stop();
   Prefs.get(a).edit().putString(TvNarration.VOICE_PREF,(String)v.getTag()).apply();
   sync.run();
  });
  speed.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
   public void onProgressChanged(SeekBar bar,int n,boolean user){
    if(syncing[0])return;int value=70+5*n;
    Prefs.get(a).edit().putInt("narrationSpeed_"+TvNarration.voice(a),value).apply();
    speedValue.setText(String.format(Locale.ROOT,"%.2fx",value/100f));
    TvNarration.refreshControls(a);
   }
   public void onStartTrackingTouch(SeekBar b){}
   public void onStopTrackingTouch(SeekBar b){}
  });
  volume.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
   public void onProgressChanged(SeekBar bar,int n,boolean user){
    if(syncing[0])return;
    Prefs.get(a).edit().putInt("narrationVolume_"+TvNarration.voice(a),n).apply();
    volumeValue.setText(n+"%");TvNarration.refreshControls(a);
   }
   public void onStartTrackingTouch(SeekBar b){}
   public void onStopTrackingTouch(SeekBar b){}
  });
  summarySpeed.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
   public void onProgressChanged(SeekBar bar,int n,boolean user){
    if(syncing[0])return;int value=70+5*n;
    Prefs.get(a).edit().putInt(TvNarration.SUMMARY_SPEED_PREF,value).apply();
    summarySpeedValue.setText(String.format(Locale.ROOT,"%.2fx",value/100f));
    TvNarration.refreshControls(a);
   }
   public void onStartTrackingTouch(SeekBar b){}
   public void onStopTrackingTouch(SeekBar b){}
  });
  restore.setOnClickListener(v->{
   String name=TvNarration.voice(a);
   Prefs.get(a).edit().putInt("narrationSpeed_"+name,100).putInt("narrationVolume_"+name,85).apply();
   sync.run();TvNarration.refreshControls(a);
  });
  play.setOnClickListener(v->{
   if(TvNarration.volume(a,TvNarration.voice(a))==0){
    Toast.makeText(a,"Aumente o volume da voz.",Toast.LENGTH_SHORT).show();return;
   }
   TvNarration.announce(a,play,TvNarration.PHRASES[phraseIndex[0]],true);
  });
  stop.setOnClickListener(v->TvNarration.cancel(play));
  chainFocus(chain);
  sync.run();
 }
 private static void styleRadio(Activity a,RadioButton r,boolean focused){
  int l=r.getPaddingLeft(),t=r.getPaddingTop(),rt=r.getPaddingRight(),b=r.getPaddingBottom();
  r.setBackground(glass(a,focused,r.isChecked(),12));r.setPadding(l,t,rt,b);
  r.setTextColor(r.isChecked()?INK:MUTED);
 }
}
