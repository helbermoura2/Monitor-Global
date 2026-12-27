package top.monitorglobal.tv;
import android.content.Context;import android.graphics.*;import java.util.*;import java.util.concurrent.*;import java.io.*;import org.json.*;
/** Satellite inset with immediate offline fallback and one bounded preparation worker.
 * Fase 3: promoted whole from the Argos TV app to this core (with
 * SatelliteImage, SatellitePlan, ShakeMapGrid and the maps/land.json +
 * maps/demo-vanuatu.json library assets), unchanged drawing; it is the
 * ArgosBannerMapHost behind ArgosBannerConfig.defaultMapHostFactory(). */
final class MapInset implements ArgosBannerMapHost {
 /** Shared TV map viewport: frame ends at the OLED lower-third's right edge.
  * M6+, Brasil, regional/replay and weather/infrared all use the same anchor.
  * Do not hardcode a left coordinate: 649 + 310 previously overshot the 925 right edge by 34.
  */
 static final float FRAME_WIDTH=BannerMapPlacement.FRAME_WIDTH, FRAME_HEIGHT=BannerMapPlacement.FRAME_HEIGHT;
 static final float MAP_TOP=24f, MAP_HEIGHT=180f;
 static float portraitWidth(float physicalHeight,float xScale){return BannerMapPlacement.portraitWidth(physicalHeight,xScale);}
 static int insetDp(Context c){return BannerMapPlacement.insetDp(c);}
 static int begin(Canvas c,float sx,float sy,float mapSpace,float bodyHeight,boolean below,float reveal,boolean full){
  return BannerMapPlacement.begin(c,sx,sy,mapSpace,bodyHeight,below,reveal,full);
 }
 static int begin(Canvas c,float sx,float sy,float mapSpace,float bodyHeight,boolean below,float reveal,boolean full,float rightEdge){
  return BannerMapPlacement.begin(c,sx,sy,mapSpace,bodyHeight,below,reveal,full,rightEdge);
 }
 static int begin(Canvas c,float sx,float sy,float mapSpace,float bodyHeight,boolean below,float reveal,boolean full,float rightEdge,float leftEdge){
  return BannerMapPlacement.begin(c,sx,sy,mapSpace,bodyHeight,below,reveal,full,rightEdge,leftEdge);
 }
 // Column frame (Helber 2026-12-19): header 23 + footer 46 anchored
 // to the frame, image area frameWidth-4 x frameHeight-70. The
 // historical 200x250 frame keeps its full-bleed 200x180 area, so
 // the Argos TV overlay stays pixel-identical.
 static float imageBoxWidth(float frameWidth,float frameHeight){
  return frameWidth==FRAME_WIDTH&&frameHeight==FRAME_HEIGHT
   ?FRAME_WIDTH:frameWidth-4f;
 }
 static float imageBoxHeight(float frameHeight){return frameHeight-70f;}
 static MapFrame portraitFrame(MapFrame f){return portraitFrame(f,FRAME_WIDTH,FRAME_HEIGHT);}
 static MapFrame portraitFrame(MapFrame f,float frameWidth,float frameHeight){
  double w=f.east-f.west,h=f.north-f.south,
   // Double division: float ratio (205f/282f) carries ~7e-9 error,
   // so the geography would miss the image-box aspect it must keep.
   ratio=(double)imageBoxWidth(frameWidth,frameHeight)/imageBoxHeight(frameHeight);
  double halfW=Math.max(w,h*ratio)/2,halfH=halfW/ratio;
  if(halfW>180||halfH>90||f.south< -90||f.north>90)return f;
  double x=(f.west+f.east)/2,y=Math.max(-90+halfH,Math.min(90-halfH,(f.south+f.north)/2));
  return new MapFrame(x-halfW,x+halfW,y-halfH,y+halfH);
 }
 static RectF mapArea(MapFrame f){return mapArea(f,FRAME_WIDTH,FRAME_HEIGHT);}
 static RectF mapArea(MapFrame f,float frameWidth,float frameHeight){
  float boxW=imageBoxWidth(frameWidth,frameHeight),boxH=imageBoxHeight(frameHeight);
  float boxLeft=(frameWidth-boxW)/2;
  if(f==null)return new RectF(boxLeft,MAP_TOP,boxLeft+boxW,MAP_TOP+boxH);
  double ratio=(f.east-f.west)/(f.north-f.south);float w=(float)Math.min(boxW,boxH*ratio),h=(float)Math.min(boxH,boxW/ratio);
  return new RectF(boxLeft+(boxW-w)/2,MAP_TOP+(boxH-h)/2,boxLeft+(boxW+w)/2,MAP_TOP+(boxH+h)/2);
 }
 static float mapX(MapFrame f,RectF area,double lon){return area.left+f.x(lon)*area.width()/310f;}
 static float mapY(MapFrame f,RectF area,double lat){return area.top+f.y(lat)*area.height()/150f;}
 static float slideY(boolean below,float slide){return below?4f-slide:slide;}
 private static float[][] land;
 private final android.os.Handler main=new android.os.Handler(android.os.Looper.getMainLooper()),retries=new android.os.Handler(android.os.Looper.getMainLooper());
 private final ExecutorService worker=Executors.newSingleThreadExecutor(),science=Executors.newSingleThreadExecutor();
 private final IdentityHashMap<Alert,Drawing> ready=new IdentityHashMap<>();
 private volatile boolean closed;
 private volatile float frameWidth=FRAME_WIDTH,frameHeight=FRAME_HEIGHT;
 @Override public void setFrameSize(float width,float height){
  if(!(width>0)||!(height>0)||!Float.isFinite(width)||!Float.isFinite(height))return;
  frameWidth=width;frameHeight=height;
  clip.reset();clip.addRoundRect(0,0,width,height,5,5,Path.Direction.CW);
 }private final SatelliteImage satellite=new SatelliteImage();private final ShakeMapGrid.Client shakeMap=new ShakeMapGrid.Client();
 private final Context context;private final Runnable invalidate;
 private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);private final Path clip=new Path();
 private static final class Stroke {Path path;int color;Stroke(Path p,int c){path=p;color=c;}}
 private static final int PAINT_STEPS=48,RASTER_WIDTH=200,RASTER_HEIGHT=180;
 private static final String[] MMI_LABELS={"I","II","III","IV","V","VI","VII","VIII","IX","X","XI","XII"};
 private static final class Drawing {MapFrame frame;RectF area;Bitmap image;Path land;Bitmap shaking;Path[] reveal;boolean official;int strongest=-1;List<Stroke> shores=new ArrayList<>();Float x,y;boolean partial,cropped,tsunami,located;String heading,note;}
 MapInset(Context context,Runnable invalidate){this.context=context.getApplicationContext();this.invalidate=invalidate;clip.addRoundRect(0,0,FRAME_WIDTH,FRAME_HEIGHT,5,5,Path.Direction.CW);}
 private void submit(Runnable task){if(closed)return;try{worker.execute(task);}catch(RejectedExecutionException closedDuringSubmit){if(!closed)throw closedDuringSubmit;}}
 void prepare(Alert a){prepare(a,true);}
 @Override public void prepare(Alert a,boolean intensity){submit(()->{
  Drawing drawing;try{drawing=build(a,null,intensity);}catch(Exception e){drawing=new Drawing();drawing.tsunami=a.kind.equals("tsunami");drawing.partial=true;}
  drawing.heading=a.kind.equals("weather")?"MAPA · LIBERDADE / SP":a.kind.equals("tsunami")?NewsBannerView.tsunamiLabel(a.state).split(" · ")[0]:a.compact?"EPICENTRO · SISMO REGIONAL":"LOCAL DO EPICENTRO";
  drawing.note=!drawing.located?"Localização indisponível":a.kind.equals("weather")?"Local de referência · sem dados de radar":drawing.tsunami?(drawing.cropped?"Costas citadas além do enquadramento · consulte o boletim":drawing.partial?"Referência parcial · consulte o boletim":"Costas citadas · não representa inundação"):"Referência geográfica · Natural Earth";
  Drawing value=drawing;main.post(()->{
   if(closed){recycle(value.shaking);return;}
   install(a,value);
   if(value.frame!=null)loadBasemap(a,value);
   if(intensity&&SeismicInsetModel.valid(a)&&!ShakeMapGrid.eventId(a).isEmpty())requestOfficial(a,0);
  });
 });}
 private void install(Alert a,Drawing value){
  Drawing old=ready.put(a,value);
  if(old!=null&&old!=value){recycle(old.shaking);recycle(old.image);}
  invalidate.run();
 }
 private static void recycle(Bitmap bitmap){if(bitmap!=null&&!bitmap.isRecycled())bitmap.recycle();}
 private void loadBasemap(Alert a,Drawing value){submit(()->{
  Bitmap image=satellite.load(value.frame,frameWidth,frameHeight);if(image==null)return;
  main.post(()->{if(closed||ready.get(a)!=value){recycle(image);return;}
   recycle(value.image);value.image=image;
   value.note=a.kind.equals("weather")?"Mapa Esri · relevo e referências":value.tsunami?(value.cropped?"Costas além do enquadramento · consulte o boletim · Esri":value.partial?"Costas: referência parcial · Esri":"Costas citadas · não indica inundação · Esri"):"Mapa Esri · relevo e referências";invalidate.run();
  });
 });}
 private void requestOfficial(Alert a,int attempt){
  if(closed||!ready.containsKey(a))return;
  try{science.execute(()->{
   ShakeMapGrid grid=shakeMap.load(a);Drawing result=null;
   if(grid!=null&&!closed)try{result=build(a,grid,true);}catch(Exception ignored){}
   Drawing value=result;
   main.post(()->{
    if(closed||!ready.containsKey(a)){if(value!=null)recycle(value.shaking);return;}
    if(value!=null&&value.shaking!=null){
     Drawing previous=ready.get(a);value.heading=previous.heading;value.note=previous.note;
     install(a,value);loadBasemap(a,value);
    }else{
     if(value!=null)recycle(value.shaking);
     if(attempt==0)retries.postDelayed(()->requestOfficial(a,1),12000);
    }
   });
  });}catch(RejectedExecutionException ignored){}
 }
 static synchronized float[][] land(Context context) throws Exception {
  if(land!=null)return land;
  ByteArrayOutputStream bytes=new ByteArrayOutputStream();try(InputStream in=context.getAssets().open("maps/land.json")){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(Thread.currentThread().isInterrupted())throw new InterruptedException();bytes.write(b,0,n);}}
  JSONArray rings=new JSONArray(bytes.toString("UTF-8"));float[][] out=new float[rings.length()][];
  for(int i=0;i<out.length;i++){JSONArray pts=rings.getJSONArray(i);out[i]=new float[pts.length()*2];for(int j=0;j<pts.length();j++){out[i][j*2]=(float)pts.getJSONArray(j).getDouble(0);out[i][j*2+1]=(float)pts.getJSONArray(j).getDouble(1);}}
  land=out;return out;
 }
 private Drawing build(Alert a,ShakeMapGrid grid,boolean intensity) throws Exception {
  Drawing d=new Drawing();d.tsunami=a.kind.equals("tsunami");MapFrame f=null;JSONObject map=null;
  if(d.tsunami&&!a.mapJson.isEmpty())map=new JSONObject(a.mapJson);
  else if(d.tsunami&&a.id.startsWith("demo-")){
   try(InputStream in=context.getAssets().open("maps/demo-vanuatu.json")){ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1)bytes.write(b,0,n);map=new JSONObject(bytes.toString("UTF-8"));}
   String color=a.state.equals("ended")?"#94a3b8":a.state.equals("noThreat")?"#70c9b5":"#fb7148";JSONArray lines=map.getJSONArray("lines");for(int i=0;i<lines.length();i++)lines.getJSONObject(i).put("color",color);
  }
  if(map!=null){JSONObject b=map.getJSONObject("frame");f=new MapFrame(b.getDouble("minLon"),b.getDouble("maxLon"),b.getDouble("minLat"),b.getDouble("maxLat"));d.partial=map.optBoolean("partial");d.cropped=map.optBoolean("cropped");}
  if(f==null&&MapFrame.located(a.originLongitude,a.originLatitude))f=MapFrame.epicenter(a.originLongitude,a.originLatitude);
  if(f==null||!f.valid()){d.partial=true;return d;}d.located=true;
  if(SeismicInsetModel.valid(a)){
   double reach=SeismicInsetModel.extent(a.magnitude,a.depth,1);
   double halfLat=Math.max(.08,reach/111.2*1.2),halfLon=Math.max(.08,halfLat/Math.max(.2,Math.cos(Math.toRadians(a.originLatitude))));
   if(grid!=null){
    double center=grid.longitude(a.originLongitude);
    halfLat=Math.max(.08,Math.max(a.originLatitude-grid.south,grid.north-a.originLatitude)*1.1);
    halfLon=Math.max(.08,Math.max(center-grid.west,grid.east-center)*1.1);
   }
   if(halfLat<85&&halfLon<175&&Math.abs(a.originLatitude)+halfLat<90)f=new MapFrame(a.originLongitude-halfLon,a.originLongitude+halfLon,a.originLatitude-halfLat,a.originLatitude+halfLat);
  }
  float fw=frameWidth,fh=frameHeight;
  f=portraitFrame(f,fw,fh);d.frame=f;d.area=mapArea(f,fw,fh);
  d.land=new Path();d.land.setFillType(Path.FillType.EVEN_ODD);
  for(float[] ring:land(context)){
   if(Thread.currentThread().isInterrupted())throw new InterruptedException();
   float minX=Float.MAX_VALUE,maxX=-Float.MAX_VALUE,minY=Float.MAX_VALUE,maxY=-Float.MAX_VALUE;Path p=new Path();float previous=0;boolean split=false;
   for(int j=0;j<ring.length;j+=2){float x=mapX(f,d.area,ring[j]),y=mapY(f,d.area,ring[j+1]);minX=Math.min(minX,x);maxX=Math.max(maxX,x);minY=Math.min(minY,y);maxY=Math.max(maxY,y);if(j==0)p.moveTo(x,y);else if(Math.abs(x-previous)>d.area.width()*180/(f.east-f.west)){p.moveTo(x,y);split=true;}else p.lineTo(x,y);previous=x;}
   if(!split)p.close();if(maxX>=d.area.left&&minX<=d.area.right&&maxY>=d.area.top&&minY<=d.area.bottom)d.land.addPath(p);
  }
  if(MapFrame.located(a.originLongitude,a.originLatitude)){d.x=mapX(f,d.area,a.originLongitude);d.y=mapY(f,d.area,a.originLatitude);}
  if(map!=null){JSONArray lines=map.optJSONArray("lines");if(lines!=null)for(int i=0;i<Math.min(80,lines.length());i++){JSONObject line=lines.getJSONObject(i);JSONArray pts=line.getJSONArray("points");Path path=new Path();float prev=0;
   for(int j=0;j<Math.min(500,pts.length());j++){JSONArray xy=pts.getJSONArray(j);float x=mapX(f,d.area,xy.getDouble(0)),y=mapY(f,d.area,xy.getDouble(1));if(j==0||Math.abs(x-prev)>d.area.width()*180/(f.east-f.west))path.moveTo(x,y);else path.lineTo(x,y);prev=x;}
   d.shores.add(new Stroke(path,Color.parseColor(line.getString("color"))));
  }}
  if(d.tsunami&&d.shores.isEmpty())d.partial=true;
  if(intensity&&SeismicInsetModel.valid(a))prepareShaking(d,a,grid,fw,fh);
  return d;
 }
 private static void prepareShaking(Drawing d,Alert a,ShakeMapGrid grid,
                                     float frameWidth,float frameHeight){
  // Historical frame: the exact 200x180 raster of always. Column
  // frame: raster at the real image-area size, no anisotropic
  // stretch when the bitmap lands on the taller area.
  boolean historical=frameWidth==FRAME_WIDTH&&frameHeight==FRAME_HEIGHT;
  int rasterWidth=historical?RASTER_WIDTH:Math.max(1,Math.round(d.area.width()));
  int rasterHeight=historical?RASTER_HEIGHT:Math.max(1,Math.round(d.area.height()));
  int[] pixels=new int[rasterWidth*rasterHeight];double reach=0;
  for(int y=0;y<rasterHeight;y++){
   if(Thread.currentThread().isInterrupted())return;
   double lat=d.frame.north-(y+.5)/rasterHeight*(d.frame.north-d.frame.south);
   for(int x=0;x<rasterWidth;x++){
    double lon=d.frame.west+(x+.5)/rasterWidth*(d.frame.east-d.frame.west);
    double km=ShakeMapGrid.distance(a.originLatitude,a.originLongitude,lat,lon);
    double mmi=grid==null?SeismicInsetModel.estimatedMmi(a.magnitude,a.depth,km):grid.sample(lon,lat);
    int color=SeismicInsetModel.mmiColor(mmi);if(grid!=null&&color!=0)color=officialInk(color,grid,lon,lat);pixels[y*rasterWidth+x]=color;
    if((color>>>24)!=0){reach=Math.max(reach,km);d.strongest=Math.max(d.strongest,(int)Math.ceil(mmi)-1);}
   }
  }
  if(d.strongest<0)return;
  d.shaking=Bitmap.createBitmap(pixels,rasterWidth,rasterHeight,Bitmap.Config.ARGB_8888);d.official=grid!=null;
  if(Math.abs(a.originLatitude)+reach/111.2>=89.9)return;
  d.reveal=new Path[PAINT_STEPS+1];
  for(int step=1;step<PAINT_STEPS;step++){Path p=new Path();if(ring(p,d,a,reach*step/PAINT_STEPS))d.reveal[step]=p;}
 }
 static int officialInk(int color,ShakeMapGrid grid,double lon,double lat){
  // Feather the coverage boundary only: never extrapolate MMI beyond the supplied grid.
  double x=(grid.longitude(lon)-grid.west)/(grid.east-grid.west),y=(lat-grid.south)/(grid.north-grid.south);
  double edge=Math.min(Math.min(x,1-x),Math.min(y,1-y));double t=Math.max(0,Math.min(1,edge/.20));t=t*t*(3-2*t);
  double mmi=grid.sample(lon,lat);
  if(!Double.isFinite(mmi))return 0;
  // Keep weak shaking faint; stronger observed values dominate the ink.
  // No artificial epicentral contours and no extrapolation across missing cells.
  double strength=Math.max(0,Math.min(1,(mmi-2.5)/2.5));strength=strength*strength*(3-2*strength);
  return (color&0x00ffffff)|((int)Math.round((color>>>24)*(.12+.78*strength)*t)<<24);
 }
 private static boolean ring(Path p,Drawing d,Alert a,double radius){
  float prev=0;
  for(int i=0;i<=96;i++){
   double[] point=SeismicInsetModel.destination(a.originLatitude,a.originLongitude,radius,i*2*Math.PI/96);
   float x=mapX(d.frame,d.area,point[0]),y=mapY(d.frame,d.area,point[1]);
   if(i==0)p.moveTo(x,y);else{if(Math.abs(x-prev)>d.area.width()*180/(d.frame.east-d.frame.west))return false;p.lineTo(x,y);}prev=x;
  }p.close();return true;
 }
 @Override public boolean hasShaking(Alert a){Drawing d=ready.get(a);return d!=null&&d.shaking!=null;}
 @Override public void draw(Canvas c,Alert a,Typeface font,int accent){draw(c,a,font,accent,1f,-1f);}
 void draw(Canvas c,Alert a,Typeface font,int accent,float markerProgress){draw(c,a,font,accent,markerProgress,-1f);}
 @Override public void draw(Canvas c,Alert a,Typeface font,int accent,float markerProgress,float shakingProgress){draw(c,a,font,accent,markerProgress,shakingProgress,"");}
 @Override public void draw(Canvas c,Alert a,Typeface font,int accent,float markerProgress,float shakingProgress,String mode){
  draw(c,a,font,accent,markerProgress,shakingProgress,mode,-1L,MOTION_OFF);
 }
 private static TvEffectsController.EffectsMode motionMode(int motion){
  return motion==MOTION_FULL?TvEffectsController.EffectsMode.FULL
   :motion==MOTION_SOFT?TvEffectsController.EffectsMode.SOFT
   :TvEffectsController.EffectsMode.OFF;
 }
 /**
  * Mapa sismico vivo enquanto na tela: aneis do epicentro
  * pulsando continuamente, faixas MMI respirando com brilho
  * viajando sobre o bitmap real (estimado ou ShakeMap, sem
  * inventar isolinha), costas do tsunami pulsando no hue do
  * boletim e legenda MMI acendendo em sequencia. FULL repete,
  * SOFT faz um gesto, OFF/reduced motion fica parado no
  * estado final legivel. elapsed<0 = desenho estatico antigo.
  */
 @Override public void draw(Canvas c,Alert a,Typeface font,int accent,float markerProgress,float shakingProgress,String mode,long elapsedMs,int motion){
  float fw=frameWidth,fh=frameHeight,footerTop=fh-46f,textWidth=fw-16f;
  c.save();c.clipPath(clip);paint.setStyle(Paint.Style.FILL);paint.setColor(Color.BLACK);c.drawRect(0,0,fw,fh,paint);
  Drawing d=ready.get(a);RectF area=d==null||d.area==null?mapArea(null,fw,fh):d.area;
  int map=c.save();c.clipRect(area);paint.setColor(0xff091f2c);c.drawRect(area,paint);
  if(shakingProgress>=0&&d!=null&&d.shaking!=null&&d.x!=null&&d.y!=null){float zoom=SeismicInsetModel.zoom(shakingProgress);c.scale(zoom,zoom,d.x,d.y);}
  if(d!=null&&d.land!=null){paint.setColor(0xff234653);c.drawPath(d.land,paint);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(.65f);paint.setColor(0xff456776);c.drawPath(d.land,paint);}
  if(d!=null&&d.image!=null){paint.setColor(Color.WHITE);paint.setAlpha(255);paint.setFilterBitmap(true);c.drawBitmap(d.image,null,area,paint);if(d.official&&shakingProgress>=0){paint.setColor(0x55000000);c.drawRect(area,paint);paint.setColor(Color.WHITE);}}
  if(d!=null&&d.image!=null&&d.land!=null){paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1.1f);paint.setColor(0xd9e8f2f7);c.drawPath(d.land,paint);paint.setStyle(Paint.Style.FILL);}
  if(d!=null){
   if(shakingProgress>0&&d.shaking!=null&&d.land!=null){
    int stage=Math.max(0,Math.min(PAINT_STEPS,Math.round(shakingProgress*PAINT_STEPS)));
    int saved=c.save();c.clipPath(d.land);paint.setStyle(Paint.Style.FILL);paint.setColor(Color.WHITE);paint.setFilterBitmap(true);
    if(stage==PAINT_STEPS)c.drawBitmap(d.shaking,null,area,paint);
    else if(stage>0&&d.reveal!=null&&d.reveal[stage]!=null){c.clipPath(d.reveal[stage]);c.drawBitmap(d.shaking,null,area,paint);}
    else if(stage>0){paint.setAlpha(Math.round(255*shakingProgress));c.drawBitmap(d.shaking,null,area,paint);paint.setAlpha(255);}
    c.restoreToCount(saved);
    // Faixas MMI vivas: o mesmo bitmap real respirando por
    // cima (alpha em rampa lenta) + brilho dourado viajando
    // sobre a area. Nenhuma isolinha nova e inventada.
    if(elapsedMs>=0&&motion!=MOTION_OFF){
     float breath=TarjaViva.breathPulse(elapsedMs,0,3200L,motionMode(motion));
     if(breath>0){
      int live=c.save();c.clipPath(d.land);
      if(stage<PAINT_STEPS&&d.reveal!=null&&stage>0&&d.reveal[stage]!=null)
       c.clipPath(d.reveal[stage]);
      paint.setStyle(Paint.Style.FILL);paint.setColor(Color.WHITE);
      paint.setFilterBitmap(true);
      paint.setAlpha(Math.round(28+52*breath));
      c.drawBitmap(d.shaking,null,area,paint);paint.setAlpha(255);
      c.restoreToCount(live);
     }
    }
   }
   for(Stroke s:d.shores){drawNeonCoast(c,s);}
   // Costas do tsunami pulsando no hue do boletim, sem mudar
   // o traco nem sugerir inundacao.
   if(elapsedMs>=0&&motion!=MOTION_OFF&&!d.shores.isEmpty()){
    float pulse=TarjaViva.breathPulse(elapsedMs,0,3200L,motionMode(motion));
    if(pulse>0)for(Stroke s:d.shores)drawNeonCoast(c,s,.25f+.5f*pulse);
   }
   paint.setStyle(Paint.Style.FILL);
   if(d.x!=null&&d.y!=null){
    if(markerProgress<1f&&!"earthquake".equals(a.kind)){
     paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1.5f);
     paint.setColor(Color.argb(Math.round(150*(1-markerProgress)),255,112,134));
     c.drawCircle(d.x,d.y,6+12*markerProgress,paint);
     paint.setStyle(Paint.Style.FILL);
    }
    // Aneis do epicentro pulsando continuamente (gesto visual
    // em volta do ponto, nao raio de alcance medido): tres
    // ondas defasadas, alpha apagando na borda, sem strobe.
    if(elapsedMs>=0&&motion!=MOTION_OFF&&"earthquake".equals(a.kind)){
     for(int i=0;i<3;i++){
      float phase=TarjaViva.loopPhase(elapsedMs-i*800L,0,2400L,
       motionMode(motion));
      if(phase<0)continue;
      paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1.6f);
      paint.setColor(Color.argb(Math.round(175*(1f-phase)),255,112,134));
      c.drawCircle(d.x,d.y,6f+26f*phase,paint);
     }
     paint.setStyle(Paint.Style.FILL);paint.setAlpha(255);
    }
    float halo=elapsedMs>=0
     ?TarjaViva.breathPulse(elapsedMs,0,2000L,motionMode(motion)):0f;
    paint.setColor(Color.WHITE);c.drawCircle(d.x,d.y,4.5f+.7f*halo,paint);paint.setColor(a.kind.equals("weather")?0xff38bdf8:0xffef5350);c.drawCircle(d.x,d.y,3f+.5f*halo,paint);paint.setColor(Color.WHITE);c.drawCircle(d.x,d.y,1.2f,paint);}
  }
  c.restoreToCount(map);
  paint.setStyle(Paint.Style.FILL);paint.setColor(Color.BLACK);c.drawRect(0,0,fw,23,paint);c.drawRect(0,footerTop,fw,fh,paint);
  paint.setColor(OledNewsChrome.RED_DARK);c.drawRect(0,0,4,23,paint);c.drawRect(0,22,fw,23,paint);
  // Fundo limpo atras dos textos/legenda do mapa.
  boolean intensity=shakingProgress>=0&&d!=null&&d.shaking!=null;
  fit(c,intensity?(d.official?(mode.isEmpty()?"USGS SHAKEMAP · MMI":mode+" · SHAKEMAP"):(mode.isEmpty()?"INTENSIDADE EST. · MMI":mode+" · MMI EST.")):d==null?"MAPA REGIONAL":d.heading,8,16,13,font,Color.WHITE,textWidth);
  String note=d==null?"Preparando mapa…":d.note;
  if(intensity){
   int n=Math.max(2,Math.min(12,d.strongest+1));float w=textWidth/(n-1);
   for(int i=1;i<n;i++){
    paint.setStyle(Paint.Style.FILL);
    paint.setColor(SeismicInsetModel.mmiColor(i+1)|0xff000000);
    c.drawRect(8+(i-1)*w,footerTop+6,8+i*w-1,footerTop+12,paint);
    // Legenda viva: cada faixa acende em sequencia, rotulo
    // sempre legivel.
    if(elapsedMs>=0&&motion!=MOTION_OFF){
     float pulse=TarjaViva.breathPulse(elapsedMs-(i-1)*220L,0,2600L,
      motionMode(motion));
     if(pulse>0){
      paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1f);
      paint.setColor(Color.argb(Math.round(200*pulse),255,255,255));
      c.drawRect(8+(i-1)*w,footerTop+6,8+i*w-1,footerTop+12,paint);
      paint.setStyle(Paint.Style.FILL);
     }
    }
    fit(c,MMI_LABELS[i],8+(i-1)*w,footerTop+22,8,font,Color.WHITE,w);
   }
   fit(c,a.displayTitle(),8,footerTop+34,10,font,0xffd3d7da,textWidth);
   fit(c,(d.official?"USGS · MMI oficial":"Modelo Gen2 · estimativa")+(d.image!=null?" · Esri":""),8,footerTop+43,8,font,0xffd3d7da,textWidth);
  }else fit(c,note,8,footerTop+28,10,font,0xffd3d7da,textWidth);
  c.restore();paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1);paint.setColor(0xff45484d);c.drawRoundRect(0,0,fw,fh,5,5,paint);paint.setStyle(Paint.Style.FILL);
 }
 /**
  * Cabecalho/nota do inset: encolhe a fonte ANTES de elipsar
  * (era "BOLETIM INFORMATIVO DE T..." cortado na foto Curilas;
  * encolhendo 13 -> 9,5 o cabecalho inteiro cabe nos 184).
  * Reticencias so como ultimo recurso, sempre avisadas.
  */
 private void fit(Canvas c,String text,float x,float y,float size,Typeface font,int color,float width){
  paint.setTypeface(font);paint.setColor(color);
  float floor=Math.max(8f,size-3.5f);
  float chosen=HeadlineFit.fitSize(text,size,floor,width,(value,at)->{
   paint.setTextSize(at);return paint.measureText(value);
  });
  paint.setTextSize(chosen);
  String shown=HeadlineFit.ellipsize(text,chosen,width,(value,at)->{
   paint.setTextSize(at);return paint.measureText(value);
  });
  paint.setTextSize(chosen);
  c.drawText(shown,x,y,paint);
 }
 // Layered strokes preserve the bulletin hue without blur bitmaps.
 private void drawNeonCoast(Canvas c,Stroke s){drawNeonCoast(c,s,1f);}
 private void drawNeonCoast(Canvas c,Stroke s,float alphaScale){
  paint.setStyle(Paint.Style.STROKE);paint.setStrokeJoin(Paint.Join.ROUND);paint.setStrokeCap(Paint.Cap.ROUND);paint.setColor(s.color);
  paint.setStrokeWidth(8);paint.setAlpha(Math.round(22*alphaScale));c.drawPath(s.path,paint);
  paint.setStrokeWidth(5.5f);paint.setAlpha(Math.round(48*alphaScale));c.drawPath(s.path,paint);
  paint.setStrokeWidth(3.4f);paint.setAlpha(Math.round(105*alphaScale));c.drawPath(s.path,paint);
  paint.setStrokeWidth(1.8f);paint.setAlpha(Math.round(255*alphaScale));c.drawPath(s.path,paint);
  int core=Color.rgb((Color.red(s.color)*2+255)/3,(Color.green(s.color)*2+255)/3,(Color.blue(s.color)*2+255)/3);
  paint.setColor(core);paint.setStrokeWidth(.65f);
  paint.setAlpha(Math.round(255*alphaScale));c.drawPath(s.path,paint);
  paint.setAlpha(255);paint.setStrokeCap(Paint.Cap.BUTT);paint.setStrokeJoin(Paint.Join.MITER);
 }
 @Override public void close(){if(closed)return;closed=true;retries.removeCallbacksAndMessages(null);shakeMap.close();satellite.close();worker.shutdownNow();science.shutdownNow();for(Drawing d:ready.values()){recycle(d.shaking);recycle(d.image);}ready.clear();}
}
