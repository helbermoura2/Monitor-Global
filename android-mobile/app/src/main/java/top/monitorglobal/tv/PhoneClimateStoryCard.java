package top.monitorglobal.tv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.View;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Locale;

/**
 * Story card (1080x1920) for sharing the climate screen, in the template
 * approved by Helber: whole official Argos logo once, gold frame, the six
 * readings as cards, Open-Meteo labelled as estimate and argosorbis.com.br.
 * No Alberta and no signature: this is Helber's own share button. When
 * Alberta posts, she adds herself and her signature in her own edit.
 */
final class PhoneClimateStoryCard {
 static final int WIDTH=1080,HEIGHT=1920;
 private static final int GOLD=0xffd8a441,GOLD_LIGHT=0xfff0c460,WHITE=0xffffffff,
  MUTED=0xffbec6d0,AMBER=0xffe2be78;
 private PhoneClimateStoryCard(){}

 static byte[] png(Context context,String place,boolean gps,
   PhoneClimateForecast.Forecast forecast)throws IOException{
  return png(context,place,gps,forecast,null,-1,null);
 }
 static byte[] png(Context context,String place,boolean gps,
   PhoneClimateForecast.Forecast forecast,String observedCondition,
   int observedCode,String observedSource)throws IOException{
  Bitmap bitmap=render(context,place,gps,forecast,observedCondition,observedCode,observedSource);
  try{
   ByteArrayOutputStream bytes=new ByteArrayOutputStream();
   if(!bitmap.compress(Bitmap.CompressFormat.PNG,100,bytes))
    throw new IOException("Cartão de clima indisponível");
   return bytes.toByteArray();
  }finally{bitmap.recycle();}
 }

 static Bitmap render(Context context,String place,boolean gps,
   PhoneClimateForecast.Forecast forecast){
  return render(context,place,gps,forecast,null,-1,null);
 }
 static Bitmap render(Context context,String place,boolean gps,
   PhoneClimateForecast.Forecast forecast,String observedCondition,
   int observedCode,String observedSource){
  PhoneClimateForecast.Current current=forecast.current;
  PhoneClimateForecast.Day today=forecast.days.get(0);
  Bitmap bitmap=Bitmap.createBitmap(WIDTH,HEIGHT,Bitmap.Config.ARGB_8888);
  Canvas canvas=new Canvas(bitmap);
  Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
  // Warm black gradient with a soft sun glow, as in the approved template.
  paint.setShader(new LinearGradient(0,0,0,HEIGHT,0xff2c2113,0xff0a0806,Shader.TileMode.CLAMP));
  canvas.drawRect(0,0,WIDTH,HEIGHT,paint);
  paint.setShader(new RadialGradient(820,620,1100,0x66f4a63c,0x00000000,Shader.TileMode.CLAMP));
  canvas.drawRect(0,0,WIDTH,HEIGHT,paint);
  paint.setShader(null);
  // Gold double frame.
  paint.setStyle(Paint.Style.STROKE);
  paint.setColor(0xdcbe8c3c);paint.setStrokeWidth(3);
  canvas.drawRoundRect(new RectF(26,26,WIDTH-26,HEIGHT-26),44,44,paint);
  paint.setColor(0x78785828);paint.setStrokeWidth(1);
  canvas.drawRoundRect(new RectF(38,38,WIDTH-38,HEIGHT-38),36,36,paint);
  paint.setStyle(Paint.Style.FILL);
  // Whole official logo, once, top center.
  int logoSize=330;
  canvas.save();
  canvas.translate((WIDTH-logoSize)/2f,54);
  canvas.scale(logoSize/128f,logoSize/128f);
  RadarLogoView.drawArtwork(canvas,paint,0f,1f);
  canvas.restore();
  float y=54+logoSize+58;
  text(canvas,paint,"ARGOS ORBIS",54,GOLD_LIGHT,true,WIDTH/2f,y,.26f);y+=72;
  String header="CLIMA  ·  "+place.toUpperCase(Locale.ROOT)+(gps?" · GPS":"");
  text(canvas,paint,header,fitSize(paint,header,37,920),AMBER,false,WIDTH/2f,y,.08f);y+=58;
  paint.setColor(0xc8d8a441);canvas.drawRect(150,y,WIDTH-150,y+3,paint);y+=118;
  // Condition, big temperature and the condition glyph.
  String condition=observedCondition!=null?observedCondition:PhoneClimateForecast.currentLabel(current);
  leftText(canvas,paint,condition,fitSize(paint,condition,92,600),WHITE,true,92,y);
  int shownCode=observedCondition!=null?observedCode:PhoneClimateForecast.displayCode(current);
  PhoneIcons icon=new PhoneIcons(context,
   PhoneClimateForecast.icon(shownCode,System.currentTimeMillis()),
   shownCode>=51?0xff8adbe7:0xfff4a63c);
  int iconSize=300;
  icon.measure(View.MeasureSpec.makeMeasureSpec(iconSize,View.MeasureSpec.EXACTLY),
   View.MeasureSpec.makeMeasureSpec(iconSize,View.MeasureSpec.EXACTLY));
  icon.layout(0,0,iconSize,iconSize);
  canvas.save();canvas.translate(688,y-190);icon.draw(canvas);canvas.restore();
  leftText(canvas,paint,PhoneClimateForecast.rounded(current.temperature)+"°",330,WHITE,true,84,y+330);
  y+=470;
  // Six readings as cards, exactly the values shown on the climate screen.
  card(canvas,paint,72,y,"MÁXIMA",PhoneClimateForecast.rounded(today.max)+"°","");
  card(canvas,paint,392,y,"MÍNIMA",PhoneClimateForecast.rounded(today.min)+"°","");
  card(canvas,paint,712,y,"CHUVA",PhoneClimateForecast.rounded(today.rainChance)+"%","");
  y+=246;
  card(canvas,paint,72,y,"SENSAÇÃO",Double.isFinite(PhoneClimateForecast.displayFeels(current))?PhoneClimateForecast.rounded(PhoneClimateForecast.displayFeels(current))+"°":"—","");
  card(canvas,paint,392,y,"VENTO",PhoneClimateForecast.number(current.wind),"km/h");
  card(canvas,paint,712,y,"UMIDADE",PhoneClimateForecast.rounded(current.humidity)+"%","");
  y+=300;
  text(canvas,paint,observedSource!=null?observedSource:forecast.metFeels?"Estimativa Open-Meteo · sensação MET Norway":"Estimativa Open-Meteo",36,MUTED,false,WIDTH/2f,y,0);y+=46;
  text(canvas,paint,"para o município · "+WeatherForecast.time(forecast.checkedAt),
   36,MUTED,false,WIDTH/2f,y,0);y+=54;
  text(canvas,paint,"Não é aviso oficial",36,MUTED,false,WIDTH/2f,y,0);y+=78;
  text(canvas,paint,"argosorbis.com.br",44,GOLD_LIGHT,true,WIDTH/2f,y,0);
  return bitmap;
 }

