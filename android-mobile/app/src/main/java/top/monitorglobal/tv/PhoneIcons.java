package top.monitorglobal.tv;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.View;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

/**
 * Premium animated event icons for the phone (FULL by default).
 *
 * Rules kept here, from the approved demo and the visual plan:
 * movement stays clipped inside the icon box, every variation is a slow
 * ramp (never strobe), only ONE featured icon animates at a time on the
 * whole screen, animation costs nothing while the icon is off screen or
 * detached, and the system reduced-motion setting
 * ({@link ValueAnimator#areAnimatorsEnabled()}) freezes every icon in its
 * complete rest pose. Movement never invents data: the clock does not
 * tick, the refresh glyph only turns while a real refresh runs, and the
 * seismic rings are a symbol in the detail hero, never a map marker.
 * Severe is an outlined triangle with a contained pulse and a single
 * ruler; extreme is filled, pulses one step stronger and carries a
 * double ruler, so the graver level also wins by form, not only colour.
 */
final class PhoneIcons extends View {
 static final int RADAR=0,HOME=1,MAP=2,CLOUD=3,BELL=4,RAIN=5,DROP=6,WIND=7,CLOCK=8,DEPTH=9,REFRESH=10,SUN=11,SNOW=12,UNKNOWN=13,MOON=14,SEISMIC=15,MORE=16;
 static final int STORM=17,FOG=18,PARTLY=19,PARTLY_NIGHT=20,HAIL=21,SEVERE=22,EXTREME=23,TSUNAMI=24;
 /** Official gold used only as the premium detail accent; never a logo. */
 static final int GOLD=0xffe8b84b;
 private static final int IVORY=0xfff5f1e8;

 private final int kind;
 private final int color;
 private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
 private final Paint fill=new Paint(Paint.ANTI_ALIAS_FLAG);
 private final Path path=new Path();
 private boolean featured;
 private int priority;
 private boolean spinning;
 private long spinStartedAt;
 private long startedAt;
 private boolean ticking;
 private final Rect visibleRect=new Rect();
 private final Runnable recheck=new Runnable(){
  @Override public void run(){
   if(!featured||!isAttachedToWindow())return;
   recomputeWinner();
   if(!isWinner())postDelayed(this,600);
  }
 };

 PhoneIcons(Context c,int kind,int color){
  super(c);
  this.kind=kind;
  this.color=color;
  setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
  paint.setStyle(Paint.Style.STROKE);
  paint.setStrokeWidth(1.7f);
  paint.setStrokeJoin(Paint.Join.ROUND);
  paint.setStrokeCap(Paint.Cap.ROUND);
  fill.setStyle(Paint.Style.FILL);
 }

 /**
  * Marks this icon as the featured one of its card. FULL loop while it is
  * the single on-screen winner; a higher priority wins, ties keep the
  * first drawn, so a list never turns into several pulsing glyphs.
  */
 PhoneIcons featured(int priority){
  this.featured=true;
  this.priority=priority;
  if(isAttachedToWindow()){register();recomputeWinner();}
  return this;
 }

 /** Refresh glyph: turns only while a real refresh is running. */
 void setSpinning(boolean on){
  if(spinning==on)return;
  spinning=on;
  if(on)spinStartedAt=SystemClock.uptimeMillis();
  updateTicking();
  invalidate();
 }

 // ----- single-winner coordination -------------------------------------
 private static final List<WeakReference<PhoneIcons>> FEATURED=new ArrayList<>();
 private static WeakReference<PhoneIcons> winner;

 private void register(){
  for(WeakReference<PhoneIcons> ref:FEATURED)if(ref.get()==this)return;
  FEATURED.add(new WeakReference<>(this));
 }
 private boolean isWinner(){return winner!=null&&winner.get()==this;}
 private boolean onScreen(){
  return isAttachedToWindow()&&getVisibility()==VISIBLE&&isShown()
   &&getGlobalVisibleRect(visibleRect)&&visibleRect.width()>0&&visibleRect.height()>0;
 }
 private static void recomputeWinner(){
  PhoneIcons best=null;
  for(int i=FEATURED.size()-1;i>=0;i--){
   PhoneIcons icon=FEATURED.get(i).get();
   if(icon==null||!icon.isAttachedToWindow()){FEATURED.remove(i);continue;}
   if(!icon.onScreen())continue;
   if(best==null||icon.priority>best.priority)best=icon;
  }
  PhoneIcons previous=winner==null?null:winner.get();
  if(previous==best)return;
  winner=best==null?null:new WeakReference<>(best);
  if(previous!=null)previous.updateTicking();
  if(best!=null)best.updateTicking();
 }

