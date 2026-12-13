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

/** A national view of supercell evidence, with an offline documented replay. */
public final class SupercellActivity extends Activity {
 private static final int PURPLE=0xffd8adff;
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
 private int frame=-1;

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
  Button replay=button(controls,"Replay histórico");
  next=button(controls,"Próximo ponto");
  button(controls,"Voltar").setOnClickListener(v->finish());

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

  live.setOnClickListener(v->show(-1));
  replay.setOnClickListener(v->show(0));
  next.setOnClickListener(v->show((frame+1)%REPLAY.length));
  int restored=saved==null?-1:saved.getInt("frame",-1);
  show(restored>=0&&restored<REPLAY.length?restored:-1);
  (frame<0?live:replay).requestFocus();
 }

 @Override protected void onSaveInstanceState(Bundle out){
  super.onSaveInstanceState(out);
  out.putInt("frame",frame);
 }

 private void show(int requestedFrame){
  frame=requestedFrame;
  HistoricalPoint point=frame<0?null:REPLAY[frame];
  next.setEnabled(point!=null);
  map.show(point);
  if(point==null){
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

  SupercellMap(Context context){
   super(context);
   national=WeatherBroadcastCartography.stateLines(context,InfraredPlan.BRAZIL);
   regional=WeatherBroadcastCartography.stateLines(context,REPLAY_SCOPE);
  }

  void show(HistoricalPoint point){
   this.point=point;
   setContentDescription(point==null?"Mapa do Brasil. Dados insuficientes.":
     "Mapa histórico. Marcador aproximado em "+point.place+".");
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
