package top.monitorglobal.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** Weather/rain glyphs of the official strip, promoted with
 *  TvBroadcastInfoView. Same local paths the Argos TV card draws
 *  (WeatherCardView.Icon delegates here); no remote images.
 *
 *  Premium animated event icons (demo aprovada pelo Helber, 2026-12-17):
 *  the SAME house glyphs gain movement inside their own box only.
 *  Rules (plano §6.3): one animated icon per strip, clipped to its box,
 *  no strobe (every alpha change is a slow ramp, cycles >= 1.2 s),
 *  critical icons are born legible in the final state and only animate
 *  after the entrance settles, FULL loops, SOFT plays one gesture and
 *  rests in the final state, OFF rests in the final state (never a
 *  frozen half-gesture). Movement never invents data: the market arrow
 *  follows the real sign, voice bars move only while narration is
 *  really playing. Breaking News has no animated icon here and stays
 *  untouched. Drawing is a pure function of elapsed time on the strip
 *  clock that already redraws the banner; no animator or thread. */
final class BroadcastIcons {
 private BroadcastIcons(){}
 // Premium finish approved in the demo: warm ivory fill, official gold,
 // category tint only in the detail. Never replaces the official logo.
 static final int IVORY=0xfff7f3ea, IVORY_SHADE=0xffcfc4ae, GOLD=0xffe9b949,
  GOLD_BRIGHT=0xfff5ce6b;
 // Category tints (plano §2.1), sRGB closed values.
 static final int TINT_RAIN=0xff64c4f0, TINT_STORM=0xffa9a6fa,
  TINT_TEMP=0xfff0a556, TINT_QUAKE=0xff62c689, TINT_TSUNAMI=0xffe7b643,
  TINT_MARKET=0xff6aa7f4, TINT_SATELLITE=0xff5dcbd1, TINT_VOICE=0xffdf9ed9,
  TINT_SUMMARY=0xff97b1cd, TINT_SEVERE=0xfff55a79, TINT_EXTREME=0xfffd0015;
 static int conditionIcon(String key){return conditionIcon(key,System.currentTimeMillis());}
 static int conditionIcon(String key,long at){boolean day=WeatherForecast.isDay(at);switch(key==null?"":key){case "Clear":case "MostlyClear":return day?Icon.SUN:Icon.MOON;case "PartlyCloudy":return day?Icon.SUN_CLOUD:Icon.MOON_CLOUD;case "MostlyCloudy":case "Cloudy":return Icon.CLOUD;case "Drizzle":case "Rain":case "HeavyRain":return Icon.RAIN;case "Thunderstorms":case "StrongStorms":case "ScatteredThunderstorms":case "IsolatedThunderstorms":return Icon.STORM;case "Hail":case "HeavyHail":return Icon.HAIL;case "Snow":case "HeavySnow":return Icon.SNOW;case "Foggy":case "Haze":return Icon.FOG;default:return Icon.UNKNOWN;}}

 /** Gesture cycle per icon (ms), plano §6.3. Always >= 1200 ms so no
  *  cycle can read as strobe. */
 static long cycleMs(int kind){
  switch(kind){
   case Icon.STORM:return 2400;
   case Icon.QUAKE:return 2600;
   case Icon.TSUNAMI:return 3200;
   case Icon.RAIN:return 2000;
   case Icon.HAIL:return 2400;
   case Icon.MARKET:return 2800;
   case Icon.SATELLITE:return 4000;
   case Icon.SUMMARY:return 3600;
   case Icon.ALERT_SEVERE:return 4000; // 2.8 s breath + 1.2 s pause
   case Icon.ALERT_EXTREME:return 3000; // 2.2 s breath + 0.8 s pause
   case Icon.SUN:return 24000;
   default:return 3200;
  }
 }
 /** Phase 0..1 inside the gesture, or -1 for the resting final state:
  *  OFF always rests, SOFT rests after the first gesture, and nothing
  *  animates before settleMs (critical born legible). */
 static float cyclePhase(int kind,long elapsedMs,long settleMs,
                         TvEffectsController.EffectsMode mode){
  if(mode==null||mode==TvEffectsController.EffectsMode.OFF)return -1f;
  long t=elapsedMs-settleMs;
  if(t<0)return -1f;
  long cycle=cycleMs(kind);
  if(mode==TvEffectsController.EffectsMode.SOFT&&t>=cycle)return -1f;
  return (t%cycle)/(float)cycle;
 }
 /** Alert breathing 0..1 (0 = resting final state). Extreme breathes
  *  stronger and more often than severe; both are slow ramps. */
 static float alertPulse(boolean extreme,long elapsedMs,long settleMs,
                         TvEffectsController.EffectsMode mode){
  int kind=extreme?Icon.ALERT_EXTREME:Icon.ALERT_SEVERE;
  float phase=cyclePhase(kind,elapsedMs,settleMs,mode);
  if(phase<0)return 0f;
  float breath=extreme?2200f/3000f:2800f/4000f;
  if(phase>=breath)return 0f;
  return (float)Math.sin(Math.PI*phase/breath);
 }
 private static float ease(float t){t=Math.max(0f,Math.min(1f,t));return t*t*(3f-2f*t);}
 private static int withAlpha(int color,float alpha){
  return Color.argb(Math.round(255*Math.max(0f,Math.min(1f,alpha))),
   Color.red(color),Color.green(color),Color.blue(color));
 }
 private static final Paint PAINT=new Paint(Paint.ANTI_ALIAS_FLAG);
 private static final Path PATH=new Path();

