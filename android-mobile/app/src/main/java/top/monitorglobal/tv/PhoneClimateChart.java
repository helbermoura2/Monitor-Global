package top.monitorglobal.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.View;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Lightweight 24-hour line/area chart; no animation loop. */
final class PhoneClimateChart extends View {
 private static final ZoneId BRASILIA=ZoneId.of("America/Sao_Paulo");
 private static final DateTimeFormatter CLOCK=DateTimeFormatter.ofPattern("HH:mm",Locale.ROOT);
 private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
 private final long[] times;
 private final double[] values;
 private final String unit,label;
 private final int color;
 private final boolean zeroBaseline;
 private final float density;

 PhoneClimateChart(Context context,long[] times,double[] values,String unit,int color,boolean zeroBaseline,String label){
  super(context);
  this.times=times.clone();this.values=values.clone();this.unit=unit;this.color=color;
  this.zeroBaseline=zeroBaseline;this.label=label;
  density=getResources().getDisplayMetrics().density;
  setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
  double min=Double.POSITIVE_INFINITY,max=Double.NEGATIVE_INFINITY;
  for(double value:values)if(Double.isFinite(value)){min=Math.min(min,value);max=Math.max(max,value);}
  setContentDescription(Double.isFinite(min)
   ?label+" nas próximas 24 horas. Mínimo "+PhoneClimateForecast.number(min)+" "+unit+
    ", máximo "+PhoneClimateForecast.number(max)+" "+unit+"."
   :label+" indisponível nas próximas 24 horas.");
 }

 @Override protected void onDraw(Canvas canvas){
  super.onDraw(canvas);
  double min=Double.POSITIVE_INFINITY,max=Double.NEGATIVE_INFINITY;
  for(double value:values)if(Double.isFinite(value)){min=Math.min(min,value);max=Math.max(max,value);}
  paint.setTextSize(11*density);
  if(!Double.isFinite(min)){
   paint.setColor(PhoneActivity.MUTED);
   canvas.drawText("Sem dados para este gráfico",0,18*density,paint);
   return;
  }
  if(zeroBaseline)min=Math.min(0,min);
  if(max-min<1){max+=.5;min-=.5;}
  double pad=(max-min)*.12;max+=pad;if(!zeroBaseline)min-=pad;else min=Math.min(0,min);
  float left=38*density,right=getWidth()-6*density,top=20*density,bottom=getHeight()-24*density;
  if(right<=left||bottom<=top)return;
  paint.setStrokeWidth(density);
  for(int row=0;row<3;row++){
   float y=top+(bottom-top)*row/2f;
   double value=max-(max-min)*row/2d;
   paint.setColor(0x334d6b7a);
   canvas.drawLine(left,y,right,y,paint);
   paint.setColor(PhoneActivity.MUTED);
   String text=PhoneClimateForecast.rounded(value)+("%".equals(unit)?"%":"");
   canvas.drawText(text,left-paint.measureText(text)-5*density,y+4*density,paint);
  }
  Path line=new Path(),area=new Path();
  boolean started=false;float firstX=0,lastX=0;
  for(int i=0;i<values.length;i++){
   if(!Double.isFinite(values[i])){started=false;continue;}
   float x=left+(right-left)*i/Math.max(1,values.length-1);
   float y=(float)(bottom-(values[i]-min)/(max-min)*(bottom-top));
   if(!started){
    line.moveTo(x,y);area.moveTo(x,bottom);area.lineTo(x,y);firstX=x;started=true;
   }else{line.lineTo(x,y);area.lineTo(x,y);}
   lastX=x;
  }
  if(started){
   area.lineTo(lastX,bottom);area.close();
   paint.setStyle(Paint.Style.FILL);
   paint.setShader(new LinearGradient(0,top,0,bottom,(color&0x00ffffff)|0x66000000,(color&0x00ffffff)|0x08000000,Shader.TileMode.CLAMP));
   canvas.drawPath(area,paint);
   paint.setShader(null);
   paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(2.4f*density);paint.setColor(color);
   paint.setStrokeJoin(Paint.Join.ROUND);paint.setStrokeCap(Paint.Cap.ROUND);
   canvas.drawPath(line,paint);
  }
  paint.setStyle(Paint.Style.FILL);
  for(int i=0;i<values.length;i++){
   if(!Double.isFinite(values[i]))continue;
   float x=left+(right-left)*i/Math.max(1,values.length-1);
   float y=(float)(bottom-(values[i]-min)/(max-min)*(bottom-top));
   if(i%3==0||i==values.length-1){
    paint.setColor(color);canvas.drawCircle(x,y,3*density,paint);
    paint.setColor(0xffffffff);canvas.drawCircle(x,y,1.3f*density,paint);
   }
   if(i%6==0||i==values.length-1){
    String time=CLOCK.format(Instant.ofEpochMilli(times[i]).atZone(BRASILIA));
    paint.setColor(PhoneActivity.MUTED);
    float tx=Math.max(0,Math.min(getWidth()-paint.measureText(time),x-paint.measureText(time)/2));
    canvas.drawText(time,tx,getHeight()-5*density,paint);
    String value=PhoneClimateForecast.rounded(values[i])+("%".equals(unit)?"%":"");
    paint.setColor(PhoneActivity.TEXT);
    float vx=Math.max(left,Math.min(right-paint.measureText(value),x-paint.measureText(value)/2));
    canvas.drawText(value,vx,Math.max(11*density,y-7*density),paint);
   }
  }
 }
}

/** Temperature range segment for one day, scaled across the 15-day period. */
final class PhoneTempRangeBar extends View {
 private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
 private final double overallMin,overallMax,dayMin,dayMax;
 private final float density;
 PhoneTempRangeBar(Context context,double overallMin,double overallMax,double dayMin,double dayMax){
  super(context);
  this.overallMin=overallMin;this.overallMax=overallMax;this.dayMin=dayMin;this.dayMax=dayMax;
  density=getResources().getDisplayMetrics().density;
  setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
 }
 @Override protected void onDraw(Canvas canvas){
  super.onDraw(canvas);
  float top=getHeight()/2f-3*density,bottom=getHeight()/2f+3*density;
  paint.setStyle(Paint.Style.FILL);paint.setColor(0x334d6b7a);
  canvas.drawRoundRect(0,top,getWidth(),bottom,3*density,3*density,paint);
  if(!Double.isFinite(dayMin)||!Double.isFinite(dayMax)||overallMax<=overallMin)return;
  float left=(float)((dayMin-overallMin)/(overallMax-overallMin)*getWidth());
  float right=(float)((dayMax-overallMin)/(overallMax-overallMin)*getWidth());
  right=Math.max(right,left+6*density);
  paint.setShader(new LinearGradient(left,0,right,0,0xff53b7e8,0xffff9f43,Shader.TileMode.CLAMP));
  canvas.drawRoundRect(left,top,right,bottom,3*density,3*density,paint);
  paint.setShader(null);
 }
}
