package top.monitorglobal.tv;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** A national view of supercell evidence, with an offline documented replay. */
public final class SupercellActivity extends Activity {
 private static final int PURPLE=0xffd8adff, MODEL_INK=0xff6bc5ed;
 private static final int LIVE=-1, TRIAGE=-2, EXPERIMENT=-3;
 private static final InfraredPlan.Scope REPLAY_SCOPE=
   new InfraredPlan.Scope("SUDESTE", -49.3, -24.5, -44.5, -20.9);
 private static final HistoricalPoint[] REPLAY={
   new HistoricalPoint("Campinas – SP", -47.06, -22.91, "00h22"),
   new HistoricalPoint("Morungaba – SP", -46.79, -22.88, "00h52")
 };
 private static final class HistoricalPoint {
  final String place, time;
  final double lon, lat;

  HistoricalPoint(String place,double lon,double lat,String time){
   this.place=place;
   this.lon=lon;
   this.lat=lat;
   this.time=time;
  }
 }

 private TextView status, location, details, source;
 private Button next;
 private SupercellMap map;
 private int frame=LIVE;
 private final ExecutorService worker=Executors.newSingleThreadExecutor();
 private NationalStormClient request;
 private String radarCursor="";
 private final Runnable refresh=()->load();

 @Override public void onCreate(Bundle saved){
  super.onCreate(saved);
  getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,WindowManager.LayoutParams.FLAG_FULLSCREEN);
  LinearLayout root=new LinearLayout(this);
  root.setOrientation(LinearLayout.VERTICAL);
  root.setBackgroundColor(Color.BLACK);
  root.setPadding(dp(24),dp(12),dp(24),dp(12));
  setContentView(root);

  TextView title=text("Suspeita de supercélula · Brasil",24,Color.WHITE);
  title.setTypeface(Typeface.DEFAULT_BOLD);
  root.addView(title);

  LinearLayout controls=new LinearLayout(this);
  root.addView(controls);
  Button live=button(controls,"Ao vivo");
  Button triage=button(controls,"Triagem por modelo");
  Button radar=button(controls,"Radar + modelo");
  LinearLayout replayControls=new LinearLayout(this);
  root.addView(replayControls);
  Button replay=button(replayControls,"Replay histórico");
  next=button(replayControls,"Próximo ponto");
  button(replayControls,"Voltar").setOnClickListener(v->finish());

  LinearLayout content=new LinearLayout(this);
  root.addView(content,new LinearLayout.LayoutParams(-1,0,1));
  map=new SupercellMap(this);
  content.addView(map,new LinearLayout.LayoutParams(0,-1,3));
  LinearLayout info=new LinearLayout(this);
  info.setOrientation(LinearLayout.VERTICAL);
  info.setPadding(dp(16),dp(12),0,0);
  content.addView(info,new LinearLayout.LayoutParams(0,-1,2));
  status=text("",17,PURPLE);
  location=text("",20,Color.WHITE);
  details=text("",16,0xffd6dbe3);
  source=text("",14,0xffb6c1d2);
  for(TextView label:new TextView[]{status,location,details,source}){
   label.setPadding(0,0,0,dp(8));
   info.addView(label);
  }