 @Override protected void onAttachedToWindow(){
  super.onAttachedToWindow();
  if(featured){register();recomputeWinner();removeCallbacks(recheck);postDelayed(recheck,600);}
  updateTicking();
 }
 @Override protected void onDetachedFromWindow(){
  removeCallbacks(recheck);
  ticking=false;
  super.onDetachedFromWindow();
  if(featured)recomputeWinner();
 }
 @Override protected void onVisibilityChanged(View changed,int visibility){
  super.onVisibilityChanged(changed,visibility);
  if(featured)recomputeWinner();
  updateTicking();
 }
 @Override protected void onWindowVisibilityChanged(int visibility){
  super.onWindowVisibilityChanged(visibility);
  if(featured)recomputeWinner();
  updateTicking();
 }

 private boolean shouldAnimate(){
  if(!ValueAnimator.areAnimatorsEnabled())return false;
  if(kind==REFRESH)return spinning&&isAttachedToWindow()&&isShown();
  return featured&&isWinner()&&onScreen();
 }
 private void updateTicking(){
  boolean animate=shouldAnimate();
  if(animate&&!ticking){
   ticking=true;
   startedAt=SystemClock.uptimeMillis();
   postInvalidateOnAnimation();
  }else if(!animate&&ticking){
   ticking=false;
   invalidate();
  }
 }

 // ----- pure motion math (unit tested, no Android types) ----------------
 static long cycleMillis(int kind){
  switch(kind){
   case RAIN:return 1800;
   case STORM:case HAIL:return 2400;
   case SNOW:case FOG:return 2800;
   case SEISMIC:return 2000;
   case SEVERE:case EXTREME:return 2200;
   case SUN:case PARTLY:return 4200;
   case TSUNAMI:return 3000;
   case RADAR:return 3600;
   default:return 2600;
  }
 }
 static float phaseAt(int kind,long elapsedMs){
  long cycle=cycleMillis(kind);
  long at=((elapsedMs%cycle)+cycle)%cycle;
  return at/(float)cycle;
 }
 /** Rest pose: the complete glyph shown when motion is reduced or static. */
 static float restPhase(int kind){
  switch(kind){
   case STORM:case HAIL:return .42f;
   case SEISMIC:return .5f;
   default:return .35f;
  }
 }
 private static float smooth(float x){
  x=Math.max(0f,Math.min(1f,x));
  return x*x*(3f-2f*x);
 }
 /** Bolt light: slow ramp up, hold, slow ramp down. Never a flash. */
 static float boltAlpha(float phase){
  if(phase<.3f)return .3f+.7f*smooth(phase/.3f);
  if(phase<.62f)return 1f;
  return 1f-.65f*smooth((phase-.62f)/.38f);
 }
 /** Rain drop centre Y inside the box, staggered per drop. */
 static float dropY(float phase,int index){
  float p=(phase+index*.33f)%1f;
  return 18.2f+4.3f*p;
 }
 static float dropAlpha(float phase,int index){
  float p=(phase+index*.33f)%1f;
  return smooth(p/.18f)*(1f-smooth((p-.78f)/.22f));
 }
 /** Hail: straight fall with a small rebound at the end, inside the box. */
 static float hailY(float phase,int index){
  float p=(phase+index*.33f)%1f;
  if(p<.72f)return 17.8f+4.6f*smooth(p/.72f);
  float q=(p-.72f)/.28f;
  return 22.4f-1.1f*(float)Math.sin(Math.PI*q);
 }
 /** Fog lines drift sideways, each on its own offset, bounded. */
 static float fogOffset(float phase,int index){
  return 1.25f*(float)Math.sin(2*Math.PI*(phase+index*.22f));
 }
 /** Seismic ring radius from the epicentre, always inside the box. */
 static float ringRadius(float phase,int index){
  float p=(phase+index*.5f)%1f;
  return 2.2f+8f*p;
 }
 static float ringAlpha(float phase,int index){
  float p=(phase+index*.5f)%1f;
  return (1f-p)*.95f;
 }
 /**
  * Severity pulse scale. Severe breathes contained; extreme one clear
  * step stronger. Both stay inside the box (the triangle is drawn with
  * margin for the extreme peak).
  */
 static float pulseScale(int kind,float phase){
  float wave=.5f-.5f*(float)Math.cos(2*Math.PI*phase);
  if(kind==EXTREME)return 1f+.07f*wave;
  if(kind==SEVERE)return 1f+.03f*wave;
  return 1f;
 }
 /** Sun rays rock gently instead of spinning like a loader. */
 static float rayAngle(float phase){
  return 11f*(float)Math.sin(2*Math.PI*phase);
 }
 static float cloudDrift(float phase){
  return .8f*(float)Math.sin(2*Math.PI*phase);
 }