 private static void card(Canvas canvas,Paint paint,float x,float y,
   String label,String value,String unit){
  paint.setStyle(Paint.Style.FILL);paint.setColor(0x96000000);
  canvas.drawRoundRect(new RectF(x,y,x+296,y+210),30,30,paint);
  paint.setStyle(Paint.Style.STROKE);paint.setColor(0xaad8a441);paint.setStrokeWidth(2);
  canvas.drawRoundRect(new RectF(x,y,x+296,y+210),30,30,paint);
  paint.setStyle(Paint.Style.FILL);
  text(canvas,paint,label,33,AMBER,false,x+148,y+58,.06f);
  text(canvas,paint,value,fitSize(paint,value,72,260),WHITE,true,x+148,y+148,0);
  if(!unit.isEmpty())text(canvas,paint,unit,30,MUTED,false,x+148,y+192,0);
 }

 private static float fitSize(Paint paint,String value,float size,float maxWidth){
  paint.setTypeface(Typeface.create(Typeface.DEFAULT,Typeface.BOLD));
  paint.setTextSize(size);
  float width=paint.measureText(value);
  return width>maxWidth?size*maxWidth/width:size;
 }

 private static void text(Canvas canvas,Paint paint,String value,float size,
   int color,boolean bold,float centerX,float baseline,float letterSpacing){
  paint.setTypeface(Typeface.create(Typeface.DEFAULT,bold?Typeface.BOLD:Typeface.NORMAL));
  paint.setTextSize(size);paint.setColor(color);paint.setTextAlign(Paint.Align.CENTER);
  paint.setLetterSpacing(letterSpacing);
  canvas.drawText(value,centerX,baseline,paint);
  paint.setLetterSpacing(0);paint.setTextAlign(Paint.Align.LEFT);
 }

 private static void leftText(Canvas canvas,Paint paint,String value,float size,
   int color,boolean bold,float x,float baseline){
  paint.setTypeface(Typeface.create(Typeface.DEFAULT,bold?Typeface.BOLD:Typeface.NORMAL));
  paint.setTextSize(size);paint.setColor(color);paint.setTextAlign(Paint.Align.LEFT);
  paint.setLetterSpacing(0);
  canvas.drawText(value,x,baseline,paint);
 }
}