  live.setOnClickListener(v->show(LIVE));
  triage.setOnClickListener(v->show(TRIAGE));
  radar.setOnClickListener(v->show(EXPERIMENT));
  replay.setOnClickListener(v->show(0));
  next.setOnClickListener(v->show((frame+1)%REPLAY.length));
  int restored=saved==null?-1:saved.getInt("frame",-1);
  show(restored==EXPERIMENT||restored==TRIAGE||restored>=0&&restored<REPLAY.length?restored:LIVE);
  (frame==EXPERIMENT?radar:frame==TRIAGE?triage:frame==LIVE?live:replay).requestFocus();
 }

 @Override protected void onSaveInstanceState(Bundle out){
  super.onSaveInstanceState(out);
  out.putInt("frame",frame);
 }

 private void show(int requestedFrame){
  cancelTriage();
  frame=requestedFrame;
  HistoricalPoint point=frame<0?null:REPLAY[frame];
  next.setEnabled(point!=null);
  map.show(point);
  if(frame==EXPERIMENT){
   status.setText("CANDIDATOS EXPERIMENTAIS · BRASIL");
   location.setText("Comparando radar e modelo…");
   details.setText("Núcleos persistentes em dois quadros INPE, perto de uma amostra de modelo favorável.");
   source.setText("Rotação não verificada. Cobertura depende dos radares com pares recentes.");
   load();
  }else if(frame==TRIAGE){
   status.setText("TRIAGEM POR MODELO · BRASIL");
   location.setText("Consultando modelos…");
   details.setText("Pontos amostrados com CAPE ≥ 1.000 J/kg e cisalhamento 850–500 hPa ≥ 15 m/s.");
   source.setText("Quadrados azuis: ambiente favorável estimado. A rotação ainda requer dados Doppler.");
   load();
  }else if(point==null){
   status.setText("AO VIVO · DADOS INSUFICIENTES");
   location.setText("Brasil");
   details.setText("Sem fonte operacional de velocidade radial Doppler ou de detecção de mesociclones integrada ao Argos.");
   source.setText("Nenhuma observação disponível para esta camada.");
  }else{
   status.setText("REPLAY HISTÓRICO · "+(frame+1)+"/"+REPLAY.length);
   location.setText(point.place);
   details.setText("05/06/2016 · por volta de "+point.time+" BRT\nTrajeto documentado da supercélula. O marcador indica o município em posição aproximada.");
   source.setText("Fonte: radar Doppler de Bauru (IPMet), análise publicada em WCD Discussions.\nDOI: 10.5194/wcd-2021-35");
  }
 }

 private void load(){
  if(frame==EXPERIMENT)loadExperimental();
  else if(frame==TRIAGE)loadTriage();
 }

 private void loadExperimental(){
  if(request!=null||isFinishing())return;
  NationalStormClient client=new NationalStormClient(getApplicationContext());
  request=client;
  String cursor=radarCursor;
  worker.execute(()->{
   NationalStormClient.ExperimentalScan result=null;
   try(NationalStormClient ignored=client){
    result=client.experimental(System.currentTimeMillis(),cursor);
   }catch(Exception unavailable){
    // No candidates are shown without both sources.
   }
   NationalStormClient.ExperimentalScan scan=result;
   runOnUiThread(()->{
    if(request!=client||frame!=EXPERIMENT||isFinishing())return;
    request=null;
    if(scan!=null)radarCursor=scan.cursor;
    map.showCandidates(scan==null?Collections.emptyList():scan.candidates);
    location.setText(scan==null||scan.compared==0?"Dados insuficientes":
      scan.candidates.size()+" candidato(s) nesta rodada");
    source.setText(scan==null?"INPE e Open-Meteo · consulta indisponível. Rotação não verificada.":
      "INPE e Open-Meteo · "+scan.compared+"/"+scan.eligible+" radares elegíveis comparados nesta rodada. Rotação não verificada.");
    map.postDelayed(refresh,5*60000L);
   });
  });
 }

 private void loadTriage(){
  if(frame!=TRIAGE||request!=null||isFinishing())return;
  NationalStormClient client=new NationalStormClient(getApplicationContext());
  request=client;
  worker.execute(()->{
   NationalStormClient.Forecast result=null;
   try(NationalStormClient ignored=client){
    result=client.environment(System.currentTimeMillis());
   }catch(Exception unavailable){
    // Leave the model layer empty when the catalogue is missing or expired.
   }
   NationalStormClient.Forecast forecast=result;
   runOnUiThread(()->{
    if(request!=client||frame!=TRIAGE||isFinishing())return;
    request=null;
    List<NationalStormClient.Potential> points=new ArrayList<>();
    Set<String> seen=new HashSet<>();
    if(forecast!=null)for(NationalStormClient.Potential point:forecast.potential){
     if(seen.add(point.lat+"/"+point.lon))points.add(point);
    }
    map.showModel(points);
    location.setText(forecast==null?"Triagem temporariamente indisponível":
      points.size()+" ponto(s) favorável(is) na amostragem");
    source.setText(forecast==null?"Aguardando dados de modelo atualizados. A rotação requer dados Doppler.":
      "Quadrados azuis: estimativa de modelo. Fonte: Open-Meteo · "+BrDates.dateTime(forecast.at)+
      "\nA rotação requer dados Doppler.");
    map.postDelayed(refresh,5*60000L);
   });
  });
 }

 private void cancelTriage(){
  map.removeCallbacks(refresh);
  if(request!=null){request.close();request=null;}
 }

 @Override protected void onStop(){
  cancelTriage();
  if(frame==TRIAGE||frame==EXPERIMENT)map.show(null);
  super.onStop();
 }

 @Override protected void onStart(){
  super.onStart();
  load();
 }

 @Override protected void onDestroy(){
  cancelTriage();
  worker.shutdownNow();
  super.onDestroy();
 }

 private Button button(LinearLayout parent,String label){
  Button button=new Button(this);
  button.setText(label);
  button.setAllCaps(false);
  parent.addView(button);
  return button;
 }

 private TextView text(String value,int size,int color){
  TextView label=new TextView(this);
  label.setText(value);
  label.setTextSize(size);
  label.setTextColor(color);
  return label;
 }

 private int dp(int value){
  return Math.round(value*getResources().getDisplayMetrics().density);
 }

 private static final class SupercellMap extends View {
  private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Path national, regional;
  private HistoricalPoint point;
  private List<NationalStormClient.Potential> model=Collections.emptyList();
  private List<StormTrack> candidates=Collections.emptyList();

  SupercellMap(Context context){
   super(context);
   national=WeatherBroadcastCartography.stateLines(context,InfraredPlan.BRAZIL);
   regional=WeatherBroadcastCartography.stateLines(context,REPLAY_SCOPE);
  }

  void show(HistoricalPoint point){
   this.point=point;
   model=Collections.emptyList();
   candidates=Collections.emptyList();
   setContentDescription(point==null?"Mapa do Brasil. Dados insuficientes.":
     "Mapa histórico. Marcador aproximado em "+point.place+".");
   invalidate();
  }

  void showModel(List<NationalStormClient.Potential> model){
   this.model=model;
   setContentDescription("Mapa da triagem por modelo. "+model.size()+" pontos favoráveis na amostragem.");
   invalidate();
  }

  void showCandidates(List<StormTrack> candidates){
   this.candidates=candidates;
   setContentDescription("Mapa experimental. "+candidates.size()+" candidatos. Rotação não verificada.");
   invalidate();
  }

  @Override protected void onDraw(Canvas canvas){
   super.onDraw(canvas);
   canvas.drawColor(0xff0b1422);
   InfraredPlan.Scope scope=point==null?InfraredPlan.BRAZIL:REPLAY_SCOPE;
   float scale=.92f*Math.min(getWidth()/(float)InfraredPlan.WIDTH,getHeight()/(float)scope.height);
   canvas.save();
   canvas.translate((getWidth()-InfraredPlan.WIDTH*scale)/2,(getHeight()-scope.height*scale)/2);
   canvas.scale(scale,scale);
   canvas.clipRect(0,0,InfraredPlan.WIDTH,scope.height);
   paint.setColor(0xff8094a8);
   paint.setStyle(Paint.Style.STROKE);
   paint.setStrokeWidth(2.5f);
   canvas.drawPath(point==null?national:regional,paint);
   paint.setColor(MODEL_INK);
   for(NationalStormClient.Potential sample:model){
    float x=scope.x(sample.lon),y=scope.y(sample.lat);
    canvas.drawRect(x-7,y-7,x+7,y+7,paint);
   }
   paint.setColor(PURPLE);
   paint.setStrokeWidth(4);
   for(StormTrack sample:candidates){
    if(sample.fresh(System.currentTimeMillis()))canvas.drawCircle(scope.x(sample.lon),scope.y(sample.lat),12,paint);
   }
   if(point!=null){
    float x=scope.x(point.lon),y=scope.y(point.lat);
    paint.setColor(PURPLE);
    paint.setStrokeWidth(5);
    canvas.drawCircle(x,y,19,paint);
    paint.setStyle(Paint.Style.FILL);
    canvas.drawCircle(x,y,7,paint);
   }
   canvas.restore();
  }
 }
}
