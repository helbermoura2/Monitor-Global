package top.monitorglobal.tv;
import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.view.*;
import android.widget.*;
import java.util.Locale;

/** Independent persistent controls, accessible using the TV remote. */
final class TvNarrationSettings {
 private static TextView label(Activity a,String s){TextView t=new TextView(a);t.setText(s);t.setTextColor(Color.WHITE);t.setTextSize(17);return t;}
 static void show(Activity a){
  LinearLayout content=new LinearLayout(a);content.setOrientation(LinearLayout.VERTICAL);int p=Math.round(18*a.getResources().getDisplayMetrics().density);content.setPadding(p,p,p,p);
  ScrollView scroll=new ScrollView(a);scroll.addView(content);
  TextView voice=label(a,"Locutor");content.addView(voice);
  RadioGroup group=new RadioGroup(a);group.setOrientation(RadioGroup.VERTICAL);
  String[] names={"Thiago · Amazon Polly","Miro · Piper (uso não comercial)","Razo · Piper"};
  for(int i=0;i<TvNarration.VOICES.length;i++){RadioButton r=new RadioButton(a);r.setText(names[i]);r.setTextColor(Color.WHITE);r.setId(View.generateViewId());r.setTag(TvNarration.VOICES[i]);group.addView(r);if(TvNarration.voice(a).equals(r.getTag()))group.check(r.getId());}
  content.addView(group);
  TextView speedLabel=label(a,"");content.addView(speedLabel);
  SeekBar speed=new SeekBar(a);speed.setMax(12);speed.setKeyProgressIncrement(1);content.addView(speed);
  TextView volumeLabel=label(a,"");content.addView(volumeLabel);
  SeekBar volume=new SeekBar(a);volume.setMax(100);volume.setKeyProgressIncrement(5);content.addView(volume);
  boolean[] syncing={false};
  Runnable sync=()->{syncing[0]=true;String v=TvNarration.voice(a);int s=TvNarration.speedPercent(a,v),level=TvNarration.volume(a,v);speed.setProgress((s-70)/5);volume.setProgress(level);speedLabel.setText(String.format(Locale.ROOT,"Velocidade: %.2fx",s/100f));volumeLabel.setText("Volume da voz: "+level+"%");syncing[0]=false;};
  group.setOnCheckedChangeListener((g,id)->{View v=g.findViewById(id);if(v==null)return;TvNarration.stop();Prefs.get(a).edit().putString(TvNarration.VOICE_PREF,(String)v.getTag()).apply();sync.run();});
  speed.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar bar,int n,boolean user){if(syncing[0])return;int value=70+5*n;Prefs.get(a).edit().putInt("narrationSpeed_"+TvNarration.voice(a),value).apply();speedLabel.setText(String.format(Locale.ROOT,"Velocidade: %.2fx",value/100f));TvNarration.refreshControls(a);}public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}});
  volume.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar bar,int n,boolean user){if(syncing[0])return;Prefs.get(a).edit().putInt("narrationVolume_"+TvNarration.voice(a),n).apply();volumeLabel.setText("Volume da voz: "+n+"%");TvNarration.refreshControls(a);}public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}});
  Button restore=new Button(a);restore.setText("Restaurar 1,00x e 85%");restore.setOnClickListener(v->{String name=TvNarration.voice(a);Prefs.get(a).edit().putInt("narrationSpeed_"+name,100).putInt("narrationVolume_"+name,85).apply();sync.run();TvNarration.refreshControls(a);});content.addView(restore);
  CheckBox summary=new CheckBox(a);summary.setText("Resumo dinâmico após a frase fixa (magnitude e lugar, voz Razo)");summary.setTextColor(Color.WHITE);summary.setChecked(TvNarration.summaryEnabled(a));summary.setOnCheckedChangeListener((b,on)->Prefs.get(a).edit().putBoolean(TvNarration.SUMMARY_PREF,on).apply());content.addView(summary);
  content.addView(label(a,"TESTAR UMA DAS 22 FRASES"));
  Spinner phrases=new Spinner(a);ArrayAdapter<String> adapter=new ArrayAdapter<>(a,android.R.layout.simple_spinner_item,TvNarration.PHRASES);adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);phrases.setAdapter(adapter);content.addView(phrases);
  Button play=new Button(a);play.setText("Ouvir frase selecionada");play.setOnClickListener(v->{if(TvNarration.volume(a,TvNarration.voice(a))==0){Toast.makeText(a,"Aumente o volume da voz.",Toast.LENGTH_SHORT).show();return;}TvNarration.announce(a,content,(String)phrases.getSelectedItem(),true);});content.addView(play);
  Button stop=new Button(a);stop.setText("Parar teste");stop.setOnClickListener(v->TvNarration.cancel(content));content.addView(stop);
  content.addView(label(a,"Thiago: áudio fornecido pelo titular da conta AWS. Miro: TigreGotico Lda, CC BY-NC-ND 4.0. Razo: Lucasllfs, MIT. As vozes são reproduzidas offline."));
  sync.run();
  AlertDialog d=new AlertDialog.Builder(a).setTitle("ARGOS ORBIS · CENTRAL DE ÁUDIO").setView(scroll).setPositiveButton("Fechar",null).create();d.setOnDismissListener(v->TvNarration.cancel(content));d.show();
 }
}
