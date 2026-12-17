package top.monitorglobal.tv;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.view.MotionEvent;
import android.view.View;
import java.util.*;

/** Geographic hypocentres with explicitly labelled vertical exaggeration; no inferred geology. */
final class PhoneQuakeVolume extends View {
 private static final int GOLD=0xffffce77;
 private static final float PERSPECTIVE_YAW=-.68f,PERSPECTIVE_TILT=.59f;
 private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
 private final Alert origin;
 private final double kmPerLat=111.2,kmPerLon;
 private double half;
 private final double searchRadius;
 private int vertical=2,foundCount;
 private float tourProgress=1;
 private MapFrame frame;
 private List<List<double[]>> rupture=Collections.emptyList();
 private PhoneFiniteFault finite;
 static final int MAX_NEARBY=100;
 private final List<Alert> nearby=new ArrayList<>(),allNearby=new ArrayList<>();
 private Bitmap terrain;
 private float yaw=PERSPECTIVE_YAW,tilt=PERSPECTIVE_TILT,lastX,lastY,focus;
 private boolean forShare;
 private ValueAnimator tour;
 private boolean paused;
 private java.util.function.Consumer<String> tourListener=label->{};
 PhoneQuakeVolume(Context context,Alert event,List<Alert> candidates){
  super(context);origin=event;
  kmPerLon=kmPerLat*Math.max(.04,Math.cos(Math.toRadians(event.originLatitude)));
  searchRadius=Math.max(55,depth(event)*.64);
  half=Math.max(5,depth(event)*.35);
  updateFrame();
  addNearby(candidates);
  setContentDescription("Bloco sísmico 3D. Arraste para girar. Use os botões para mudar a vista.");
 }
 private void updateFrame(){
  double dy=half/kmPerLat,dx=Math.min(120,half/kmPerLon);
  frame=new MapFrame(origin.originLongitude-dx,origin.originLongitude+dx,
   Math.max(-90,origin.originLatitude-dy),Math.min(90,origin.originLatitude+dy));
 }
 void setRupture(List<List<double[]>> rings){
  rupture=rings;
  for(List<double[]> ring:rings)for(double[] v:ring)
   half=Math.max(half,1.16*Math.max(Math.abs(v[1]-origin.originLatitude)*kmPerLat,
    Math.abs(frame.longitude(v[0])-origin.originLongitude)*kmPerLon));
  updateFrame();terrain=null;invalidate();
 }
 boolean hasRupture(){return !rupture.isEmpty()||finite!=null;}
 boolean hasFiniteFault(){return finite!=null;}
 void setFiniteFault(PhoneFiniteFault model){
  finite=model;
  if(model!=null)for(PhoneFiniteFault.Patch patch:model.patches)for(double[] v:patch.ring)
   half=Math.max(half,1.16*Math.max(Math.abs(v[1]-origin.originLatitude)*kmPerLat,
    Math.abs(frame.longitude(v[0])-origin.originLongitude)*kmPerLon));
  updateFrame();terrain=null;invalidate();
 }
 MapFrame frame(){return frame;}
 double radius(){return searchRadius;}
 double displayRadius(){return half;}
 int nearbyCount(){return foundCount;}
 int verticalScale(){return vertical;}
 void cycleVertical(){stop();vertical=vertical==3?1:vertical+1;invalidate();}
 void setTerrain(Bitmap bitmap){terrain=bitmap;invalidate();}
 List<Alert> nearby(){return new ArrayList<>(nearby);}
 void addNearby(List<Alert> candidates){
  for(Alert a:candidates){
   if(!"earthquake".equals(a.kind)||PhoneQuakeData.sameEvent(a,origin)||!MapFrame.located(a.originLongitude,a.originLatitude)||!known(a))continue;
   double distance=PhoneQuakeData.distance(origin.originLatitude,origin.originLongitude,a.originLatitude,a.originLongitude);
   if(distance<=searchRadius&&Math.abs(a.eventTime-origin.eventTime)<=7*86400000L&&allNearby.stream().noneMatch(b->PhoneQuakeData.sameEvent(a,b)))allNearby.add(a);
  }
  nearby.clear();nearby.addAll(allNearby);
  nearby.sort(Comparator.comparingDouble(a->PhoneQuakeData.distance(origin.originLatitude,origin.originLongitude,a.originLatitude,a.originLongitude)));
  foundCount=allNearby.size();
  if(nearby.size()>MAX_NEARBY)nearby.subList(MAX_NEARBY,nearby.size()).clear();
  double extent=Math.max(5,depth(origin)*.35);
  for(Alert a:nearby)extent=Math.max(extent,1.25*Math.max(Math.abs(frame.longitude(a.originLongitude)-origin.originLongitude)*kmPerLon,Math.abs(a.originLatitude-origin.originLatitude)*kmPerLat));
  for(List<double[]> ring:rupture)for(double[] v:ring)extent=Math.max(extent,1.16*Math.max(Math.abs(frame.longitude(v[0])-origin.originLongitude)*kmPerLon,Math.abs(v[1]-origin.originLatitude)*kmPerLat));
  if(finite!=null)for(PhoneFiniteFault.Patch patch:finite.patches)for(double[] v:patch.ring)extent=Math.max(extent,1.16*Math.max(Math.abs(frame.longitude(v[0])-origin.originLongitude)*kmPerLon,Math.abs(v[1]-origin.originLatitude)*kmPerLat));
  if(Math.abs(extent-half)>.05){half=extent;updateFrame();terrain=null;}
  invalidate();
 }
 private static boolean known(Alert a){return Double.isFinite(a.depth)&&a.depth>=0&&a.depth<=780;}
 private static double depth(Alert a){return known(a)?a.depth:0;}
 boolean canDescend(){return known(origin);}
 void view(boolean top){stop();tourProgress=1;focus=0;yaw=top?0:-.52f;tilt=top?1.57f:.08f;invalidate();}
 void setTourListener(java.util.function.Consumer<String> listener){tourListener=listener;}
 void stop(){tourProgress=1;if(tour!=null){tour.removeAllListeners();tour.cancel();tour=null;}paused=false;tourListener.accept("Iniciar tour");}
 boolean toggleTour(){
  if(tour!=null&&tour.isRunning()){
   if(paused)tour.resume();else tour.pause();
   paused=!paused;tourListener.accept(paused?"Retomar":"Pausar");return !paused;
  }
  yaw=0;tilt=1.56f;focus=0;
  if(!ValueAnimator.areAnimatorsEnabled()){tilt=.55f;focus=known(origin)?1:0;invalidate();return false;}
  tour=ValueAnimator.ofFloat(0,1);tour.setDuration(15000);
  tour.addUpdateListener(value->{exportTourPose((float)value.getAnimatedValue());invalidate();});
  tour.addListener(new android.animation.AnimatorListenerAdapter(){
   @Override public void onAnimationEnd(android.animation.Animator animation){tour=null;tourListener.accept("Repetir tour");}
  });
  tourListener.accept("Pausar");tour.start();return true;
 }
 @Override protected void onDetachedFromWindow(){stop();super.onDetachedFromWindow();}
 @Override public boolean onTouchEvent(MotionEvent e){
  switch(e.getActionMasked()){
   case MotionEvent.ACTION_DOWN:getParent().requestDisallowInterceptTouchEvent(true);stop();lastX=e.getX();lastY=e.getY();return true;
   case MotionEvent.ACTION_MOVE:yaw+=(e.getX()-lastX)*.012f;tilt=Math.max(.06f,Math.min(1.56f,tilt+(e.getY()-lastY)*.009f));
    lastX=e.getX();lastY=e.getY();invalidate();return true;
   case MotionEvent.ACTION_UP:getParent().requestDisallowInterceptTouchEvent(false);performClick();return true;
   case MotionEvent.ACTION_CANCEL:getParent().requestDisallowInterceptTouchEvent(false);return true;
   default:return true;
  }
 }
 @Override public boolean performClick(){super.performClick();return true;}
 PhoneQuakeVolume exportCopy(){
  PhoneQuakeVolume copy=new PhoneQuakeVolume(getContext(),origin,Collections.emptyList());
  copy.half=half;copy.frame=frame;copy.rupture=rupture;copy.finite=finite;copy.terrain=terrain;
  copy.nearby.addAll(nearby);copy.allNearby.addAll(allNearby);copy.foundCount=foundCount;copy.vertical=vertical;copy.forShare=true;
  copy.layout(0,0,720,650);
  return copy;
 }
 void exportTourPose(float progress){
  tourProgress=Math.max(0,Math.min(1,progress));
  if(tourProgress>=1f){yaw=PERSPECTIVE_YAW;tilt=PERSPECTIVE_TILT;return;}
  float tiltPhase=smooth((tourProgress-.12f)/.24f);
  yaw=PERSPECTIVE_YAW*tiltPhase-.40f*(float)Math.sin(Math.PI*smooth((tourProgress-.62f)/.30f));
  tilt=1.56f+(PERSPECTIVE_TILT-1.56f)*tiltPhase;
 }
 private static float smooth(float v){v=Math.max(0,Math.min(1,v));return v*v*(3-2*v);}
 private float[] vertex(double east,double south,double depth,double scale,double bottom){
  double sin=Math.sin(yaw),cos=Math.cos(yaw);
  double x=east*cos-south*sin,y=east*sin+south*cos;
  float top=(float)(getHeight()*.51-bottom*vertical*Math.cos(tilt)*scale/2);
  return new float[]{getWidth()*.45f+(float)(x*scale),
   top+(float)((y*Math.sin(tilt)+depth*vertical*Math.cos(tilt))*scale)};
 }
 private Path polygon(float[]... points){
  Path p=new Path();p.moveTo(points[0][0],points[0][1]);
  for(int i=1;i<points.length;i++)p.lineTo(points[i][0],points[i][1]);p.close();return p;
 }
 private void face(Canvas canvas,int fill,float[]... points){
  Path path=polygon(points);paint.setColor(fill);paint.setStyle(Paint.Style.FILL);canvas.drawPath(path,paint);
  paint.setStyle(Paint.Style.STROKE);paint.setColor(0xff756b55);paint.setStrokeWidth(1);canvas.drawPath(path,paint);paint.setStyle(Paint.Style.FILL);
 }
 @Override protected void onDraw(Canvas canvas){super.onDraw(canvas);drawExport(canvas);}
 private float unit(){return Math.max(.65f,getWidth()/720f);}
 private void line(Canvas canvas,float[] a,float[] b,int color,float width){
  paint.setColor(color);paint.setStrokeWidth(width);canvas.drawLine(a[0],a[1],b[0],b[1],paint);
 }
 void drawExport(Canvas canvas){
  float w=getWidth(),h=getHeight(),u=unit();if(w<=0||h<=0)return;
  canvas.drawColor(0xff0b1821);
  paint.setShader(new RadialGradient(w*.45f,h*.45f,Math.max(w,h)*.7f,new int[]{0xff142b36,0xff0b1821},null,Shader.TileMode.CLAMP));
  canvas.drawRect(0,0,w,h,paint);paint.setShader(null);
  paint.setColor(0x283d6575);paint.setStrokeWidth(1);
  for(float x=18*u;x<w;x+=34*u)canvas.drawLine(x,45*u,x,h-65*u,paint);
  for(float y=48*u;y<h-55*u;y+=34*u)canvas.drawLine(12*u,y,w-12*u,y,paint);
  double faultDepth=Math.max(rupture.stream().flatMap(Collection::stream).mapToDouble(v->v[2]).max().orElse(0),finite==null?0:finite.maxDepth());
  double nearbyDepth=nearby.stream().mapToDouble(PhoneQuakeVolume::depth).max().orElse(0);
  double bottom=Math.max(3,Math.max(faultDepth,Math.max(depth(origin),nearbyDepth))*1.18);
  double span=2*half*(Math.abs(Math.cos(yaw))+Math.abs(Math.sin(yaw)));
  double scale=Math.min(w*.77/span,(h-105*u)/(span*Math.sin(tilt)+bottom*vertical*Math.cos(tilt)));
  float[][] top=new float[4][],base=new float[4][];int[] xs={-1,1,1,-1},ys={-1,-1,1,1};
  for(int i=0;i<4;i++){top[i]=vertex(xs[i]*half,ys[i]*half,0,scale,bottom);base[i]=vertex(xs[i]*half,ys[i]*half,bottom,scale,bottom);}
  // Contact shadow grounds the block before any face is drawn.
  paint.setColor(0x96000000);paint.setMaskFilter(new BlurMaskFilter(14*u,BlurMaskFilter.Blur.NORMAL));
  canvas.save();canvas.translate(0,16*u);canvas.drawPath(polygon(base),paint);canvas.restore();paint.setMaskFilter(null);
  Integer[] order={0,1,2,3};Arrays.sort(order,Comparator.comparingDouble(i->top[i][1]+top[(i+1)%4][1]));
  for(int i:order){
   int j=(i+1)%4;Path p=polygon(top[i],top[j],base[j],base[i]);
   // Light by face orientation: faces turned toward the light read brighter.
   double facing=Math.abs(Math.cos(yaw+i*Math.PI/2));
   int hi=blend(0xff183a4a,0xff34687a,facing),lo=blend(0xff040e16,0xff0a1e2a,facing);
   paint.setShader(new LinearGradient(0,Math.min(top[i][1],top[j][1]),0,Math.max(base[i][1],base[j][1])+1,
    new int[]{(hi&0xffffff)|0xaa000000,(lo&0xffffff)|0xe6000000},null,Shader.TileMode.CLAMP));
   canvas.drawPath(p,paint);paint.setShader(null);
   paint.setColor(0x887d9fa6);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(u);canvas.drawPath(p,paint);paint.setStyle(Paint.Style.FILL);
  }
  for(int k=1;k<=4;k++){
   double level=bottom*k/4;float[][] z=new float[4][];
   for(int i=0;i<4;i++)z[i]=vertex(xs[i]*half,ys[i]*half,level,scale,bottom);
   paint.setPathEffect(new DashPathEffect(new float[]{4*u,5*u},0));
   for(int i=0;i<4;i++)line(canvas,z[i],z[(i+1)%4],0x554f899d,u);
   paint.setPathEffect(null);
  }
  float topMinY=Math.min(Math.min(top[0][1],top[1][1]),Math.min(top[2][1],top[3][1]));
  float topMaxY=Math.max(Math.max(top[0][1],top[1][1]),Math.max(top[2][1],top[3][1]));
  paint.setShader(new LinearGradient(0,topMinY,0,topMaxY+1,new int[]{0xff4a7680,0xff22424c},null,Shader.TileMode.CLAMP));
  paint.setStyle(Paint.Style.FILL);canvas.drawPath(polygon(top),paint);paint.setShader(null);
  if(terrain!=null&&!terrain.isRecycled()){
   Matrix matrix=new Matrix();matrix.setPolyToPoly(new float[]{0,0,terrain.getWidth(),0,0,terrain.getHeight()},0,new float[]{top[0][0],top[0][1],top[1][0],top[1][1],top[3][0],top[3][1]},0,3);
   paint.setColor(Color.WHITE);canvas.drawBitmap(terrain,matrix,paint);
   paint.setColor(0x60203445);canvas.drawPath(polygon(top),paint);
  }
  // Fine geographic mesh and the golden thread on the surface edge.
  for(double f=-.75;f<1;f+=.25){
   line(canvas,vertex(f*half,-half,0,scale,bottom),vertex(f*half,half,0,scale,bottom),0x2e8cbec8,u);
   line(canvas,vertex(-half,f*half,0,scale,bottom),vertex(half,f*half,0,scale,bottom),0x2e8cbec8,u);
  }
  paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(u);paint.setColor(0xc8e6c897);
  canvas.drawPath(polygon(top),paint);paint.setStyle(Paint.Style.FILL);
  int right=0;for(int i=1;i<4;i++)if(top[i][0]>top[right][0])right=i;
  if(Math.cos(tilt)>.25){
   for(int i=0;i<=4;i++){
    double level=bottom*i/4;float[] tick=vertex(xs[right]*half,ys[right]*half,level,scale,bottom);
    line(canvas,tick,new float[]{tick[0]+9*u,tick[1]},0xff8ba7af,u);
    label(canvas,String.format(Locale.forLanguageTag("pt-BR"),bottom<12?"%.1f":"%.0f",level)+" km",tick[0]+12*u,tick[1]+4*u,0xffb9cdd5,13*u);
   }
  }
  float[] north=vertex(0,-half,0,scale,bottom);label(canvas,"N",north[0],north[1]-9*u,GOLD,16*u);
  double eventT=finite==null?-1:finite.eventTimeAt(tourProgress);
  if(finite!=null)drawFinite(canvas,scale,bottom,eventT);
  else for(List<double[]> ring:rupture){
   if(ring.size()<3)continue;
   float[][] p=ring.stream().map(v->vertex((frame.longitude(v[0])-origin.originLongitude)*kmPerLon,(origin.originLatitude-v[1])*kmPerLat,v[2],scale,bottom)).toArray(float[][]::new);
   face(canvas,0x79ffa34d,p);
   drawSurfaceProjection(canvas,Collections.singletonList(ring),scale,bottom);
  }
  List<Alert> chronological=new ArrayList<>(nearby);chronological.sort(Comparator.comparingLong(a->a.eventTime));
  int visible=tourProgress>=.68f?chronological.size():Math.min(chronological.size(),Math.round(chronological.size()*smooth((tourProgress-.37f)/.31f)));
  List<float[]> points=new ArrayList<>();List<Integer> counts=new ArrayList<>();
  float[] primary=eventPoint(origin,scale,bottom,depth(origin)*smooth((tourProgress-.26f)/.18f));
  for(int i=0;i<visible;i++){
   Alert a=chronological.get(i);float[] q=eventPoint(a,scale,bottom,depth(a));
   int color=a.eventTime<origin.eventTime?0xff89a9c1:0xff4ae3f5;
   drawEvent(canvas,a,q,scale,bottom,color,false);
   int group=-1;for(int j=0;j<points.size();j++)if(Math.hypot(q[0]-points.get(j)[0],q[1]-points.get(j)[1])<18*u){group=j;break;}
   if(group<0){points.add(q);counts.add(1);}else counts.set(group,counts.get(group)+1);
  }
  drawEvent(canvas,origin,primary,scale,bottom,GOLD,true);
  // Count collocated projections without moving the scientific coordinates.
  int hidden=0;for(int i=0;i<points.size();i++){
   float[] q=points.get(i);int n=counts.get(i);
   if(Math.hypot(q[0]-primary[0],q[1]-primary[1])<24*u){hidden+=n;continue;}
   if(n>1)badge(canvas,"×"+n,q[0]+7*u,q[1]-9*u,0xff7deafa);
  }
  if(hidden>0)badge(canvas,"+"+hidden,primary[0]+12*u,primary[1]-18*u,0xff7deafa);
  // Soft vignette over the stage, under every label.
  paint.setShader(new RadialGradient(w*.45f,h*.45f,Math.max(w,h)*.72f,new int[]{0x00000000,0x59000000},new float[]{.55f,1},Shader.TileMode.CLAMP));
  canvas.drawRect(0,0,w,h,paint);paint.setShader(null);
  if(finite!=null)drawSlipLegend(canvas,w,h);
  if(finite!=null&&finite.hasPropagation()&&eventT>=0)drawRuptureClock(canvas,eventT);
  paint.setColor(0xe20a1720);canvas.drawRoundRect(12*u,8*u,w-12*u,42*u,7*u,7*u,paint);
  label(canvas,"SEQUÊNCIA  /  "+visible+" DE "+foundCount+" PRÓXIMOS",22*u,30*u,0xffd6e7e9,16*u);
  label(canvas,"Z ×"+vertical,w-82*u,30*u,GOLD,15*u);
  String metric=PhoneActivity.magnitude(origin)+(known(origin)?String.format(Locale.forLanguageTag("pt-BR"),"  ·  %.1f km",origin.depth):"  ·  profundidade não informada");
  label(canvas,metric,18*u,h-40*u,GOLD,20*u);
  label(canvas,(terrain==null?"Grade geográfica":"Relevo: Esri")+"  ·  "+(finite!=null?"fonte finita USGS · visualização do modelo":hasRupture()?"ruptura USGS":"sem inferência geológica"),18*u,h-16*u,0xffa6c3d3,13*u);
 }
 private static int blend(int a,int b,double f){
  int r=(int)Math.round(((a>>16)&255)+(((b>>16)&255)-((a>>16)&255))*f);
  int g=(int)Math.round(((a>>8)&255)+(((b>>8)&255)-((a>>8)&255))*f);
  int bl=(int)Math.round((a&255)+((b&255)-(a&255))*f);
  return 0xff000000|r<<16|g<<8|bl;
 }
 private float[] patchPoint(double[] v,double scale,double bottom,double depth){
  return vertex((frame.longitude(v[0])-origin.originLongitude)*kmPerLon,(origin.originLatitude-v[1])*kmPerLat,depth,scale,bottom);
 }
 /** Dashed surface projection of the rupture outline (convex hull of its vertices). */
 private void drawSurfaceProjection(Canvas canvas,List<List<double[]>> rings,double scale,double bottom){
  float u=unit();List<double[]> points=new ArrayList<>();
  for(List<double[]> ring:rings)for(double[] v:ring)
   points.add(new double[]{(frame.longitude(v[0])-origin.originLongitude)*kmPerLon,(origin.originLatitude-v[1])*kmPerLat});
  if(points.size()<3)return;
  points.sort(Comparator.comparingDouble((double[] a)->a[0]).thenComparingDouble(a->a[1]));
  List<double[]> hull=new ArrayList<>();
  for(int pass=0;pass<2;pass++){
   int start=hull.size();
   for(double[] point:points){
    while(hull.size()>=start+2){
     double[] a=hull.get(hull.size()-2),b=hull.get(hull.size()-1);
     if((b[0]-a[0])*(point[1]-a[1])-(b[1]-a[1])*(point[0]-a[0])>0)break;
     hull.remove(hull.size()-1);
    }
    hull.add(point);
   }
   hull.remove(hull.size()-1);Collections.reverse(points);
  }
  if(hull.size()<3)return;
  Path path=new Path();
  for(int i=0;i<hull.size();i++){
   float[] q=vertex(hull.get(i)[0],hull.get(i)[1],0,scale,bottom);
   if(i==0)path.moveTo(q[0],q[1]);else path.lineTo(q[0],q[1]);
  }
  path.close();
  paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(u);paint.setColor(0x96ffd696);
  paint.setPathEffect(new DashPathEffect(new float[]{6*u,5*u},0));
  canvas.drawPath(path,paint);paint.setPathEffect(null);paint.setStyle(Paint.Style.FILL);
 }
 /**
  * Finite-fault patches coloured by published slip. During the tour the
  * plane starts as a ghost and each patch lights when its published onset
  * arrives, so unilateral/bilateral/up-dip/down-dip direction emerges from
  * the model itself; without onsets the completed plane is shown statically.
  */
 private void drawFinite(Canvas canvas,double scale,double bottom,double eventT){
  float u=unit();boolean propagating=finite.hasPropagation()&&tourProgress<1;
  List<List<double[]>> rings=new ArrayList<>();
  for(PhoneFiniteFault.Patch patch:finite.patches){
   rings.add(patch.ring);
   float[][] p=patch.ring.stream().map(v->patchPoint(v,scale,bottom,v[2])).toArray(float[][]::new);
   Path path=polygon(p);
   if(propagating&&eventT<0){
    paint.setColor(0x22607180);canvas.drawPath(path,paint);
    paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(u);paint.setColor(0x2effbe78);
    canvas.drawPath(path,paint);paint.setStyle(Paint.Style.FILL);
    continue;
   }
   double growth=propagating?PhoneFiniteFault.growth(patch,eventT):1;
   if(growth<=0){
    paint.setColor(0x28607180);canvas.drawPath(path,paint);
    paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(u);paint.setColor(0x34ffbe78);
    canvas.drawPath(path,paint);paint.setStyle(Paint.Style.FILL);
    continue;
   }
   int color=PhoneFiniteFault.slipColor(patch.slip,finite.maxSlip);
   int alpha=(int)Math.round((color>>>24)*growth);
   paint.setColor((color&0xffffff)|(alpha<<24));canvas.drawPath(path,paint);
   boolean front=propagating&&growth<1;
   paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(front?2*u:u);
   paint.setColor(front?0xfffff0d2:0x46ffbe78);canvas.drawPath(path,paint);paint.setStyle(Paint.Style.FILL);
  }
  drawSurfaceProjection(canvas,rings,scale,bottom);
 }
 private void drawSlipLegend(Canvas canvas,float w,float h){
  float u=unit(),x=w-196*u,y=h-52*u;
  label(canvas,"DESLIZAMENTO · USGS",x,y-8*u,0xffd6e7e9,11*u);
  for(int i=0;i<120;i++){
   paint.setColor(PhoneFiniteFault.slipColor(finite.maxSlip*i/119.0,finite.maxSlip)|0xff000000);
   canvas.drawRect(x+i*u,y,x+(i+1)*u,y+9*u,paint);
  }
  label(canvas,"0",x,y+24*u,0xffa6c3d3,11*u);
  String max=String.format(Locale.forLanguageTag("pt-BR"),"%.1f m",finite.maxSlip);
  paint.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));paint.setTextSize(11*u);paint.setColor(0xffa6c3d3);
  canvas.drawText(max,x+120*u-paint.measureText(max),y+24*u,paint);
 }
 private void drawRuptureClock(Canvas canvas,double eventT){
  float u=unit(),t=(float)Math.min(eventT,finite.duration);
  paint.setColor(0xe20a1720);canvas.drawRoundRect(12*u,50*u,372*u,108*u,8*u,8*u,paint);
  paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(u);paint.setColor(0x96e6c897);
  canvas.drawRoundRect(12*u,50*u,372*u,108*u,8*u,8*u,paint);paint.setStyle(Paint.Style.FILL);
  label(canvas,"COMO FOI A RUPTURA",24*u,74*u,GOLD,15*u);
  String clock=String.format(Locale.forLanguageTag("pt-BR"),"t = %.1f s",t);
  paint.setTypeface(Typeface.DEFAULT_BOLD);paint.setTextSize(26*u);paint.setColor(0xfff5f0e1);
  canvas.drawText(clock,360*u-paint.measureText(clock),80*u,paint);
  label(canvas,"visualização do modelo USGS",24*u,94*u,0xffbed2dc,12*u);
  paint.setColor(0xff465a64);canvas.drawRoundRect(24*u,100*u,360*u,104*u,2*u,2*u,paint);
  paint.setColor(0xffff963c);
  canvas.drawRoundRect(24*u,100*u,(24+336*t/(float)finite.duration)*u,104*u,2*u,2*u,paint);
 }
 private float[] eventPoint(Alert a,double scale,double bottom,double d){
  return vertex((frame.longitude(a.originLongitude)-origin.originLongitude)*kmPerLon,(origin.originLatitude-a.originLatitude)*kmPerLat,d,scale,bottom);
 }
 private void drawEvent(Canvas canvas,Alert a,float[] q,double scale,double bottom,int color,boolean primary){
  float u=unit();float[] top=eventPoint(a,scale,bottom,0);
  if(known(a)){
   paint.setPathEffect(new DashPathEffect(new float[]{4*u,3*u},0));
   line(canvas,top,q,primary?0xe8ffce77:0x665bd4e5,primary?2*u:u);paint.setPathEffect(null);
  }
  float r=(primary?10:Math.max(4.5f,Math.min(9f,4.5f+(float)(Double.isFinite(a.magnitude)?Math.max(0,a.magnitude):0))))*u;
  for(float[] layer:new float[][]{{2.6f,26},{1.9f,44},{1.45f,70}}){
   paint.setColor((color&0xffffff)|((int)layer[1]<<24));canvas.drawCircle(q[0],q[1],r*layer[0],paint);
  }
  paint.setShader(new RadialGradient(q[0]-r*.25f,q[1]-r*.25f,r*1.35f,new int[]{0xfff5ffff,color,0xff153d50},null,Shader.TileMode.CLAMP));
  canvas.drawCircle(q[0],q[1],r,paint);paint.setShader(null);
  paint.setColor(0xffe5f9f8);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(primary?1.8f*u:u);canvas.drawCircle(q[0],q[1],r,paint);paint.setStyle(Paint.Style.FILL);
 }
 private void badge(Canvas canvas,String value,float x,float y,int color){
  float u=unit();paint.setTypeface(Typeface.DEFAULT_BOLD);paint.setTextSize(13*u);float width=paint.measureText(value)+10*u;
  x=Math.max(3,Math.min(x,getWidth()-width-3));y=Math.max(45*u,y);
  paint.setColor(0xff091b24);canvas.drawRoundRect(x,y-15*u,x+width,y+4*u,5*u,5*u,paint);
  label(canvas,value,x+5*u,y,color,13*u);
 }
 private void label(Canvas canvas,String text,float x,float y,int color,float size){
  paint.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));paint.setTextSize(size);paint.setColor(color);
  canvas.drawText(text,Math.max(5,Math.min(x,getWidth()-paint.measureText(text)-6)),y,paint);
 }
}