 /** Draws the animated premium icon clipped to [x,y,x+size,y+size].
  *  direction: real market sign (-1 down, 0 flat/unknown, 1 up);
  *  narrating: voice bars move only while narration really plays. */
 static void drawAnimated(Canvas c,int kind,float x,float y,float size,int tint,
                          long elapsedMs,long settleMs,
                          TvEffectsController.EffectsMode mode,
                          boolean narrating,int direction){
  if(size<=0)return;
  float phase=cyclePhase(kind,elapsedMs,settleMs,mode);
  c.save();c.clipRect(x,y,x+size,y+size);
  c.translate(x,y);c.scale(size/24f,size/24f);
  PAINT.setShader(null);PAINT.setStrokeCap(Paint.Cap.ROUND);
  PAINT.setStrokeJoin(Paint.Join.ROUND);
  switch(kind){
   case Icon.RAIN:cloud(c,12,10.5f);drops(c,phase,tint,false);break;
   case Icon.STORM:cloud(c,12,9.6f);bolt(c,phase);break;
   case Icon.HAIL:cloud(c,12,10f);drops(c,phase,tint,true);break;
   case Icon.SUN:sun(c,phase,tint);break;
   case Icon.SUN_CLOUD:sunSmall(c,phase);cloud(c,11.5f,14.5f);break;
   case Icon.MOON:moon(c,phase);break;
   case Icon.MOON_CLOUD:moon(c,phase);cloud(c,11.5f,15.5f);break;
   case Icon.CLOUD:cloud(c,12+(phase<0?0:(float)Math.sin(phase*2*Math.PI)*1.2f),12+(phase<0?0:(float)Math.cos(phase*2*Math.PI)*.5f));break;
   case Icon.SNOW:cloud(c,12,10.5f);snow(c,phase,tint);break;
   case Icon.FOG:cloud(c,12,10f);fog(c,phase,tint);break;
   case Icon.QUAKE:quake(c,phase,tint);break;
   case Icon.TSUNAMI:tsunami(c,phase,tint);break;
   case Icon.MARKET:market(c,phase,tint,direction);break;
   case Icon.SATELLITE:satellite(c,phase,tint);break;
   case Icon.VOICE:voice(c,elapsedMs,mode,narrating,tint);break;
   case Icon.SUMMARY:summary(c,phase,tint);break;
   case Icon.ALERT_SEVERE:alert(c,false,elapsedMs,settleMs,mode);break;
   case Icon.ALERT_EXTREME:alert(c,true,elapsedMs,settleMs,mode);break;
   default:unknown(c,tint);break;
  }
  c.restore();
  PAINT.setAlpha(255);PAINT.setStyle(Paint.Style.FILL);
 }
 private static void cloud(Canvas c,float cx,float cy){
  PAINT.setStyle(Paint.Style.FILL);
  PAINT.setColor(IVORY);
  c.drawOval(cx-9.5f,cy-3f,cx-1f,cy+4.6f,PAINT);
  c.drawOval(cx-5.5f,cy-7.8f,cx+4.5f,cy+3.8f,PAINT);
  c.drawOval(cx+1f,cy-4f,cx+9.5f,cy+4.6f,PAINT);
  PAINT.setColor(IVORY_SHADE);
  c.drawRoundRect(cx-9.5f,cy+3.2f,cx+9.5f,cy+4.8f,1f,1f,PAINT);
  PAINT.setColor(0x66ffffff);
  c.drawOval(cx-4.6f,cy-6.6f,cx-2.2f,cy-4.8f,PAINT);
 }
 private static void drops(Canvas c,float phase,int tint,boolean hail){
  float[] xs={6.5f,12f,17.5f};
  for(int i=0;i<3;i++){
   float y,alpha=1f;
   if(phase<0)y=19.6f;
   else{
    float p=(phase-i*.16f)%1f;if(p<0)p+=1f;
    if(hail){
     float fall=Math.min(1f,p/.55f);
     y=15.4f+4.4f*fall*fall;
     if(p>.55f&&p<.8f)y-=(float)Math.sin((p-.55f)/.25f*Math.PI)*.8f;
     alpha=p>.9f?1f-(p-.9f)/.1f:1f;
    }else{
     y=15.6f+4.4f*ease(p);
     alpha=p>.72f?1f-(p-.72f)/.28f:1f;
    }
   }
   PAINT.setStyle(Paint.Style.FILL);PAINT.setColor(withAlpha(tint,alpha));
   if(hail)c.drawCircle(xs[i],y,1.7f,PAINT);
   else{
    PATH.reset();PATH.moveTo(xs[i],y-2.6f);
    PATH.lineTo(xs[i]-1.4f,y+.7f);PATH.lineTo(xs[i]+1.4f,y+.7f);PATH.close();
    c.drawPath(PATH,PAINT);
    c.drawCircle(xs[i],y+.7f,1.4f,PAINT);
   }
  }
 }
 private static void bolt(Canvas c,float phase){
  float glow;
  if(phase<0)glow=.85f;
  else if(phase<.125f)glow=.45f+.55f*ease(phase/.125f);
  else if(phase<.33f)glow=1f;
  else if(phase<.58f)glow=1f-.55f*ease((phase-.33f)/.25f);
  else glow=.45f;
  float sc=.96f+.04f*glow,cx=12f,cy=17.2f;
  float[][] pts={{1.8f,-6.5f},{-3.4f,1.6f},{-.2f,1.6f},{-1.8f,6.2f},
   {3.6f,-.6f},{.4f,-.6f}};
  PATH.reset();
  for(int i=0;i<pts.length;i++){
   float px=cx+pts[i][0]*sc,py=cy+pts[i][1]*sc;
   if(i==0)PATH.moveTo(px,py);else PATH.lineTo(px,py);
  }
  PATH.close();
  PAINT.setStyle(Paint.Style.FILL);
  PAINT.setColor(withAlpha(glow>.7f?GOLD_BRIGHT:GOLD,.65f+.35f*glow));
  c.drawPath(PATH,PAINT);
  PAINT.setStyle(Paint.Style.STROKE);PAINT.setStrokeWidth(.7f);
  PAINT.setColor(withAlpha(TINT_STORM,.35f+.55f*glow));
  c.drawPath(PATH,PAINT);
 }
 private static void sun(Canvas c,float phase,int tint){
  double rot=phase<0?0:phase*2*Math.PI;
  PAINT.setStyle(Paint.Style.STROKE);PAINT.setStrokeWidth(1.8f);
  PAINT.setColor(tint);
  for(int i=0;i<8;i++){
   double a=rot+i*Math.PI/4;
   c.drawLine(12+(float)Math.cos(a)*7.4f,12+(float)Math.sin(a)*7.4f,
    12+(float)Math.cos(a)*10.2f,12+(float)Math.sin(a)*10.2f,PAINT);
  }
  PAINT.setStyle(Paint.Style.FILL);PAINT.setColor(GOLD);
  c.drawCircle(12,12,5.2f,PAINT);
  PAINT.setColor(GOLD_BRIGHT);c.drawCircle(10.4f,10.4f,1.8f,PAINT);
 }
 private static void sunSmall(Canvas c,float phase){
  double rot=phase<0?0:phase*2*Math.PI;
  PAINT.setStyle(Paint.Style.STROKE);PAINT.setStrokeWidth(1.5f);
  PAINT.setColor(TINT_TEMP);
  for(int i=0;i<6;i++){
   double a=rot+i*Math.PI/3;
   c.drawLine(17+(float)Math.cos(a)*4.2f,6.5f+(float)Math.sin(a)*4.2f,
    17+(float)Math.cos(a)*6f,6.5f+(float)Math.sin(a)*6f,PAINT);
  }
  PAINT.setStyle(Paint.Style.FILL);PAINT.setColor(GOLD);
  c.drawCircle(17,6.5f,3.2f,PAINT);
 }
 private static void moon(Canvas c,float phase){
  float glow=phase<0?.85f:.75f+.25f*(float)Math.sin(phase*2*Math.PI);
  PATH.reset();
  PATH.moveTo(17,3);PATH.cubicTo(7,5,7,17,17,20);
  PATH.cubicTo(7,23,3,17,4,11);PATH.cubicTo(5,5,10,2,17,3);PATH.close();
  PAINT.setStyle(Paint.Style.FILL);PAINT.setColor(withAlpha(IVORY,glow));
  c.drawPath(PATH,PAINT);
 }
 private static void snow(Canvas c,float phase,int tint){
  PAINT.setStyle(Paint.Style.STROKE);PAINT.setStrokeWidth(1.3f);
  float[] xs={7f,17f};
  for(int i=0;i<2;i++){
   float p=phase<0?1f:(phase+i*.5f)%1f;
   float y=17.5f+3.4f*p;
   PAINT.setColor(withAlpha(tint,phase<0?1f:1f-p*.7f));
   c.drawLine(xs[i],y-1.8f,xs[i],y+1.8f,PAINT);
   c.drawLine(xs[i]-1.8f,y,xs[i]+1.8f,y,PAINT);
  }
 }
 private static void fog(Canvas c,float phase,int tint){
  PAINT.setStyle(Paint.Style.STROKE);PAINT.setStrokeWidth(1.6f);
  PAINT.setColor(tint);
  float slide=phase<0?0:(float)Math.sin(phase*2*Math.PI)*1.4f;
  c.drawLine(4+slide,18.5f,20+slide,18.5f,PAINT);
  c.drawLine(7-slide,21.8f,17-slide,21.8f,PAINT);
 }
 private static void quake(Canvas c,float phase,int tint){
  PAINT.setStyle(Paint.Style.STROKE);
  for(int i=0;i<2;i++){
   float p;
   if(phase<0)p=.55f+i*.3f;
   else{p=(phase-i*.19f)%1f;if(p<0)p+=1f;}
   float r=3.4f+7.6f*p;
   PAINT.setStrokeWidth(1.7f);
   PAINT.setColor(withAlpha(tint,phase<0?.8f:.9f*(1f-p)));
   c.drawCircle(12,12,r,PAINT);
  }
  PAINT.setStyle(Paint.Style.FILL);PAINT.setColor(GOLD);
  c.drawCircle(12,12,2.3f,PAINT);
  PAINT.setColor(IVORY);c.drawCircle(12,12,1.1f,PAINT);
 }
 private static void tsunami(Canvas c,float phase,int tint){
  float slide=phase<0?0:(float)Math.sin(phase*2*Math.PI)*2.2f;
  float level=phase<0?0:(float)Math.sin(phase*2*Math.PI)*1f;
  PAINT.setStyle(Paint.Style.STROKE);PAINT.setStrokeWidth(2.2f);
  for(int row=0;row<2;row++){
   float baseY=10f+row*6f-level;
   PAINT.setColor(row==0?tint:withAlpha(tint,.55f));
   PATH.reset();
   for(float x=1;x<=23;x+=1.5f){
    float y=baseY+(float)Math.sin((x+slide*2f)/3.6f)*2.1f;
    if(x==1)PATH.moveTo(x,y);else PATH.lineTo(x,y);
   }
   c.drawPath(PATH,PAINT);
  }
  PAINT.setStyle(Paint.Style.FILL);PAINT.setColor(GOLD);
  c.drawCircle(19.5f+slide*.4f,5.6f-level,1.5f,PAINT);
 }
 private static void market(Canvas c,float phase,int tint,int direction){
  // Baseline + arrow only: no invented series. The arrow bobs in the
  // real direction of the datum; flat/unknown rests level.
  PAINT.setStyle(Paint.Style.STROKE);PAINT.setStrokeWidth(1.5f);
  PAINT.setColor(withAlpha(IVORY_SHADE,.8f));
  c.drawLine(3,20.5f,21,20.5f,PAINT);
  float bob=phase<0||direction==0?0
   :(float)Math.sin(phase*2*Math.PI)*1.1f*direction;
  float cy=11.5f-bob;
  PAINT.setStyle(Paint.Style.FILL);PAINT.setColor(tint);
  PATH.reset();
  if(direction<0){
   PATH.moveTo(12,cy+6.5f);PATH.lineTo(5.5f,cy-1f);PATH.lineTo(9.8f,cy-1f);
   PATH.lineTo(9.8f,cy-6.5f);PATH.lineTo(14.2f,cy-6.5f);PATH.lineTo(14.2f,cy-1f);
   PATH.lineTo(18.5f,cy-1f);
  }else if(direction>0){
   PATH.moveTo(12,cy-6.5f);PATH.lineTo(18.5f,cy+1f);PATH.lineTo(14.2f,cy+1f);
   PATH.lineTo(14.2f,cy+6.5f);PATH.lineTo(9.8f,cy+6.5f);PATH.lineTo(9.8f,cy+1f);
   PATH.lineTo(5.5f,cy+1f);
  }else{
   PATH.moveTo(4,cy-2.2f);PATH.lineTo(15,cy-2.2f);PATH.lineTo(15,cy-5.4f);
   PATH.lineTo(21,cy);PATH.lineTo(15,cy+5.4f);PATH.lineTo(15,cy+2.2f);
   PATH.lineTo(4,cy+2.2f);
  }
  PATH.close();c.drawPath(PATH,PAINT);
  PAINT.setColor(GOLD);c.drawCircle(12,cy,1.3f,PAINT);
 }
 private static void satellite(Canvas c,float phase,int tint){
  PAINT.setStyle(Paint.Style.STROKE);PAINT.setStrokeWidth(1.4f);
  PAINT.setColor(withAlpha(tint,.75f));
  c.drawOval(2,6.5f,22,17.5f,PAINT);
  double a=phase<0?-.6:Math.sin(phase*2*Math.PI)*1.15-.6;
  float sx=12+(float)Math.cos(a)*10f,sy=12+(float)Math.sin(a)*5.5f;
  PAINT.setStyle(Paint.Style.FILL);PAINT.setColor(IVORY);
  c.drawCircle(sx,sy,2.4f,PAINT);
  PAINT.setColor(GOLD);c.drawCircle(sx,sy,1.2f,PAINT);
  PAINT.setColor(tint);c.drawCircle(12,12,2f,PAINT);
 }
 private static void voice(Canvas c,long elapsedMs,
                           TvEffectsController.EffectsMode mode,
                           boolean narrating,int tint){
  // Microphone of the house + bars. Bars move ONLY while narration is
  // really playing; silence rests them at the base, in every mode.
  PAINT.setStyle(Paint.Style.FILL);PAINT.setColor(IVORY);
  c.drawRoundRect(4.2f,3.5f,9.8f,13.5f,2.8f,2.8f,PAINT);
  PAINT.setColor(GOLD);
  c.drawRoundRect(4.2f,3.5f,9.8f,6.4f,2.8f,2.8f,PAINT);
  PAINT.setStyle(Paint.Style.STROKE);PAINT.setStrokeWidth(1.6f);
  PAINT.setColor(IVORY);
  c.drawArc(2.8f,8.5f,11.2f,17.5f,15,150,false,PAINT);
  c.drawLine(7,17.2f,7,20.6f,PAINT);
  c.drawLine(4,20.8f,10,20.8f,PAINT);
  boolean moving=narrating&&mode!=null
   &&mode!=TvEffectsController.EffectsMode.OFF;
  PAINT.setStyle(Paint.Style.FILL);PAINT.setColor(tint);
  for(int i=0;i<3;i++){
   float h=moving
    ?4f+7f*Math.abs((float)Math.sin(elapsedMs*.006+i*.9f))
    :3.2f;
   float x=14.6f+i*3.4f;
   c.drawRoundRect(x,12-h/2f,x+2.1f,12+h/2f,1f,1f,PAINT);
  }
 }
 private static void summary(Canvas c,float phase,int tint){
  for(int i=0;i<3;i++){
   float alpha;
   if(phase<0)alpha=.9f;
   else{
    float p=(phase*1.35f-i*.22f)%1f;if(p<0)p+=1f;
    alpha=.35f+.65f*(float)Math.sin(Math.min(1f,p)*Math.PI);
   }
   PAINT.setStyle(Paint.Style.FILL);
   PAINT.setColor(withAlpha(i==1?GOLD:tint,alpha));
   c.drawCircle(6.5f+i*5.5f,12,2.3f,PAINT);
  }
 }
 private static void alert(Canvas c,boolean extreme,long elapsedMs,
                           long settleMs,TvEffectsController.EffectsMode mode){
  float pulse=alertPulse(extreme,elapsedMs,settleMs,mode);
  float scale=1f+(extreme?.04f:.02f)*pulse;
  float alpha=(extreme?.8f:.85f)+(extreme?.2f:.15f)*pulse;
  int tint=extreme?TINT_EXTREME:TINT_SEVERE;
  c.save();c.translate(12,12);c.scale(scale,scale);c.translate(-12,-12);
  PATH.reset();PATH.moveTo(12,2.8f);PATH.lineTo(21.6f,20f);
  PATH.lineTo(2.4f,20f);PATH.close();
  if(extreme){
   PAINT.setStyle(Paint.Style.FILL);PAINT.setColor(withAlpha(tint,alpha));
   c.drawPath(PATH,PAINT);
   PAINT.setColor(withAlpha(Color.WHITE,alpha));
  }else{
   PAINT.setStyle(Paint.Style.STROKE);PAINT.setStrokeWidth(2f);
   PAINT.setColor(withAlpha(tint,alpha));
   c.drawPath(PATH,PAINT);
   PAINT.setStyle(Paint.Style.FILL);
  }
  c.drawRoundRect(10.9f,8.6f,13.1f,15.4f,1.1f,1.1f,PAINT);
  c.drawCircle(12,17.8f,1.25f,PAINT);
  c.restore();
 }
 private static void unknown(Canvas c,int tint){
  PAINT.setStyle(Paint.Style.STROKE);PAINT.setStrokeWidth(1.8f);
  PAINT.setColor(tint);c.drawCircle(12,12,8.6f,PAINT);
  PAINT.setStyle(Paint.Style.FILL);PAINT.setColor(IVORY);
  c.drawCircle(12,16.8f,1.3f,PAINT);
  PAINT.setStyle(Paint.Style.STROKE);PAINT.setStrokeWidth(2f);
  PATH.reset();PATH.moveTo(9.2f,9.4f);
  PATH.cubicTo(9.2f,5.8f,15.4f,6.2f,14.6f,9.6f);PATH.lineTo(12,12.4f);
  c.drawPath(PATH,PAINT);
 }

