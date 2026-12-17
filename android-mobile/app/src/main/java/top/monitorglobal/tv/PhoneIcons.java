package top.monitorglobal.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** Small local vector glyphs; no remote artwork. Hero weather icons
 *  animate premium (FULL) through the shared core BroadcastIcons,
 *  respecting the system animator/reduced-motion setting; rows and
 *  tabs stay still (one animated icon per screen). */
final class PhoneIcons extends View {
 static final int RADAR=0,HOME=1,MAP=2,CLOUD=3,BELL=4,RAIN=5,DROP=6,WIND=7,CLOCK=8,DEPTH=9,REFRESH=10,SUN=11,SNOW=12,UNKNOWN=13,MOON=14,SEISMIC=15,MORE=16,STORM=17,HAIL=18;
 private final int kind;private final boolean animated;private final long started=android.os.SystemClock.uptimeMillis();
 private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);private final Path path=new Path();
 PhoneIcons(Context c,int kind,int color){this(c,kind,color,false);}
 PhoneIcons(Context c,int kind,int color,boolean animated){
  super(c);this.kind=kind;this.animated=animated;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);paint.setColor(color);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1.6f);paint.setStrokeJoin(Paint.Join.ROUND);paint.setStrokeCap(Paint.Cap.ROUND);
  if(kind==RADAR){path.addCircle(12,12,10,Path.Direction.CW);path.addCircle(12,12,6.5f,Path.Direction.CW);path.addCircle(12,12,3,Path.Direction.CW);line(12,12,19,5);}
  else if(kind==HOME){path.moveTo(2,11);path.lineTo(12,3);path.lineTo(22,11);path.moveTo(5,9);path.lineTo(5,22);path.lineTo(10,22);path.lineTo(10,15);path.lineTo(14,15);path.lineTo(14,22);path.lineTo(19,22);path.lineTo(19,9);}
  else if(kind==MAP){path.moveTo(2,5);path.lineTo(8,2);path.lineTo(16,5);path.lineTo(22,2);path.lineTo(22,19);path.lineTo(16,22);path.lineTo(8,19);path.lineTo(2,22);path.close();line(8,2,8,19);line(16,5,16,22);}
  else if(kind==CLOUD||kind==RAIN||kind==SNOW||kind==STORM||kind==HAIL){path.moveTo(6,16);path.cubicTo(0,16,1,8,6,8);path.cubicTo(8,1,17,2,18,8);path.cubicTo(24,8,24,16,18,16);path.lineTo(6,16);if(kind==RAIN){line(7,19,5,22);line(13,19,11,22);line(19,19,17,22);}if(kind==STORM){path.moveTo(13,15);path.lineTo(8.5f,20.5f);path.lineTo(11.5f,20.5f);path.lineTo(10,24);path.lineTo(15.5f,18);path.lineTo(12.5f,18);path.close();}if(kind==HAIL){path.addCircle(7,20,1.3f,Path.Direction.CW);path.addCircle(13,21.5f,1.3f,Path.Direction.CW);path.addCircle(19,20,1.3f,Path.Direction.CW);}if(kind==SNOW){line(7,19,7,23);line(5,21,9,21);line(17,19,17,23);line(15,21,19,21);}}
  else if(kind==BELL){path.moveTo(4,17);path.lineTo(6,14);path.lineTo(6,9);path.cubicTo(6,1,18,1,18,9);path.lineTo(18,14);path.lineTo(20,17);path.close();path.moveTo(9,21);path.quadTo(12,24,15,21);}
  else if(kind==DROP){path.moveTo(12,2);path.cubicTo(9,7,3,13,5,18);path.cubicTo(8,26,20,22,19,16);path.cubicTo(19,12,14,5,12,2);path.close();}
  else if(kind==WIND){line(2,7,15,7);path.moveTo(15,7);path.cubicTo(22,7,21,0,16,3);line(2,12,20,12);line(4,18,13,18);path.moveTo(13,18);path.cubicTo(20,18,19,25,14,22);}
  else if(kind==CLOCK){path.addCircle(12,12,9,Path.Direction.CW);line(12,6,12,12);line(12,12,17,15);}
  else if(kind==DEPTH){line(12,2,12,15);line(7,10,12,15);line(12,15,17,10);line(4,20,20,20);}
  else if(kind==REFRESH){path.moveTo(20,9);path.cubicTo(17,0,3,3,4,13);path.moveTo(4,15);path.cubicTo(7,24,21,21,20,11);line(20,3,20,9);line(20,9,14,9);line(4,21,4,15);line(4,15,10,15);}
  else if(kind==SUN){path.addCircle(12,12,5,Path.Direction.CW);line(12,1,12,4);line(12,20,12,23);line(1,12,4,12);line(20,12,23,12);line(4,4,6,6);line(18,18,20,20);line(4,20,6,18);line(18,6,20,4);}
  else if(kind==MOON){path.moveTo(16,2);path.cubicTo(7,2,3,7,3,13);path.cubicTo(3,20,9,23,15,22);path.cubicTo(19,21,21,18,22,15);path.cubicTo(13,18,8,11,16,2);path.close();}
  else if(kind==SEISMIC){path.moveTo(2,12);path.lineTo(6,12);path.lineTo(9,5);path.lineTo(12,19);path.lineTo(15,8);path.lineTo(18,12);path.lineTo(22,12);}
  else if(kind==MORE){path.addCircle(5,12,1,Path.Direction.CW);path.addCircle(12,12,1,Path.Direction.CW);path.addCircle(19,12,1,Path.Direction.CW);}
  else{path.addCircle(12,12,9,Path.Direction.CW);path.moveTo(9,9);path.cubicTo(9,5,17,6,15,10);path.lineTo(12,13);line(12,13,12,15);line(12,18,12,18.1f);}
 }
 private void line(float x,float y,float xx,float yy){path.moveTo(x,y);path.lineTo(xx,yy);}
 @Override protected void onDraw(Canvas c){
  super.onDraw(c);
  int core=coreKind(kind);
  if(animated&&core>=0){
   boolean motion=android.animation.ValueAnimator.areAnimatorsEnabled();
   float size=Math.min(getWidth(),getHeight());
   BroadcastIcons.drawAnimated(c,core,(getWidth()-size)/2f,
    (getHeight()-size)/2f,size,coreTint(kind),
    android.os.SystemClock.uptimeMillis()-started,0,
    motion?TvEffectsController.EffectsMode.FULL
     :TvEffectsController.EffectsMode.OFF,false,0);
   if(motion&&isShown())postInvalidateOnAnimation();
   return;
  }
  int save=c.save();c.scale(getWidth()/24f,getHeight()/24f);
  c.drawPath(path,paint);c.restoreToCount(save);
 }
 private static int coreKind(int kind){
  switch(kind){
   case RAIN:return BroadcastIcons.Icon.RAIN;
   case STORM:return BroadcastIcons.Icon.STORM;
   case HAIL:return BroadcastIcons.Icon.HAIL;
   case SUN:return BroadcastIcons.Icon.SUN;
   case MOON:return BroadcastIcons.Icon.MOON;
   case CLOUD:return BroadcastIcons.Icon.CLOUD;
   case SNOW:return BroadcastIcons.Icon.SNOW;
   default:return -1;
  }
 }
 private static int coreTint(int kind){
  switch(kind){
   case STORM:case HAIL:return BroadcastIcons.TINT_STORM;
   case SUN:return BroadcastIcons.TINT_TEMP;
   case RAIN:return BroadcastIcons.TINT_RAIN;
   default:return BroadcastIcons.TINT_SATELLITE;
  }
 }
 static int condition(String key){return condition(key,System.currentTimeMillis());}
 static int condition(String key,long at){if(key==null)return UNKNOWN;switch(key){case "Clear":case "MostlyClear":case "PartlyCloudy":return PhoneDaylight.isDay(at)?SUN:MOON;case "MostlyCloudy":case "Cloudy":return CLOUD;case "Rain":case "Drizzle":case "HeavyRain":return RAIN;case "Thunderstorms":case "StrongStorms":case "ScatteredThunderstorms":case "IsolatedThunderstorms":return STORM;case "Hail":case "HeavyHail":return HAIL;case "Snow":case "HeavySnow":return SNOW;default:return UNKNOWN;}}
}