 // ----- drawing ----------------------------------------------------------
 @Override protected void onDraw(Canvas c){
  super.onDraw(c);
  if(getWidth()<=0||getHeight()<=0)return;
  boolean animate=shouldAnimate();
  float phase;
  if(kind==REFRESH&&spinning&&ValueAnimator.areAnimatorsEnabled()){
   phase=((SystemClock.uptimeMillis()-spinStartedAt)%700)/700f;
  }else if(animate){
   phase=phaseAt(kind,SystemClock.uptimeMillis()-startedAt);
  }else{
   phase=restPhase(kind);
  }
  int core=featured?coreKind(kind):-1;
  if(core>=0){
   // Featured glyphs are the same premium core set the TV tarja uses
   // (BroadcastIcons, FULL); this class only decides which single icon
   // may move, and reduced motion rests it in the final pose.
   int save=c.save();
   c.clipRect(0,0,getWidth(),getHeight());
   c.scale(getWidth()/24f,getHeight()/24f);
   drawHalo(c);
   c.restoreToCount(save);
   float size=Math.min(getWidth(),getHeight());
   BroadcastIcons.drawAnimated(c,core,(getWidth()-size)/2f,(getHeight()-size)/2f,
    size,coreTint(kind),animate?SystemClock.uptimeMillis()-startedAt:0,0,
    animate?TvEffectsController.EffectsMode.FULL
     :TvEffectsController.EffectsMode.OFF,false,0);
  }else{
   int save=c.save();
   c.clipRect(0,0,getWidth(),getHeight());
   c.scale(getWidth()/24f,getHeight()/24f);
   if(featured)drawHalo(c);
   drawGlyph(c,phase,animate);
   c.restoreToCount(save);
  }
  if(animate){
   if(featured&&!onScreen()){recomputeWinner();return;}
   postInvalidateOnAnimation();
  }
 }

 /** Phone kind -> shared core glyph, or -1 for phone-only glyphs. */
 private static int coreKind(int kind){
  switch(kind){
   case RAIN:return BroadcastIcons.Icon.RAIN;
   case STORM:return BroadcastIcons.Icon.STORM;
   case HAIL:return BroadcastIcons.Icon.HAIL;
   case FOG:return BroadcastIcons.Icon.FOG;
   case SUN:return BroadcastIcons.Icon.SUN;
   case MOON:return BroadcastIcons.Icon.MOON;
   case PARTLY:return BroadcastIcons.Icon.SUN_CLOUD;
   case PARTLY_NIGHT:return BroadcastIcons.Icon.MOON_CLOUD;
   case CLOUD:return BroadcastIcons.Icon.CLOUD;
   case SNOW:return BroadcastIcons.Icon.SNOW;
   case SEISMIC:return BroadcastIcons.Icon.QUAKE;
   case TSUNAMI:return BroadcastIcons.Icon.TSUNAMI;
   case SEVERE:return BroadcastIcons.Icon.ALERT_SEVERE;
   case EXTREME:return BroadcastIcons.Icon.ALERT_EXTREME;
   default:return -1;
  }
 }
 private static int coreTint(int kind){
  switch(kind){
   case STORM:case HAIL:return BroadcastIcons.TINT_STORM;
   case SUN:case PARTLY:return BroadcastIcons.TINT_TEMP;
   case RAIN:return BroadcastIcons.TINT_RAIN;
   case SEISMIC:return BroadcastIcons.TINT_QUAKE;
   case TSUNAMI:return BroadcastIcons.TINT_TSUNAMI;
   case SEVERE:return BroadcastIcons.TINT_SEVERE;
   case EXTREME:return BroadcastIcons.TINT_EXTREME;
   default:return BroadcastIcons.TINT_SATELLITE;
  }
 }

