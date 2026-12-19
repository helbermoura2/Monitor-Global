package top.monitorglobal.tv;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

/** Visual contract: the earthquake lower-third is the ONLY reference for
 * weather, rain, satellite, Brent and regional seismic replay. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w1280dp-h720dp-land-hdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class UnifiedBroadcastChromeTest {
 Context context;
 @Before public void setup(){
  context=RuntimeEnvironment.getApplication();
  Prefs.get(context).edit().clear().putBoolean("sound",false).commit();
  org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);
 }
 private Alert regional(){
  Alert a=new Alert("regional","earthquake","v","M5,0 · costa leste de Honshu, Japão",
    "Profundidade: 10 km · GEOFON","earthquake",System.currentTimeMillis(),
    System.currentTimeMillis()-120000,false);
  a.compact=true;a.magnitude=5.0;a.depth=10;a.countryCode="JP";a.source="GEOFON";
  a.targetArea="Tóquio · Japão";a.originLatitude=35.8;a.originLongitude=141.8;
  return a;
 }
 private Bitmap frame(View view,int width,int height,long elapsed){
  view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
    View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
  view.layout(0,0,width,height);
  if(view instanceof NewsBannerView)((NewsBannerView)view)
   .startPresentation(android.os.SystemClock.uptimeMillis()-elapsed,false);
  if(view instanceof TvBroadcastInfoView)((TvBroadcastInfoView)view)
   .startPresentation(android.os.SystemClock.uptimeMillis()-elapsed,false);
  Bitmap bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
  view.draw(new Canvas(bitmap));return bitmap;
 }
 @Test public void everyRadarPixelMatchesTheOriginalSeismicReplay()throws Exception{
  // Identical static frames: a moving sweep advances between sequential render calls.
  java.lang.reflect.Method durationScale=android.animation.ValueAnimator.class.getDeclaredMethod("setDurationScale",float.class);
  durationScale.setAccessible(true);durationScale.invoke(null,0f);
  try{
  NewsBannerView seismic=new NewsBannerView(context,regional(),false,true,TvBannerHost.config(context,regional()));
  BrentQuote brent=new BrentQuote(78.45,77.50,.95,1.22,System.currentTimeMillis()-180000,"Yahoo Finance");
  DollarQuote dollar=new DollarQuote(5.35,.04,.76,System.currentTimeMillis()-180000,"Yahoo Finance");
  TvBroadcastInfoView market=TvBroadcastInfoView.market(context,brent,dollar,false);
  WeatherForecast.Summary weather=new WeatherForecast.Summary(
   "25°C · sensação 27°C","Nublado","Vento 10 km/h","Umidade 70%",
   "Modelo horário",System.currentTimeMillis()+600000,false,
   "25°C","27°C","70%","10 km/h","20 km/h","Cloudy");
  TvBroadcastInfoView meteo=TvBroadcastInfoView.weather(context,null,weather,false);
  Bitmap a=frame(seismic,960,126+Banner.insetDp(context),1100);
  Bitmap b=frame(market,960,126,1100);
  Bitmap c=frame(meteo,960,126+meteo.mapSpace,1100);
  try{
   int changed=0,bright=0,marketDiff=0,weatherDiff=0;
   for(int y=32;y<91;y++)for(int x=820;x<926;x++){
    int seismicPixel=a.getPixel(x,y+Banner.insetDp(context));
    int marketPixel=b.getPixel(x,y);
    int weatherPixel=c.getPixel(x,y+meteo.mapSpace);
    if(seismicPixel!=marketPixel)marketDiff++;
    if(seismicPixel!=weatherPixel)weatherDiff++;
    if(Color.blue(seismicPixel)>Color.red(seismicPixel)+50)bright++;
    if(seismicPixel!=a.getPixel(821,35+Banner.insetDp(context)))changed++;
   }
   assertTrue("full official Argos eye stays clearly visible",bright>140);
   assertTrue(changed>100);
   int cyan=0;
   for(int y=31;y<93;y++)for(int x=830;x<925;x++){int pixel=b.getPixel(x,y);if(Color.green(pixel)>90&&Color.blue(pixel)>80&&Color.red(pixel)<120)cyan++;}
   assertTrue("official detailed asset remains visible",cyan>60);
   int detailedDiff=0;for(int y=33;y<91;y++)for(int x=830;x<925;x++)if(b.getPixel(x,y)!=c.getPixel(x,y+meteo.mapSpace))detailedDiff++;
   assertTrue("weather and market share detailed official logo",detailedDiff<30);
  }finally{a.recycle();b.recycle();c.recycle();}
  }finally{durationScale.invoke(null,1f);}
 }
 @Test public void newsroomHeaderAndFooterMatchAcrossSeismicAndMarkets()throws Exception{
  NewsBannerView quake=new NewsBannerView(context,regional(),false,true,TvBannerHost.config(context,regional()));
  BrentQuote quote=new BrentQuote(78.45,77.50,.95,1.22,System.currentTimeMillis()-180000,"Yahoo Finance");
  TvBroadcastInfoView market=TvBroadcastInfoView.market(context,quote,null,false);
  Bitmap a=frame(quake,960,126+Banner.insetDp(context),1100);
  Bitmap b=frame(market,960,126,1100);
  try{
   int map=Banner.insetDp(context);
   for(int x:new int[]{15,910}){
    int seismic=a.getPixel(x,map+10),marketColor=b.getPixel(x,3);
    assertTrue("red Pixlr tabs remain visible",Color.red(seismic)>Color.green(seismic));
    assertTrue("market tabs use the same red chrome",Color.red(marketColor)>Color.blue(marketColor));
   }
   for(int x:new int[]{300,500,780}){
    assertEquals("no upper-right floating boxes on seismic",0,Color.alpha(a.getPixel(x,map+10)));
    assertEquals("unused market header is transparent",0,Color.alpha(b.getPixel(x,10)));
   }
   assertEquals(Color.BLACK,a.getPixel(805,map+60));
   assertEquals(Color.BLACK,b.getPixel(805,60));
   assertTrue("clock stays in lower ticker",Color.red(a.getPixel(32,map+100))>75);
   assertTrue("clock stays in lower ticker",Color.red(b.getPixel(32,100))>75);
   assertEquals("actual data ticker is still present",255,Color.alpha(a.getPixel(500,map+105)));
   assertEquals("actual data ticker is still present",255,Color.alpha(b.getPixel(500,105)));
  }finally{a.recycle();b.recycle();}
  Banner banner=new Banner(context);
  try{
   assertTrue(banner.showRegional(regional(),false,true));
   WindowManager.LayoutParams p=(WindowManager.LayoutParams)banner.activeView().getLayoutParams();
   assertEquals(context.getResources().getDisplayMetrics().widthPixels*96/100,p.width);
  }finally{banner.forceHide();}
 }
 @Test public void broadcastTypographyFillsRedLabelsWithoutClipping()throws Exception{
  Typeface face=Typeface.createFromAsset(context.getAssets(),"fonts/Rajdhani-Bold.ttf");
  Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
  String[] headings={"BREAKING NEWS","AO VIVO","REPLAY","TESTE","TESTE FICTÍCIO","CONSULTA","COTAÇÕES"};
  for(String heading:headings){
   boolean breaking=heading.equals("BREAKING NEWS");
   float width=breaking?BroadcastVisuals.BREAKING_WIDTH:BroadcastVisuals.statusWidth(ink,face,heading);
   float fraction=breaking?BroadcastVisuals.BREAKING_TEXT_FILL:BroadcastVisuals.STATUS_TEXT_FILL;
   Bitmap image=Bitmap.createBitmap(300,24,Bitmap.Config.ARGB_8888);
   try{
    BroadcastVisuals.headerLabel(new Canvas(image),ink,face,heading,0,width,fraction,Color.WHITE);
    int left=300,right=-1,top=24,bottom=-1;
    for(int y=0;y<24;y++)for(int x=0;x<(int)Math.ceil(width);x++){
     int pixel=image.getPixel(x,y);
     if(Color.alpha(pixel)>200&&Color.red(pixel)>220&&Color.green(pixel)>220&&Color.blue(pixel)>220){
      left=Math.min(left,x);right=Math.max(right,x);top=Math.min(top,y);bottom=Math.max(bottom,y);
     }
    }
    assertTrue("label visibly rendered: "+heading,right>left&&bottom>top);
    assertTrue("natural Rajdhani lettering remains legible without stretching: "+heading,(right-left+1)>Math.max(18f,width*(breaking?.46f:.14f)));
    assertTrue("do not distort glyph widths across the headline panel: "+heading,(right-left+1)<width*.94f);
    assertTrue("label stays inside its red tab: "+heading,left>=0&&right<width&&top>=0&&bottom<24);
    assertEquals("label horizontal alignment: "+heading,width/2f,(left+right)/2f,7f);
    assertEquals("label must restore paint horizontal scale: "+heading,1f,ink.getTextScaleX(),.0001f);
   }finally{image.recycle();}
  }
 }
 @Test public void seismicAndWeatherHaveIdenticalBreakingAndLiveLettering(){
  NewsBannerView quake=new NewsBannerView(context,regional(),false,false,TvBannerHost.config(context,regional()));
  WeatherForecast.Summary summary=new WeatherForecast.Summary(
    "22°C","Nublado","10 km/h","70%","Modelo horário",System.currentTimeMillis()+600000,false,
    "22°C","22°C","70%","10 km/h","15 km/h","Cloudy");
  TvBroadcastInfoView weather=TvBroadcastInfoView.weather(context,null,summary,false);
  Bitmap a=frame(quake,960,126+Banner.insetDp(context),1100);
  Bitmap b=frame(weather,960,126+weather.mapSpace,1100);
  try{
   int qa=Banner.insetDp(context),qb=weather.mapSpace;
   Paint measure=new Paint(Paint.ANTI_ALIAS_FLAG);
   // A view acima nao e regional: o rotulo real da aba e "SISMO".
   int quakePad=(int)(OledNewsChrome.LEFT
    +OledNewsChrome.tabWidth(measure,"SISMO",true))-7;
   int weatherPad=(int)(OledNewsChrome.LEFT
    +OledNewsChrome.tabWidth(measure,"TEMPERATURA",true))-7;
   for(int x:new int[]{15,quakePad})
    assertTrue(Color.red(a.getPixel(x,qa+10))>Color.green(a.getPixel(x,qa+10)));
   for(int x:new int[]{15,weatherPad})
    assertTrue(Color.red(b.getPixel(x,qb+3))>Color.blue(b.getPixel(x,qb+3)));
   for(int x:new int[]{400,540}){
    assertEquals(0,Color.alpha(a.getPixel(x,qa+12)));
    assertEquals(0,Color.alpha(b.getPixel(x,qb+12)));
   }
   int tab=b.getPixel(825,qb+3);
   assertTrue("satellite stays out of the red status tab",Color.red(tab)>Color.blue(tab));
  }finally{a.recycle();b.recycle();}
 }
 @Test public void allTickerAndRadarMotionUseOneSharedClock(){
  assertEquals(40f,BroadcastVisuals.TICKER_PX_PER_SECOND,0f);
  assertEquals(892f,BroadcastVisuals.RADAR_X,0f);
  assertEquals(66f,BroadcastVisuals.RADAR_SIZE,0f);
  assertEquals(35f,BroadcastVisuals.BRAND_RIGHT_INSET,0f);
  assertEquals(59f,BroadcastVisuals.RADAR_Y,0f);
  assertEquals(7200,BroadcastVisuals.RADAR_PERIOD_MS);
  assertEquals(11000,BroadcastVisuals.BLINK_PERIOD_MS);
  assertEquals(40,BroadcastVisuals.tickerOffset(1000,1000,true),.01);
  assertEquals(80,BroadcastVisuals.tickerOffset(2000,1000,true),.01);
  assertEquals(0,BroadcastVisuals.tickerOffset(2000,1000,false),.01);
 }
 @Test public void regionalReplayIsFullWidthAndIncludesGeolocatedEpicenterMap()throws Exception{
  Banner banner=new Banner(context);
  try{
   assertTrue(banner.showRegional(regional(),false,true));
   View host=banner.activeView();assertNotNull(host);
   assertTrue(host instanceof BannerRevealLayout);
   WindowManager.LayoutParams params=(WindowManager.LayoutParams)host.getLayoutParams();
   assertTrue(params.width>context.getResources().getDisplayMetrics().widthPixels*.8);
   assertTrue(params.height>126*context.getResources().getDisplayMetrics().density);
   NewsBannerView row=(NewsBannerView)((ViewGroup)host).getChildAt(0);
   assertEquals("REPLAY",row.badgeLabel());
   assertTrue(row.getContentDescription().toString().contains("ÁREA MONITORADA"));
   assertTrue(row.getContentDescription().toString().contains("Tóquio"));
   assertTrue(Banner.insetDp(context)>0);
  }finally{banner.forceHide();}
 }
}
