package top.monitorglobal.tv;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;

/**
 * Single visual authority for the TV lower-third radar mark and ticker movement.
 * Both earthquake NewsBannerView and weather/market TvBroadcastInfoView draw
 * this SAME glyph at the SAME pixel coordinates and animate at the SAME rates.
 */
final class BroadcastVisuals {
 private BroadcastVisuals(){}
 // Common OLED newsroom section rules; one source column and one logo column.
 // These rules use the existing 960-unit layout and do not alter its footprint.
 static final float SOURCE_DIVIDER_X=119f, CIVIL_SOURCE_DIVIDER_X=178f;
 static final float BRAND_DIVIDER_X=827f, MARKET_DIVIDER_X=485f;
 static final float DIVIDER_TOP=39f,DIVIDER_BOTTOM=87f;
 static void sectionDivider(Canvas canvas,Paint paint,float x){
  paint.setShader(null);
  paint.setStyle(Paint.Style.FILL);
  paint.setAlpha(255);
  paint.setColor(0xffbb243d);
  canvas.drawRoundRect(x,DIVIDER_TOP,x+1.6f,DIVIDER_BOTTOM,.8f,.8f,paint);
 }
 static void newsroomDividers(Canvas canvas,Paint paint,float sourceX){
  newsroomDividers(canvas,paint,sourceX,StripGeometry.DEFAULT);
 }
 static void newsroomDividers(Canvas canvas,Paint paint,float sourceX,StripGeometry g){
  sectionDivider(canvas,paint,sourceX);
  sectionDivider(canvas,paint,g.brandDividerX);
 }
 // Shared geometry for seismic, weather, rain, and market broadcasts.
 static final float BREAKING_WIDTH=190f,FOOTER_TOP=94f,FOOTER_HEIGHT=32f;
 static final float STATUS_MIN_WIDTH=88f,STATUS_MAX_WIDTH=142f;
 // Both Android TV renderers use the same headline and status typography.
 // The labels fill the existing boxes without changing the overlay/map/footer size.
 static final float BREAKING_TEXT_FILL=.86f,STATUS_TEXT_FILL=.80f;
 static final float HEADER_LABEL_HEIGHT=24f;
 // Visual center of the 70-unit body (y=24..94). Category words and headline
 // numbers use the SAME center, regardless of font size or separate subtitles.
 static final float BODY_VISUAL_CENTER_Y=61f;
 static float centeredBodyBaseline(Paint paint,Typeface face,float size){
  paint.setTypeface(face);paint.setTextSize(size);
  Paint.FontMetrics fm=paint.getFontMetrics();
  return BODY_VISUAL_CENTER_Y-(fm.ascent+fm.descent)/2f;
 }
 // The seismic M5.x value is the official reference for the LEFT 100-unit
 // event column: centered at x=68, baseline=72, with the caption at y=86.
 // Weather/rain/Brent/satellite/voice use exactly the same geometry.
 static final float EVENT_CENTER_X=68f,EVENT_MAGNITUDE_BASELINE=72f;
 static final float EVENT_CAPTION_BASELINE=86f,EVENT_CATEGORY_BASELINE=68f;
 static final float EVENT_TEXT_WIDTH=84f;
 // Placa sismica/tsunami/Brasil: o icone animado vira EMBLEMA
 // ~18x18 no topo da placa (centro 68,41, como a Defesa Civil
 // ja fazia), nunca mais 52x52 atras do numero/letras -- o anel
 // verde cruzava o "7", o ponto central ficava atras da
 // virgula e as ondas atravessavam "TSUNAMI" (foto Curilas
 // M7,2, 2026-12-18). O dado desce alguns pontos e fica limpo;
 // os aneis/ondas do emblema sao o movimento, sem halo atras.
 static final float EVENT_EMBLEM_SIZE=18f;
 static final float EVENT_EMBLEM_CENTER_Y=41f;
 static final float EVENT_EMBLEM_X=EVENT_CENTER_X-EVENT_EMBLEM_SIZE/2f;
 static final float EVENT_EMBLEM_Y=EVENT_EMBLEM_CENTER_Y-EVENT_EMBLEM_SIZE/2f;
 static final float SEISMIC_MAGNITUDE_BASELINE=79f;
 static final float SEISMIC_CATEGORY_BASELINE=75f;
 static final float SEISMIC_CAPTION_BASELINE=89f;
 static void eventCategory(Canvas c,Paint paint,Typeface font,String title,String caption,int color){
  eventCategory(c,paint,font,title,caption,color,
   EVENT_CATEGORY_BASELINE,EVENT_CAPTION_BASELINE);
 }
 static void eventCategory(Canvas c,Paint paint,Typeface font,String title,String caption,int color,
                           float categoryBaseline,float captionBaseline){
  c.save();c.clipRect(18f,31f,118f,94f);
  eventLabel(c,paint,font,title,categoryBaseline,35f,color);
  if(caption!=null&&!caption.isEmpty())eventLabel(c,paint,font,caption,captionBaseline,10f,Color.WHITE);
  c.restore();
 }
 static void eventLabel(Canvas c,Paint paint,Typeface font,String value,float baseline,float fontSize,int color){
  if(value==null||value.isEmpty())return;
  paint.setTypeface(font);paint.setTextScaleX(1f);
  float size=fontSize;paint.setTextSize(size);
  while(size>8f&&paint.measureText(value)>EVENT_TEXT_WIDTH){size-=.5f;paint.setTextSize(size);}
  paint.setShader(null);paint.setStyle(Paint.Style.FILL);paint.setColor(color);
  c.drawText(value,EVENT_CENTER_X-paint.measureText(value)/2f,baseline,paint);
 }
 static float statusWidth(Paint paint,android.graphics.Typeface font,String label){
  paint.setTypeface(font);paint.setTextSize(18f);
  return Math.max(STATUS_MIN_WIDTH,Math.min(STATUS_MAX_WIDTH,(float)Math.ceil(paint.measureText(label))+24f));
 }
 /** Rajdhani lettering retains natural glyph proportions in the 24-unit headline bar.
  * Draw the same centered label for sismos, meteorologia, mercados, voz and replay.
  * Never expand individual letters horizontally as the former 1.0.88 effect did.
  */
 static void headerLabel(Canvas canvas,Paint paint,Typeface font,String label,
                         float left,float width,float fill,int color){
  if(label==null||label.isEmpty()||width<=0)return;
  paint.setTypeface(font);paint.setTextScaleX(1f);
  float size=28f,limit=width-18f;Paint.FontMetrics fm;
  do{
   paint.setTextSize(size);fm=paint.getFontMetrics();
   if(fm.descent-fm.ascent<=22.5f&&paint.measureText(label)<=limit)break;
   size-=.5f;
  }while(size>12f);
  float glyphWidth=0f;int glyphs=0;
  for(int i=0;i<label.length();){
   int next=label.offsetByCodePoints(i,1);
   glyphWidth+=paint.measureText(label,i,next);glyphs++;i=next;
  }
  float letterGap=glyphs>1?Math.max(0f,Math.min(1.3f,(limit-glyphWidth)/(glyphs-1))):0f;
  float fullWidth=glyphWidth+Math.max(0,glyphs-1)*letterGap;
  float x=left+(width-fullWidth)/2f;
  float baseline=12f-(fm.ascent+fm.descent)/2f;
  paint.setStyle(Paint.Style.FILL);paint.setColor(color);
  canvas.save();canvas.clipRect(left,0,left+width,24f);
  for(int i=0;i<label.length();){
   int next=label.offsetByCodePoints(i,1);
   String glyph=label.substring(i,next);
   canvas.drawText(glyph,x,baseline,paint);
   x+=paint.measureText(glyph)+letterGap;i=next;
  }
  canvas.restore();paint.setTextScaleX(1f);
 }
 // 960-unit coordinate system, shared by all lower thirds (not physical TV px).
 // Right edge: 960 - 35 = 925, so the full 62-unit logo is overscan-safe.
 static final float BRAND_RIGHT_INSET=35f;
 static final float RADAR_SIZE=66f,RADAR_X=960f-BRAND_RIGHT_INSET-RADAR_SIZE/2f,RADAR_Y=59f;
 static final float CONTENT_RIGHT_LIMIT=829f;
 static final float TICKER_PX_PER_SECOND=40f;
 static final long RADAR_PERIOD_MS=7200L,BLINK_PERIOD_MS=11000L;
 static final int TICKER_START_X=100;
 static float tickerOffset(long elapsed,float length,boolean animated){
  return tickerOffset(elapsed,length,animated,TICKER_PX_PER_SECOND);
 }
 static float tickerOffset(long elapsed,float length,boolean animated,float speed){
  return animated&&length>0?(elapsed/1000f*Math.max(0f,speed))%length:0f;
 }
 static void radar(Canvas c,Paint paint,long elapsed,boolean animated){
  radar(c,paint,elapsed,animated,StripGeometry.DEFAULT);
 }
 static void radar(Canvas c,Paint paint,long elapsed,boolean animated,StripGeometry g){
  // Full official Argos Orbis radar-eye plus wordmark, same pixel geometry in every strip.
  // Pointer and eyelid keep their existing 7200ms / 11000ms animation periods.
  OledNewsChrome.brand(c,paint,elapsed,animated,g);
 }
}