 private void drawHalo(Canvas c){
  // Soft premium glow behind the featured glyph only.
  fill.setColor(color);
  fill.setAlpha(26);
  c.drawCircle(12,12,11.2f,fill);
  fill.setAlpha(18);
  c.drawCircle(12,12,8.6f,fill);
  fill.setAlpha(255);
 }

 private void stroke(Canvas c,int tint,float alpha){
  paint.setColor(tint);
  paint.setAlpha(Math.round(255*Math.max(0f,Math.min(1f,alpha))));
  c.drawPath(path,paint);
  paint.setAlpha(255);
  path.reset();
 }
 private void line(float x,float y,float xx,float yy){path.moveTo(x,y);path.lineTo(xx,yy);}

 private void cloudPath(float dx,float dy,float scale){
  // Cloud body centred in the box, optionally washed with a soft fill.
  path.moveTo(6.5f*scale+dx,16*scale+dy);
  path.cubicTo(1.5f*scale+dx,16*scale+dy,2.2f*scale+dx,9*scale+dy,6.5f*scale+dx,8.6f*scale+dy);
  path.cubicTo(8.2f*scale+dx,3.4f*scale+dy,16.4f*scale+dx,3.8f*scale+dy,17.6f*scale+dx,8.6f*scale+dy);
  path.cubicTo(22.6f*scale+dx,8.8f*scale+dy,22.6f*scale+dx,16*scale+dy,17.8f*scale+dx,16*scale+dy);
  path.close();
 }
 private void drawCloud(Canvas c,float dx,float dy,float scale,int tint,float alpha){
  cloudPath(dx,dy,scale);
  if(featured){
   fill.setColor(tint);
   fill.setAlpha(30);
   c.drawPath(path,fill);
   fill.setAlpha(255);
  }
  stroke(c,tint,alpha);
 }
 private void boltPath(float cx,float top,float scale){
  path.moveTo(cx+1.6f*scale,top);
  path.lineTo(cx-2.2f*scale,top+4.6f*scale);
  path.lineTo(cx+.2f*scale,top+4.6f*scale);
  path.lineTo(cx-1.6f*scale,top+8.6f*scale);
  path.lineTo(cx+2.6f*scale,top+3.4f*scale);
  path.lineTo(cx+.2f*scale,top+3.4f*scale);
  path.close();
 }
 private void drawSun(Canvas c,float cx,float cy,float r,float phase,boolean full){
  float angle=rayAngle(phase);
  int rays=full?8:5;
  for(int i=0;i<rays;i++){
   double a=Math.toRadians(angle+i*(full?45:36)-90-(full?0:72));
   float inner=r+1.6f,outer=r+3.6f;
   line(cx+inner*(float)Math.cos(a),cy+inner*(float)Math.sin(a),
        cx+outer*(float)Math.cos(a),cy+outer*(float)Math.sin(a));
  }
  stroke(c,GOLD,1f);
  path.addCircle(cx,cy,r,Path.Direction.CW);
  if(featured){
   fill.setColor(GOLD);
   fill.setAlpha(46);
   c.drawPath(path,fill);
   fill.setAlpha(255);
  }
  stroke(c,GOLD,1f);
 }
 private void drawMoon(Canvas c,float dx,float phase){
  float rock=1.6f*(float)Math.sin(2*Math.PI*phase);
  path.moveTo(16+dx,2.6f+rock*.2f);
  path.cubicTo(7.5f+dx,2.4f,3.4f+dx,7.2f,3.4f+dx,12.6f);
  path.cubicTo(3.4f+dx,19.4f,9+dx,22.6f,15+dx,21.8f);
  path.cubicTo(18.6f+dx,21.2f,20.8f+dx,18.4f,21.6f+dx,15.4f);
  path.cubicTo(13.4f+dx,18.2f,8.6f+dx,11.4f,16+dx,2.6f+rock*.2f);
  path.close();
  if(featured){
   fill.setColor(color);
   fill.setAlpha(34);
   c.drawPath(path,fill);
   fill.setAlpha(255);
  }
  stroke(c,color,1f);
 }