 /** Path and paint are allocated once; no animation, bitmap or draw-time
  *  allocation. Not final: WeatherCardView.Icon (Argos TV) extends it to
  *  keep its existing callers (RainStripView, tests) unchanged. */
 static class Icon extends View {
  static final int CLOUD=0,RAIN=1,DROP=2,WIND=3,GUST=4,CLOCK=5,HOURGLASS=6,SUN=7,SNOW=8,FOG=9,UNKNOWN=10,SUN_CLOUD=11,MOON=12,MOON_CLOUD=13,
   STORM=14,HAIL=15,VOICE=16,ALERT_SEVERE=17,ALERT_EXTREME=18,QUAKE=19,
   TSUNAMI=20,MARKET=21,SATELLITE=22,SUMMARY=23;
  final int kind;
  private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);private final Path path=new Path();
  Icon(Context c,int kind){super(c);this.kind=kind;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);paint.setColor(Color.WHITE);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1.5f);paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeJoin(Paint.Join.ROUND);
   if(kind==CLOUD||kind==RAIN||kind==SNOW||kind==FOG||kind==STORM||kind==HAIL){path.moveTo(6,16);path.cubicTo(0,16,1,8,6,8);path.cubicTo(8,1,17,2,18,8);path.cubicTo(24,8,24,16,18,16);path.lineTo(6,16);if(kind==RAIN){line(7,19,5,22);line(13,19,11,22);line(19,19,17,22);}if(kind==STORM){path.moveTo(13,15);path.lineTo(8.5f,20.5f);path.lineTo(11.5f,20.5f);path.lineTo(10,24);path.lineTo(15.5f,18);path.lineTo(12.5f,18);path.close();}if(kind==HAIL){path.addCircle(7,20,1.3f,Path.Direction.CW);path.addCircle(13,21.5f,1.3f,Path.Direction.CW);path.addCircle(19,20,1.3f,Path.Direction.CW);}if(kind==SNOW){line(7,19,7,23);line(5,21,9,21);line(17,19,17,23);line(15,21,19,21);}if(kind==FOG){line(4,19,20,19);line(7,22,17,22);}}
   else if(kind==DROP){path.moveTo(12,2);path.cubicTo(10,6,4,12,5,17);path.cubicTo(7,25,19,23,19,16);path.cubicTo(19,12,14,5,12,2);path.close();}
   else if(kind==WIND||kind==GUST){line(2,8,16,8);path.moveTo(16,8);path.cubicTo(23,8,21,0,17,3);line(2,13,20,13);line(5,18,14,18);path.moveTo(14,18);path.cubicTo(20,18,19,24,15,21);if(kind==GUST)line(1,4,8,4);}
   else if(kind==CLOCK){path.addCircle(12,12,9,Path.Direction.CW);line(12,6,12,12);line(12,12,17,15);}
   else if(kind==HOURGLASS){line(5,3,19,3);line(5,21,19,21);path.moveTo(6,3);path.cubicTo(6,10,18,14,18,21);path.moveTo(18,3);path.cubicTo(18,10,6,14,6,21);}
   else if(kind==SUN){path.addCircle(12,12,5,Path.Direction.CW);line(12,1,12,4);line(12,20,12,23);line(1,12,4,12);line(20,12,23,12);line(4,4,6,6);line(18,18,20,20);line(4,20,6,18);line(18,6,20,4);}
   else if(kind==MOON||kind==MOON_CLOUD){
    path.moveTo(17,3);path.cubicTo(7,5,7,17,17,20);
    path.cubicTo(7,23,3,17,4,11);path.cubicTo(5,5,10,2,17,3);
    if(kind==MOON_CLOUD){path.moveTo(6,20);path.cubicTo(0,20,2,14,6,14);path.cubicTo(9,9,16,11,17,15);path.cubicTo(23,14,24,20,19,20);path.lineTo(6,20);}
   }
   else if(kind==SUN_CLOUD){
    path.addCircle(17,7,3,Path.Direction.CW);
    line(17,1,17,3);line(22,7,24,7);line(13,3,12,2);
    path.moveTo(5,20);path.cubicTo(0,20,1,13,6,13);path.cubicTo(8,7,17,10,18,15);path.cubicTo(24,14,24,20,19,20);path.lineTo(5,20);
   }
   else if(kind==VOICE){path.addRoundRect(8,2,16,14,4,4,Path.Direction.CW);path.addArc(5,8,19,19,15,150);line(12,19,12,22);line(8,22,16,22);}
   else if(kind==ALERT_SEVERE||kind==ALERT_EXTREME){path.moveTo(12,3);path.lineTo(22,20);path.lineTo(2,20);path.close();line(12,9,12,15);line(12,17.5f,12,17.7f);}
   else if(kind==QUAKE){path.addCircle(12,12,2,Path.Direction.CW);path.addCircle(12,12,6,Path.Direction.CW);path.addCircle(12,12,10,Path.Direction.CW);}
   else if(kind==TSUNAMI){for(int row=0;row<2;row++){float y=9+row*7;path.moveTo(1,y);for(float x=1;x<=23;x+=2)path.lineTo(x,y+(float)Math.sin(x/3.6f)*2.1f);}}
   else if(kind==MARKET){line(3,20,21,20);path.moveTo(12,4);path.lineTo(18,10);path.lineTo(14,10);path.lineTo(14,17);path.lineTo(10,17);path.lineTo(10,10);path.lineTo(6,10);path.close();}
   else if(kind==SATELLITE){path.addOval(2,6.5f,22,17.5f,Path.Direction.CW);path.addCircle(12,12,2,Path.Direction.CW);path.addCircle(20,8,2.2f,Path.Direction.CW);}
   else if(kind==SUMMARY){path.addCircle(6.5f,12,2.2f,Path.Direction.CW);path.addCircle(12,12,2.2f,Path.Direction.CW);path.addCircle(17.5f,12,2.2f,Path.Direction.CW);}
   else{path.addCircle(12,12,9,Path.Direction.CW);path.moveTo(9,9);path.cubicTo(9,5,17,6,15,10);path.lineTo(12,13);line(12,13,12,15);line(12,18,12,18.2f);}
  }
  private void line(float x,float y,float xx,float yy){path.moveTo(x,y);path.lineTo(xx,yy);}
  @Override protected void onDraw(Canvas canvas){super.onDraw(canvas);canvas.save();canvas.scale(getWidth()/24f,getHeight()/24f);canvas.drawPath(path,paint);canvas.restore();}
 }
}
