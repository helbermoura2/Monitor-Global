package top.monitorglobal.tv;
import android.content.Context;import android.graphics.*;import android.os.Looper;import java.io.*;import java.net.*;import java.lang.reflect.*;import java.util.*;import java.util.concurrent.*;import java.util.concurrent.atomic.*;import org.junit.*;import static org.junit.Assert.*;import org.junit.runner.RunWith;import org.robolectric.*;import org.robolectric.annotation.*;
/** Actual Android Canvas/Bitmap code on host Skia; not a physical TV memory measurement. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=35) @GraphicsMode(GraphicsMode.Mode.NATIVE)
public class MapResourcesTest {
 private Context context;private static byte[] tile;private static final AtomicInteger calls=new AtomicInteger(),open=new AtomicInteger();private static final AtomicBoolean fail=new AtomicBoolean(),stall=new AtomicBoolean();
 @BeforeClass public static void network() throws Exception {

  URL.setURLStreamHandlerFactory(protocol->protocol.equals("https")?new URLStreamHandler(){protected URLConnection openConnection(URL u){return new HttpURLConnection(u){boolean disconnected;{calls.incrementAndGet();open.incrementAndGet();}public void disconnect(){if(!disconnected){disconnected=true;open.decrementAndGet();}}public boolean usingProxy(){return false;}public void connect(){}public int getResponseCode(){return fail.get()?503:200;}public long getContentLengthLong(){return tile.length;}public InputStream getInputStream(){return new ByteArrayInputStream(tile){public synchronized int read(byte[] b,int off,int len){while(stall.get()&&!disconnected&&!Thread.currentThread().isInterrupted()){try{Thread.sleep(5);}catch(InterruptedException e){Thread.currentThread().interrupt();}}return disconnected?-1:super.read(b,off,len);}};}};}}:null);
 }
 @Before public void setup(){context=RuntimeEnvironment.getApplication();if(tile==null){Bitmap b=Bitmap.createBitmap(256,256,Bitmap.Config.ARGB_8888);b.eraseColor(0xff15384b);ByteArrayOutputStream out=new ByteArrayOutputStream();b.compress(Bitmap.CompressFormat.PNG,100,out);tile=out.toByteArray();b.recycle();}Prefs.get(context).edit().clear().commit();}
 private static Object value(Object target,String name) throws Exception {Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(target);}
 private static void await(java.util.function.BooleanSupplier done) throws Exception {long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(10);while(!done.getAsBoolean()&&System.nanoTime()<end){Shadows.shadowOf(Looper.getMainLooper()).idle();Thread.sleep(5);}assertTrue("worker/callback did not finish",done.getAsBoolean());}
 @SuppressWarnings("unchecked") private static Map<Alert,Object> ready(MapInset inset) throws Exception {return (Map<Alert,Object>)value(inset,"ready");}
 private Alert quake(long now){return DemoAlerts.create("quake",now).get(0);}
 @Test public void partialTodayCannotOverwriteSavedCompletedReplay() throws Exception {
  long now=java.time.Instant.parse("2026-10-27T05:27:00Z").toEpochMilli();FeedClient.Snapshot yesterday=new FeedClient.Snapshot();yesterday.day="2026-10-26";yesterday.complete=true;yesterday.quakeOk=true;yesterday.asOf=now;yesterday.alerts.add(quake(now));Prefs.rememberSummary(context,yesterday);
  FeedClient.Snapshot today=new FeedClient.Snapshot();today.day="2026-10-27";today.quakeOk=true;today.asOf=now;today.alerts.add(quake(now));Prefs.rememberSummary(context,today);
  assertEquals("2026-10-27",Prefs.lastSummary(context).day);assertTrue(SummaryRecord.completedFor(Prefs.lastCompletedSummary(context),now));
  Prefs.get(context).edit().remove("lastCompletedSummary").commit();assertNull(Prefs.lastCompletedSummary(context));
  Prefs.rememberSummary(context,yesterday);Prefs.get(context).edit().remove("lastCompletedSummary").commit();assertTrue(SummaryRecord.completedFor(Prefs.lastCompletedSummary(context),now));
 }
 @Test public void closingBetweenPreparationAndDownloadMustNotThrow() throws Exception {
  MapInset inset=new MapInset(context,()->{});((ExecutorService)value(inset,"worker")).shutdownNow();
  ExecutorService closing=new AbstractExecutorService(){int stages;boolean stopped;public void execute(Runnable r){if(++stages==2){inset.close();throw new RejectedExecutionException("closed between check and submit");}r.run();}public void shutdown(){stopped=true;}public List<Runnable> shutdownNow(){stopped=true;return List.of();}public boolean isShutdown(){return stopped;}public boolean isTerminated(){return stopped;}public boolean awaitTermination(long n,TimeUnit u){return stopped;}};
  Field field=MapInset.class.getDeclaredField("worker");field.setAccessible(true);field.set(inset,closing);
  try{inset.prepare(quake(1800000000000L));Shadows.shadowOf(Looper.getMainLooper()).idle();assertTrue(ready(inset).isEmpty());}finally{inset.close();}
 }
 @Test public void warningNoThreatAndEndingHaveTheirOwnCoastDrawing() throws Exception {
  org.json.JSONObject fixture;try(InputStream in=getClass().getResourceAsStream("/tsunami-lifecycle.json")){assertNotNull(in);fixture=new org.json.JSONObject(new String(in.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));}
  Map<String,Alert> examples=new LinkedHashMap<>();org.json.JSONArray stages=fixture.getJSONArray("stages");
  for(int i=0;i<stages.length();i++){org.json.JSONArray rows=stages.getJSONObject(i).getJSONObject("snapshot").getJSONArray("alerts");for(int j=0;j<rows.length();j++){Alert a=AlertCodec.read(rows.getJSONObject(j));if(a.kind.equals("tsunami")&&!a.mapJson.isEmpty()&&List.of("warning","noThreat","ended").contains(a.state)&&new org.json.JSONObject(a.mapJson).getJSONArray("lines").length()>0)examples.putIfAbsent(a.state,a);}}
  assertEquals(3,examples.size());MapInset inset=new MapInset(context,()->{});Map<Alert,Object> ready=ready(inset);
  try{for(Alert a:examples.values())inset.prepare(a);await(()->ready.size()==3);
   for(Map.Entry<String,Alert> entry:examples.entrySet()){List<?> shores=(List<?>)value(ready.get(entry.getValue()),"shores");assertFalse(shores.isEmpty());int expected=Color.parseColor(entry.getKey().equals("warning")?"#dc2626":entry.getKey().equals("noThreat")?"#70c9b5":"#94a3b8");for(Object stroke:shores)assertEquals(expected,((Integer)value(stroke,"color")).intValue());}
  }finally{inset.close();}await(()->((ExecutorService)unchecked(inset,"worker")).isTerminated());assertTrue(ready.isEmpty());
 }
 @Test public void satelliteDrawsAndClosingReleasesQueueAndCallbacks() throws Exception {
  MapInset inset=new MapInset(context,()->{});Alert a=quake(1800000000000L);Map<Alert,Object> ready=ready(inset);inset.prepare(a);
  await(()->{try{return ready.containsKey(a)&&value(ready.get(a),"image")!=null;}catch(Exception e){return false;}});
  Bitmap frame=Bitmap.createBitmap(400,500,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(frame);canvas.scale(2,2);inset.draw(canvas,a,Typeface.DEFAULT,Color.CYAN);int color=frame.getPixel(80,180);assertTrue(Math.abs(Color.red(color)-0x15)<=8);assertTrue(Math.abs(Color.green(color)-0x38)<=4);assertTrue(Math.abs(Color.blue(color)-0x4b)<=8);frame.recycle();
  inset.close();ExecutorService executor=(ExecutorService)value(inset,"worker");await(executor::isTerminated);Shadows.shadowOf(Looper.getMainLooper()).idle();assertTrue(ready.isEmpty());assertEquals(0,open.get());
 }
 @Test public void failedImageRetainsOfflineGeography() throws Exception {
  fail.set(true);MapInset inset=new MapInset(context,()->{});Alert a=quake(1800000000000L);Map<Alert,Object> ready=ready(inset);int before=calls.get();try{inset.prepare(a);await(()->ready.containsKey(a)&&calls.get()>before&&open.get()==0);assertNotNull(value(ready.get(a),"land"));assertNull(value(ready.get(a),"image"));}finally{inset.close();fail.set(false);}await(()->((ExecutorService)unchecked(inset,"worker")).isTerminated());
 }
 private static Object unchecked(Object object,String name){try{return value(object,name);}catch(Exception e){throw new AssertionError(e);}}
 @Test public void closingDuringNetworkReadCancelsTheConnection() throws Exception {
  stall.set(true);MapInset inset=new MapInset(context,()->{});try{inset.prepare(quake(1800000000000L));await(()->open.get()>0);inset.close();await(()->((ExecutorService)unchecked(inset,"worker")).isTerminated());assertEquals(0,open.get());assertTrue(ready(inset).isEmpty());}finally{stall.set(false);inset.close();}
 }
 @Test public void pairedBannerDrawsTheMapOfItsCurrentEightSecondPage() throws Exception {
  Alert quake=quake(1800000000000L);NewsBannerView view=new NewsBannerView(context,quake,true,false,TvBannerHost.config(context,quake));int space=(Integer)value(view,"mapSpace");assertTrue(space>0);view.layout(0,0,960,126+space);view.onAttachedToWindow();MapInset inset=(MapInset)value(view,"mapInset");Map<Alert,Object> ready=ready(inset);
  try{await(()->ready.size()==2&&ready.values().stream().allMatch(d->unchecked(d,"image")!=null));long start=android.os.SystemClock.uptimeMillis();view.startPresentation(start,true);
   Object[] pages=(Object[])value(view,"pages");
   assertSame("Tsunami must be the first paired page",quake.companion,value(pages[0],"alert"));
   assertSame(quake,value(pages[1],"alert"));
   assertFalse("Paired alerts must not enter map-only mode",view.enterSeismicMapOnly());
   // Include both sides of the transition and its exact boundary: no stale or blended tsunami map.
   long[] times={1000,7999,8000,8100,9000,16000};
   for(long offset:times){int page=(int)(offset/8000)%2;long target=start+offset,advance=target-android.os.SystemClock.uptimeMillis();if(advance>0)org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(advance));Bitmap actual=Bitmap.createBitmap(960,126+space,Bitmap.Config.ARGB_8888),expected=Bitmap.createBitmap(960,126+space,Bitmap.Config.ARGB_8888);
    // Mapa vivo tambem no pareado: pagina do sismo com faixas MMI
    // em intensidade cheia (progresso 1), aneis/brilho/costas
    // pulsando no relogio da apresentacao. O esperado desenha com
    // os mesmos parametros vivos da view, nao o estatico antigo.
    try{view.onDraw(new Canvas(actual));Canvas c=new Canvas(expected);int placement=MapInset.begin(c,1,1,space,126,false,1,true);inset.draw(c,page==0?quake.companion:quake,(Typeface)value(view,"brand"),(Integer)value(view,"accent"),1f,1f,"",offset,ArgosBannerMapHost.MOTION_FULL);c.restoreToCount(placement);int height=space-4,width=(int)(height*.8f),left=(int)(OledNewsChrome.RIGHT-height*.8f);int[] a=new int[width*height],b=new int[a.length];actual.getPixels(a,0,width,left,0,width,height);expected.getPixels(b,0,width,left,0,width,height);// Map contents remain pixel-identical inside the panel. The outer
    // 8px rounded-corner ring may blend differently over a transparent
    // background in Skia's composited scene; panel bounds are checked in
    // TvBroadcastInfoViewTest against the shared x615..925 anchor.
    for(int y=8;y<height-8;y++)for(int x=8;x<width-8;x++){
     int i=y*width+x;
     int actualPixel=a[i],expectedPixel=b[i];
     assertTrue("page "+page+" map pixel "+i+" alpha differs",
      Math.abs(Color.alpha(expectedPixel)-Color.alpha(actualPixel))<=2);
     assertTrue("page "+page+" map pixel "+i+" red differs",
      Math.abs(Color.red(expectedPixel)-Color.red(actualPixel))<=2);
     assertTrue("page "+page+" map pixel "+i+" green differs",
      Math.abs(Color.green(expectedPixel)-Color.green(actualPixel))<=2);
     assertTrue("page "+page+" map pixel "+i+" blue differs",
      Math.abs(Color.blue(expectedPixel)-Color.blue(actualPixel))<=2);
    }}finally{actual.recycle();expected.recycle();}
   }
  }finally{view.onDetachedFromWindow();}await(()->((ExecutorService)unchecked(inset,"worker")).isTerminated());assertTrue(ready.isEmpty());
 }
 @Test public void staticSummaryMapsSkipUnusedIntensityAndReleaseAllBitmaps() throws Exception {
  MapInset inset=new MapInset(context,()->{});Map<Alert,Object> ready=ready(inset);
  Alert a=quake(1800000000000L);a.companion=null;a.magnitude=6.7;a.depth=10;a.originLatitude=-23;a.originLongitude=-46;
  try{
   inset.prepare(a,false);await(()->ready.containsKey(a)&&unchecked(ready.get(a),"image")!=null);
   Object drawing=ready.get(a);assertNull(value(drawing,"shaking"));assertFalse(inset.hasShaking(a));
   Bitmap image=(Bitmap)value(drawing,"image");inset.close();assertTrue(image.isRecycled());assertTrue(ready.isEmpty());
   inset.close();await(()->((ExecutorService)unchecked(inset,"worker")).isTerminated()&&((ExecutorService)unchecked(inset,"science")).isTerminated());
  }finally{inset.close();}
 }
 @Test public void fullSummariesStayWithinFiveSmallImagesAndReleaseEveryCycle() throws Exception {
  long maximum=0;int images=0;long began=System.nanoTime();
  for(int cycle=0;cycle<30;cycle++){
   MapInset inset=new MapInset(context,()->{});Map<Alert,Object> ready=ready(inset);List<Alert> alerts=new ArrayList<>();
   try{for(int j=0;j<5;j++){Alert a=quake(1800000000000L+j);alerts.add(a);inset.prepare(a,false);}await(()->{try{return ready.size()==5&&ready.values().stream().allMatch(d->unchecked(d,"image")!=null);}catch(Exception e){return false;}});
    long bytes=0;for(Object d:ready.values()){bytes+=((Bitmap)value(d,"image")).getAllocationByteCount();images++;}maximum=Math.max(maximum,bytes);assertTrue(bytes<=5L*620*300*2);
    Bitmap frame=Bitmap.createBitmap(400,500,Bitmap.Config.ARGB_8888);try{for(Alert a:alerts){Canvas canvas=new Canvas(frame);canvas.scale(2,2);inset.draw(canvas,a,Typeface.DEFAULT,Color.CYAN);}}finally{frame.recycle();}
   }finally{inset.close();}
   await(()->((ExecutorService)unchecked(inset,"worker")).isTerminated());Shadows.shadowOf(Looper.getMainLooper()).idle();assertTrue(ready.isEmpty());assertEquals(0,open.get());inset.prepare(alerts.get(0));assertTrue(ready.isEmpty());
  }
  System.out.println("MAP_STRESS fullCycles=30 images="+images+" maxImageBytes="+maximum+" finalConnections="+open.get()+" seconds="+TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-began)/1000.0);
 }
 @Test public void repeatedInterruptedSummaryDoesNotLeaveWorkersOrBitmaps() throws Exception {
  List<ExecutorService> workers=new ArrayList<>();int before=calls.get();
  for(int i=0;i<120;i++){MapInset inset=new MapInset(context,()->{});for(int j=0;j<5;j++)inset.prepare(quake(1800000000000L+j));inset.close();workers.add((ExecutorService)value(inset,"worker"));assertTrue(ready(inset).isEmpty());Shadows.shadowOf(Looper.getMainLooper()).idle();}
  await(()->workers.stream().allMatch(ExecutorService::isTerminated));Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals(0,open.get());assertTrue(calls.get()-before<=120*5*12);
 }
 @Test public void realRevisionSummaryAndTsunamiTitlesRevealTheirFullEnding() throws Exception {
  for(int mode=0;mode<4;mode++){
   Alert a=new Alert("USGS:us7000ttlm",mode==3?"tsunami":"earthquake","v","M6,0 · 214 km a noroeste de Port-Olry, nas ilhas ao norte do arquipélago de Vanuatu","Profundidade: 10 km · USGS",mode==3?"warning":"earthquake",1800000000000L,1800000000000L,true);a.magnitude=6;a.depth=10;a.countryCode="VU";
   if(mode==1){a.magnitude=6.1;a=a.revised(6);}
   if(mode==3){a=new Alert(a.id,"tsunami","v","Costas citadas no boletim oficial · Região costeira das ilhas ao norte do arquipélago de Vanuatu","PTWC","warning",a.issuedAt,a.eventTime,true);a.countryCode="VU";}
   NewsBannerView view=mode==2?new NewsBannerView(context,List.of(a),"2026-10-27",true,true,TvBannerHost.config(context)):new NewsBannerView(context,a,false,false,TvBannerHost.config(context,a));
   int mapSpace=(Integer)value(view,"mapSpace"),height=126+mapSpace;view.layout(0,0,960,height);
   Object page=((Object[])value(view,"pages"))[0];String headline=(String)value(page,"headline");assertTrue(headline.endsWith("Vanuatu"));
   float size=mode==1?26:31;Paint expectedPaint=new Paint(Paint.ANTI_ALIAS_FLAG);expectedPaint.setTypeface((Typeface)value(view,"brand"));expectedPaint.setTextSize(size);expectedPaint.setColor(Color.WHITE);
   float width=value(page,"flag")==null?NewsBannerView.HEADLINE_WIDTH:NewsBannerView.HEADLINE_WIDTH-NewsBannerView.FLAG_RESERVE,overflow=expectedPaint.measureText(headline)-width;assertTrue(overflow>0);
   // Regra nova (foto Curilas): titulo longo nao rola cortando
   // dos dois lados; encolhe ate o piso, depois duas linhas, so
   // entao reticencias. O esperado e o plano de encaixe inteiro,
   // com o fim (Vanuatu) visivel sem clip.
   HeadlineFit.Plan plan=HeadlineFit.plan(headline,size,HeadlineFit.HEADLINE_FLOOR,width,(text,sz)->{expectedPaint.setTextSize(sz);return expectedPaint.measureText(text);});
   assertTrue("ellipsis mode "+mode,plan.mode!=HeadlineFit.ELLIPSIS);
   assertTrue((plan.mode==HeadlineFit.ONE_LINE?plan.line1:plan.line2).endsWith("Vanuatu"));
   expectedPaint.setTextSize(plan.size);
   assertTrue(expectedPaint.measureText(plan.line1)<=width);
   if(plan.mode!=HeadlineFit.ONE_LINE)assertTrue(expectedPaint.measureText(plan.line2)<=width);
   Bitmap actual=Bitmap.createBitmap(960,height,Bitmap.Config.ARGB_8888),expected=Bitmap.createBitmap(960,height,Bitmap.Config.ARGB_8888);
   view.startPresentation(android.os.SystemClock.uptimeMillis()-(mode==2?3000:4000),false);view.draw(new Canvas(actual));
   expected.eraseColor((Integer)value(view,"background"));Canvas c=new Canvas(expected);c.clipRect(124,mapSpace+NewsBannerView.HEADLINE_TOP,124+width,mapSpace+NewsBannerView.HEADLINE_BOTTOM);
   // Estado final do stagger: glifo a glifo, mesma posicao.
   String[] lines=plan.mode==HeadlineFit.ONE_LINE?new String[]{plan.line1}:new String[]{plan.line1,plan.line2};
   float[] baselines=plan.mode==HeadlineFit.ONE_LINE?new float[]{NewsBannerView.HEADLINE_Y}:new float[]{62,77};
   float drawnWidth=0;
   for(int li=0;li<lines.length;li++){float cursor=124;String line=lines[li];for(int i=0;i<line.length();){int next=line.offsetByCodePoints(i,1);String glyph=line.substring(i,next);c.drawText(glyph,cursor,mapSpace+baselines[li],expectedPaint);cursor+=expectedPaint.measureText(glyph);i=next;}drawnWidth=Math.max(drawnWidth,cursor-124);}
   // A bandeira do pais encosta no fim da linha mais larga
   // (124+largura+10, 32x24 em y=50): em duas linhas ela cai
   // DENTRO da faixa escaneada, a direita dos glifos -- era ela
   // (488,279, cinza 42 sobre o preto esperado), nao tinta
   // sobrando do headline. O oraculo de glifos exclui so o
   // retangulo dela com a franja inteira da moldura: o traco
   // dourado de 1px em x-.5..x+32.5 / y+bob-.5..y+24.5
   // (bob do respiro +-0,8) antialiasa ~1px alem da borda --
   // era essa franja (485,282, cinza 4) que escapava da
   // exclusao x-1..x+34 / y48..76. Exclusao x-2..x+35 /
   // y47..78 cobre moldura, respiro e franja; a geometria
   // abaixo prova que nenhum glifo mora sob ela (bandeira
   // comeca 10px depois do fim desenhado, exclusao comeca
   // 8px depois; ou comeca depois da faixa escaneada).
   // Corte do pais continua derrubando glifos fora dela e
   // quebra o piso.
   float flagX=value(page,"flag")==null?Float.MAX_VALUE
    :124+Math.min(drawnWidth,width)+10;
   if(flagX!=Float.MAX_VALUE)
    assertTrue("flag overlaps headline mode "+mode,
     flagX>=124+drawnWidth+9||flagX>=124+width);
   // Fundo limpo (Helber, 2026-12-18): nada atras das letras; o
   // movimento e NOS glifos -- onda discreta de brilho nas letras
   // do headline em FULL, escurecendo cada letra no maximo 12%
   // (fator 0,88..1 por letra). Nenhum limiar unico de tinta
   // modela isso: a banda antialiasing inteira (cinza 171..235)
   // cruza qualquer corte conforme a fase da letra, e contar
   // essas travessias media a onda, nao o corte do titulo. O
   // oraculo exato e por pixel: o quadro real e o esperado
   // escurecido no maximo 12% (margem de arredondamento de 2),
   // nunca mais claro que o esperado -- geometria identica,
   // glifo nenhum faltando, sobrando ou deslocado. Corte do
   // pais/fim do headline derrubaria glifos inteiros sobre o
   // fundo preto e quebra o piso; tinta sobrando quebra o teto.
   int bright=0;for(int y=mapSpace+(int)NewsBannerView.HEADLINE_TOP;y<mapSpace+(int)NewsBannerView.HEADLINE_BOTTOM;y++)for(int x=124;x<124+(int)width;x++){
    if(x>=flagX-2&&x<flagX+35
     &&y>=mapSpace+47&&y<mapSpace+78)continue;
    int e=expected.getPixel(x,y),v=actual.getPixel(x,y);
    int expectedGray=Color.red(e),actualGray=Color.red(v);
    if(Color.alpha(e)>200&&expectedGray>200)bright++;
    assertTrue("country clipping mode "+mode+" at "+x+","+y
     +" expected "+expectedGray+" was "+actualGray,
     actualGray<=expectedGray+2
      &&actualGray>=expectedGray*0.86f-2
      &&Math.abs(Color.green(v)-actualGray)<=2
      &&Math.abs(Color.blue(v)-actualGray)<=2);
   }
   assertTrue(bright>100);actual.recycle();expected.recycle();
  }
 }
 @Test public void globalSourceBaselinesAndChosenProviderSurviveRestart(){
  AlertTracker tracker=new AlertTracker();tracker.readyCatalogs.addAll(List.of("USGS","USGS_BR","USP","EMSC","GEOFON","EMSC_GLOBAL","GEOFON_GLOBAL"));
  AlertTracker.Seen seen=new AlertTracker.Seen("v",1800000000000L,true);seen.provider="GEOFON";seen.magnitude=6.09;seen.noticeMagnitude=6.09;tracker.seen.put("USGS:canonical",seen);Prefs.save(context,tracker);
  AlertTracker restored=Prefs.tracker(context);assertEquals(7,restored.readyCatalogs.size());assertTrue(restored.readyCatalogs.contains("GEOFON_GLOBAL"));assertEquals("GEOFON",restored.seen.get("USGS:canonical").provider);
 }
}
