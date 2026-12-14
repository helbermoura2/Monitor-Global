package top.monitorglobal.tv;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;

/** One introductory scene, followed by the existing data scene in the SAME window.
 * The host partitions the canvas during the wipe; it never crossfades two banners.
 */
final class BannerOpening {
 private static final float CENTER_X=480f, TITLE_WIDTH=750f;
 private static final Typeface BOLD=Typeface.create("sans-serif",Typeface.BOLD);
 private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
 private final TvEffectsController effects;
 private final long slot;
 private final String title,status;
 private boolean stopped;
 private Bitmap chrome;
 private long clockMinute=Long.MIN_VALUE;
 private String clock;
 private final float titleSize,titleBaselineOffset;
 BannerOpening(TvEffectsController policy,long duration){
  this(policy,duration,title(policy.category),policy.demonstration?"TESTE FICTÍCIO":policy.replay?"REPLAY":"AO VIVO");
 }
 BannerOpening(TvEffectsController policy,long duration,String headline,String status){
  effects=policy;slot=duration;title=headline;this.status=status;
  paint.setTypeface(BOLD);paint.setTextSize(policy.full()?47f:40f);
  float width=paint.measureText(title);
  if(width>TITLE_WIDTH)paint.setTextSize(paint.getTextSize()*TITLE_WIDTH/width);
  titleSize=paint.getTextSize();
  titleBaselineOffset=-(paint.ascent()+paint.descent())/2f;
 }
 static String title(TvEffectsController.EffectsCategory category){
  switch(category){case BRAZIL:return "SISMO NO BRASIL";case REGIONAL:return "SISMO REGIONAL";
   case RAIN:return "CHUVA";case WEATHER:return "TEMPERATURA";case MARKET:return "COTAÇÕES";
   case SATELLITE:return "SATÉLITE";case TSUNAMI:return "TSUNAMI";case SUMMARY:return "RESUMO DIÁRIO";
   case VOICE:return "CONSULTA POR VOZ";case CIVIL:return "DEFESA CIVIL";default:return "BREAKING NEWS";}
 }
 long duration(){return effects.full()?GlobalM6Intro.END_MS:750;}
 long transitionStart(){return effects.full()?GlobalM6Intro.HOLD_END_MS:duration()-(effects.full()?650:300);}
 boolean visible(long elapsed){return !stopped&&effects.openingAllowed()&&slot>duration()+2000&&elapsed>=0&&elapsed<duration();}
 float contentFraction(long elapsed){return TvEffectsController.ease(TvEffectsController.phase(elapsed-transitionStart(),duration()-transitionStart()));}
 void stop(){stopped=true;chrome=null;}
 private void rect(Canvas c,float l,float t,float r,float b,int color){paint.setShader(null);paint.setStyle(Paint.Style.FILL);paint.setColor(color);c.drawRect(l,t,r,b,paint);}
 boolean standard(){return !effects.full();}
 float arrival(long elapsed){return TvEffectsController.ease(TvEffectsController.phase(elapsed,effects.full()?450:160));}
 void draw(Canvas c,long elapsed,float height){
  if(standard()){drawStandard(c,elapsed,height);return;}
  float footer=height-32,center=(30+footer)/2;
  c.save();c.clipRect(8,0,925,height);
  drawChrome(c,elapsed);
  float arrival=effects.full()?TvEffectsController.ease(TvEffectsController.phase(elapsed,GlobalM6Intro.TITLE_START_MS)):1;
  float sweep=CENTER_X-372+744*arrival;
  float sweepOpacity=1-TvEffectsController.ease(TvEffectsController.phase(elapsed-(GlobalM6Intro.TITLE_START_MS-180),180));
  if(sweepOpacity>0)for(int k=5;k>=0;k--){
   paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(2+k*4);paint.setColor(Color.argb(Math.round((160-k*23)*sweepOpacity),255,k<2?82:38,k<2?107:66));
   c.drawLine(Math.max(CENTER_X-372,sweep-65-k*9),center-7,Math.min(CENTER_X+372,sweep+24+k*8),center-7,paint);
  }
  float textArrival=effects.full()?TvEffectsController.ease(TvEffectsController.phase(elapsed-GlobalM6Intro.TITLE_START_MS,360)):TvEffectsController.ease(TvEffectsController.phase(elapsed,160));
  drawTitle(c,center,Math.round(255*textArrival));
  rect(c,8,footer-1,925,footer,0xfffa5260);c.restore();paint.setShader(null);paint.setStyle(Paint.Style.FILL);paint.setAlpha(255);
 }
 private void drawStandard(Canvas c,long elapsed,float height){
  float footer=height-32,center=(30+footer)/2;
  c.save();c.clipRect(8,0,925,height);
  drawChrome(c,elapsed);
  long in=effects.full()?200:65, fade=effects.full()?360:120;
  float appear=TvEffectsController.ease(TvEffectsController.phase(elapsed-in,fade));
  float leave=TvEffectsController.ease(TvEffectsController.phase(elapsed-(transitionStart()-fade),fade));
  int opacity=Math.round(255*appear*(1-leave));
  drawTitle(c,center+8*(1-appear)-6*leave,opacity);
  float half=44*appear;
  rect(c,CENTER_X-half,center+23,CENTER_X+half,center+25,Color.argb(opacity,217,39,77));
  c.restore();
  paint.setTextAlign(Paint.Align.LEFT);paint.setAlpha(255);
 }
 private void drawTitle(Canvas c,float centerY,int opacity){
  paint.setTypeface(BOLD);paint.setTextAlign(Paint.Align.CENTER);paint.setTextScaleX(1);
  paint.setTextSize(titleSize);paint.setShader(null);paint.setStyle(Paint.Style.FILL);
  paint.setColor(Color.argb(opacity,245,250,255));
  c.drawText(title,CENTER_X,centerY+titleBaselineOffset,paint);
  paint.setTextAlign(Paint.Align.LEFT);
 }
 void prepare(){
  if(chrome!=null)return;
  chrome=Bitmap.createBitmap(925,126,Bitmap.Config.ARGB_8888);
  Canvas canvas=new Canvas(chrome);
  OledNewsChrome.base(canvas,paint);
  OledNewsChrome.tab(canvas,paint,title,true);
  OledNewsChrome.tab(canvas,paint,status,false);
 }
 private void drawChrome(Canvas c,long elapsed){
  prepare();
  c.drawBitmap(chrome,0f,0f,null);
  long now=System.currentTimeMillis(),minute=now/60000;
  if(minute!=clockMinute){clockMinute=minute;clock=NewsBannerView.formatClock(now);}
  TvBroadcastInfoView.drawClockPlate(c,paint,clock);
  OledNewsChrome.brandFooter(c,paint,elapsed,true);
  BroadcastVisuals.radar(c,paint,android.os.SystemClock.uptimeMillis(),true);
 }
}