 private void drawGlyph(Canvas c,float phase,boolean animate){
  switch(kind){
   case RADAR:{
    for(float r:new float[]{10f,6.5f,3f})path.addCircle(12,12,r,Path.Direction.CW);
    stroke(c,color,.9f);
    double a=Math.toRadians(animate?phase*360-45:-45);
    line(12,12,12+9.4f*(float)Math.cos(a),12+9.4f*(float)Math.sin(a));
    stroke(c,GOLD,1f);
    fill.setColor(GOLD);c.drawCircle(12,12,1.3f,fill);
    break;
   }
   case HOME:
    path.moveTo(2.5f,11);path.lineTo(12,3);path.lineTo(21.5f,11);
    path.moveTo(5,9.2f);path.lineTo(5,21.5f);path.lineTo(10,21.5f);
    path.lineTo(10,15);path.lineTo(14,15);path.lineTo(14,21.5f);
    path.lineTo(19,21.5f);path.lineTo(19,9.2f);
    stroke(c,color,1f);
    break;
   case MAP:
    path.moveTo(2.5f,5);path.lineTo(8,2.5f);path.lineTo(16,5);path.lineTo(21.5f,2.5f);
    path.lineTo(21.5f,19);path.lineTo(16,21.5f);path.lineTo(8,19);path.lineTo(2.5f,21.5f);
    path.close();line(8,2.5f,8,19);line(16,5,16,21.5f);
    stroke(c,color,1f);
    break;
   case CLOUD:
    drawCloud(c,animate?cloudDrift(phase):0,.6f,1f,color,1f);
    break;
   case PARTLY:
    drawSun(c,8.6f,8.4f,3.4f,phase,false);
    drawCloud(c,2.6f,5.4f,.86f,color,1f);
    break;
   case PARTLY_NIGHT:
    drawMoon(c,-3.4f,phase);
    drawCloud(c,2.8f,5.6f,.86f,color,1f);
    break;
   case RAIN:{
    drawCloud(c,0,-1.4f,1f,color,1f);
    for(int i=0;i<3;i++){
     float x=7.2f+i*4.8f;
     float y=animate?dropY(phase,i):19.6f+(i%2)*1.6f;
     float a=animate?dropAlpha(phase,i):1f;
     line(x,y-1.7f,x-1.1f,y+1.5f);
     stroke(c,color,Math.max(.12f,a));
    }
    break;
   }
   case STORM:{
    drawCloud(c,0,-2.2f,1f,color,1f);
    boltPath(12.2f,13.6f,1f);
    float a=animate?boltAlpha(phase):1f;
    fill.setColor(GOLD);
    fill.setAlpha(Math.round(255*a));
    c.drawPath(path,fill);
    fill.setAlpha(255);
    stroke(c,GOLD,a);
    break;
   }
   case HAIL:{
    drawCloud(c,0,-2.2f,1f,color,1f);
    boltPath(9.4f,13.8f,.72f);
    float a=animate?boltAlpha(phase):1f;
    fill.setColor(GOLD);
    fill.setAlpha(Math.round(255*a));
    c.drawPath(path,fill);
    fill.setAlpha(255);
    path.reset();
    fill.setColor(color);
    for(int i=0;i<2;i++){
     float x=15.4f+i*4.2f;
     float y=animate?hailY(phase,i):19.8f+i*1.8f;
     c.drawCircle(x,y,1.25f,fill);
    }
    break;
   }
   case SNOW:{
    drawCloud(c,0,-1.6f,1f,color,1f);
    for(int i=0;i<3;i++){
     float p=animate?(phase+i*.33f)%1f:.45f+i*.18f;
     float x=6.8f+i*5.2f+(animate?1.1f*(float)Math.sin(2*Math.PI*(phase+i*.3f)):0);
     float y=17.6f+4.6f*p;
     float a=animate?dropAlpha(phase,i):1f;
     line(x-1.5f,y,x+1.5f,y);line(x,y-1.5f,x,y+1.5f);
     line(x-1.05f,y-1.05f,x+1.05f,y+1.05f);line(x+1.05f,y-1.05f,x-1.05f,y+1.05f);
     stroke(c,color,Math.max(.15f,a));
    }
    break;
   }
   case FOG:{
    drawCloud(c,0,-3.4f,.92f,color,.95f);
    for(int i=0;i<3;i++){
     float off=animate?fogOffset(phase,i):(i-1)*.9f;
     float y=16.6f+i*3.1f;
     float left=(i==1?5.6f:4.2f)+off;
     float right=(i==1?18.4f:19.8f)+off;
     line(left,y,right,y);
     stroke(c,color,.95f-i*.14f);
    }
    break;
   }
   case BELL:{
    float swing=animate?5f*(float)Math.sin(2*Math.PI*phase):0;
    int save=c.save();
    c.rotate(swing,12,4);
    path.moveTo(4.5f,17);path.lineTo(6.2f,14);path.lineTo(6.2f,9.2f);
    path.cubicTo(6.2f,2.2f,17.8f,2.2f,17.8f,9.2f);
    path.lineTo(17.8f,14);path.lineTo(19.5f,17);path.close();
    stroke(c,color,1f);
    path.moveTo(9.2f,20.4f);path.quadTo(12,23.2f,14.8f,20.4f);
    stroke(c,GOLD,1f);
    c.restoreToCount(save);
    break;
   }
   case DROP:{
    float breathe=animate?.35f*(float)Math.sin(2*Math.PI*phase):0;
    path.moveTo(12,2.4f-breathe);
    path.cubicTo(9.2f,7,4.6f,12.4f,5.6f,17.2f);
    path.cubicTo(6.8f,22.4f,17.2f,22.4f,18.4f,17.2f);
    path.cubicTo(19.4f,12.4f,14.8f,7,12,2.4f-breathe);
    path.close();
    if(featured){
     fill.setColor(color);fill.setAlpha(36);c.drawPath(path,fill);fill.setAlpha(255);
    }
    stroke(c,color,1f);
    break;
   }
   case WIND:{
    float off=animate?1.1f*(float)Math.sin(2*Math.PI*phase):0;
    line(2.5f+off,7,15,7);
    path.moveTo(15,7);path.cubicTo(21.6f,7,20.8f,.8f,16.2f,3.2f);
    line(2.5f-off*.6f,12,19.6f,12);
    line(4.5f+off,17.6f,13,17.6f);
    path.moveTo(13,17.6f);path.cubicTo(19.6f,17.6f,18.8f,23.6f,14.4f,21.2f);
    stroke(c,color,1f);
    break;
   }
   case CLOCK:
    // Static on purpose: a moving hand would invent a time reading.
    path.addCircle(12,12,9,Path.Direction.CW);
    line(12,6.4f,12,12);line(12,12,16.6f,14.8f);
    stroke(c,color,1f);
    break;
   case DEPTH:{
    float bob=animate?.9f*(.5f-.5f*(float)Math.cos(2*Math.PI*phase)):0;
    line(12,2.4f+bob,12,14.6f+bob);
    line(7.2f,10.2f+bob,12,15f+bob);line(12,15f+bob,16.8f,10.2f+bob);
    stroke(c,color,1f);
    line(4,20.4f,20,20.4f);
    stroke(c,GOLD,1f);
    break;
   }
   case REFRESH:{
    int save=c.save();
    if(spinning&&ValueAnimator.areAnimatorsEnabled())c.rotate(phase*360f,12,12);
    path.moveTo(19.6f,9.2f);path.cubicTo(16.8f,1.6f,3.8f,3.6f,4.4f,12.6f);
    path.moveTo(4.4f,14.8f);path.cubicTo(7.2f,22.4f,20.2f,20.4f,19.6f,11.4f);
    line(19.6f,3.4f,19.6f,9.2f);line(19.6f,9.2f,13.8f,9.2f);
    line(4.4f,20.6f,4.4f,14.8f);line(4.4f,14.8f,10.2f,14.8f);
    stroke(c,color,1f);
    c.restoreToCount(save);
    break;
   }
   case SUN:
    drawSun(c,12,12,4.6f,phase,true);
    break;
   case MOON:
    drawMoon(c,0,phase);
    break;
   case SEISMIC:{
    if(featured){
     // Detail hero: epicentre with expanding rings, inside the box.
     for(int i=0;i<2;i++){
      float r=animate?ringRadius(phase,i):(i==0?4.6f:8.2f);
      float a=animate?ringAlpha(phase,i):(i==0?.95f:.55f);
      path.addCircle(12,12,r,Path.Direction.CW);
      stroke(c,color,Math.max(.1f,a));
     }
     fill.setColor(GOLD);c.drawCircle(12,12,1.7f,fill);
    }else{
     path.moveTo(2,12);path.lineTo(6,12);path.lineTo(9,5);
     path.lineTo(12,19);path.lineTo(15,8);path.lineTo(18,12);path.lineTo(22,12);
     stroke(c,color,1f);
    }
    break;
   }
   case TSUNAMI:{
    float slide=animate?1.5f*(float)Math.sin(2*Math.PI*phase):0;
    float rise=animate?.7f*(.5f-.5f*(float)Math.cos(2*Math.PI*phase)):0;
    for(int row=0;row<2;row++){
     float y=9.5f+row*5.4f-rise*(row==0?1:.4f);
     float off=row==0?slide:-slide*.6f;
     path.moveTo(2.2f+off,y);
     path.cubicTo(5.4f+off,y-3.4f,8.6f+off,y+3.4f,12+off,y);
     path.cubicTo(15.4f+off,y-3.4f,18.6f+off,y+3.4f,21.8f+off,y);
     stroke(c,color,row==0?1f:.65f);
    }
    break;
   }
   case SEVERE:case EXTREME:{
    boolean extreme=kind==EXTREME;
    float scale=animate?pulseScale(kind,phase):1f;
    int save=c.save();
    c.scale(scale,scale,12,11.6f);
    path.moveTo(12,3.4f);path.lineTo(21.4f,19.2f);path.lineTo(2.6f,19.2f);path.close();
    if(extreme){
     fill.setColor(color);c.drawPath(path,fill);path.reset();
     line(12,9.6f,12,14.6f);
     paint.setStrokeWidth(2.3f);
     stroke(c,IVORY,1f);
     paint.setStrokeWidth(1.7f);
     fill.setColor(IVORY);c.drawCircle(12,17.1f,1.15f,fill);
    }else{
     stroke(c,color,1f);
     line(12,9.6f,12,14.6f);
     paint.setStrokeWidth(2.1f);
     stroke(c,color,1f);
     paint.setStrokeWidth(1.7f);
     fill.setColor(color);c.drawCircle(12,17.1f,1.05f,fill);
    }
    c.restoreToCount(save);
    // Ruler under the triangle: single for severe, double for extreme.
    line(5.4f,21.9f,18.6f,21.9f);
    stroke(c,color,1f);
    if(extreme){
     line(7.6f,23.3f,16.4f,23.3f);
     stroke(c,color,.85f);
    }
    break;
   }
   case MORE:
    fill.setColor(color);
    for(int i=0;i<3;i++)c.drawCircle(5+i*7,12,1.65f,fill);
    break;
   default:
    path.addCircle(12,12,9,Path.Direction.CW);
    path.moveTo(9.2f,9.2f);path.cubicTo(9.2f,5.6f,16.6f,6.2f,14.8f,10);
    path.lineTo(12,12.8f);line(12,12.8f,12,14.8f);line(12,17.8f,12,17.9f);
    stroke(c,color,1f);
    break;
  }
 }

 static int condition(String key){return condition(key,System.currentTimeMillis());}
 static int condition(String key,long at){
  if(key==null)return UNKNOWN;
  switch(key){
   case "Clear":case "MostlyClear":return PhoneDaylight.isDay(at)?SUN:MOON;
   case "PartlyCloudy":return PhoneDaylight.isDay(at)?PARTLY:PARTLY_NIGHT;
   case "MostlyCloudy":case "Cloudy":return CLOUD;
   case "Fog":case "Foggy":case "Mist":case "Haze":return FOG;
   case "Thunderstorms":case "StrongStorms":case "ScatteredThunderstorms":
   case "IsolatedThunderstorms":case "Storm":return STORM;
   case "Hail":return HAIL;
   case "Rain":case "Drizzle":case "HeavyRain":return RAIN;
   case "Snow":case "HeavySnow":return SNOW;
   default:return UNKNOWN;
  }
 }
}
