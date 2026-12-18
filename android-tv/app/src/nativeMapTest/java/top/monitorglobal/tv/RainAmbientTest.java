package top.monitorglobal.tv;
import android.content.Context;import android.graphics.*;import android.os.SystemClock;import android.view.View;import org.json.*;import org.junit.Test;import org.junit.runner.RunWith;import org.robolectric.*;import org.robolectric.annotation.*;import static org.junit.Assert.*;
/** Fundo limpo (Helber, 2026-12-18): a chuva ambiente atras das
 *  letras saiu da tarja oficial -- a flag do core continua aceita,
 *  mas nada pinta atras do conteudo; movimento e do icone/letra. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=35,qualifiers="w1280dp-h720dp-land-hdpi") @GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RainAmbientTest {
 private RainForecast.Summary rain()throws Exception{
  long now=System.currentTimeMillis()/60000*60000;JSONArray points=new JSONArray();
  for(int i=0;i<120;i++)points.put(new JSONObject().put("start",now+i*60000).put("end",now+(i+1)*60000).put("rate",8).put("type","rain"));
  return RainForecast.summarize(new JSONObject().put("version","tv-rain-v1").put("area","liberdade").put("ok",true).put("at",now).put("expiresAt",now+600000).put("loc",new JSONObject().put("lat",RainForecast.LATITUDE).put("lng",RainForecast.LONGITUDE)).put("forecast",points),now);
 }
 private ArgosBannerConfig config(ArgosBannerConfig.EffectsMode mode,boolean ambient){
  return new ArgosBannerConfig.Builder().effectsMode(mode).mapSpace(0)
   .weatherMapEnabled(false).rainAmbient(ambient).build();
 }
 /** Pixels azul-claros (gotas) na faixa vazia do corpo da tarja,
  *  acima dos icones/texto: so a chuva ambiente pinta ali. */
 private int dropPixels(ArgosBannerConfig config)throws Exception{
  Context c=RuntimeEnvironment.getApplication();
  TvBroadcastInfoView view=TvBroadcastInfoView.rain(c,rain(),null,false,config);
  view.measure(View.MeasureSpec.makeMeasureSpec(960,View.MeasureSpec.EXACTLY),
   View.MeasureSpec.makeMeasureSpec(126,View.MeasureSpec.EXACTLY));
  view.layout(0,0,960,126);
  int best=0;
  for(long elapsed:new long[]{2000,2600,3200,3800}){
   view.startPresentation(SystemClock.uptimeMillis()-elapsed,true);
   Bitmap bitmap=Bitmap.createBitmap(960,126,Bitmap.Config.ARGB_8888);
   view.draw(new Canvas(bitmap));
   int count=0;
   for(int y=32;y<44;y++)for(int x=420;x<780;x++){
    int pixel=bitmap.getPixel(x,y);
    if(Color.blue(pixel)>30&&Color.blue(pixel)-Color.red(pixel)>10)count++;
   }
   bitmap.recycle();
   best=Math.max(best,count);
  }
  return best;
 }
 @Test public void ambientRainOnlyOnRainRouteWithFlagAndEffectsOn(){
  ArgosBannerConfig on=config(ArgosBannerConfig.EffectsMode.FULL,true);
  ArgosBannerConfig off=config(ArgosBannerConfig.EffectsMode.FULL,false);
  assertFalse(ArgosBannerConfig.defaults().rainAmbient());
  assertTrue(on.rainAmbient());
  assertFalse("fundo limpo: nem chuva com flag pinta atras das letras",
   TvBroadcastInfoView.rainAmbientActive(TvBroadcastInfoView.RAIN,on,true));
  assertFalse("sem flag nao desenha",TvBroadcastInfoView.rainAmbientActive(TvBroadcastInfoView.RAIN,off,true));
  assertFalse("efeitos OFF nunca desenha",TvBroadcastInfoView.rainAmbientActive(TvBroadcastInfoView.RAIN,on,false));
  assertFalse("temperatura nao ganha chuva ambiente",TvBroadcastInfoView.rainAmbientActive(TvBroadcastInfoView.WEATHER,on,true));
  assertFalse("cotacao nao ganha chuva ambiente",TvBroadcastInfoView.rainAmbientActive(TvBroadcastInfoView.BRENT,on,true));
  // toBuilder preserva o resto e deriva a variante da rota chuva.
  ArgosBannerConfig derived=off.toBuilder().rainAmbient(true).build();
  assertTrue(derived.rainAmbient());
  assertEquals(off.effectsMode(),derived.effectsMode());
  assertEquals(off.accentColor(),derived.accentColor());
  assertEquals(off.mapSpace(),derived.mapSpace());
 }
 @Test public void dropsHaveDepthStayContainedAndFallWithSlant(){
  float minDepth=1,maxDepth=0;
  for(int i=0;i<TvBroadcastInfoView.AMBIENT_DROPS;i++){
   for(long elapsed:new long[]{0,1000,5000,12345}){
    float[] drop=TvBroadcastInfoView.ambientDrop(i,elapsed);
    assertTrue("x contido na tarja",drop[0]>=8f&&drop[0]<=925f);
    assertTrue("y recicla junto ao corpo 960x126",drop[1]>=-12f&&drop[1]<138f);
    minDepth=Math.min(minDepth,drop[2]);maxDepth=Math.max(maxDepth,drop[2]);
   }
   // Mesma gota desce (e deriva de lado) com o tempo.
   float[] early=TvBroadcastInfoView.ambientDrop(i,1000);
   float[] late=TvBroadcastInfoView.ambientDrop(i,1400);
   if(late[1]>early[1])assertTrue("inclinacao leve",late[0]>=early[0]-1f);
  }
  assertTrue("camadas de profundidade variadas",maxDepth-minDepth>0.7f);
 }
 @Test public void ambientRainNeverPaintsBehindStripContent()throws Exception{
  assertEquals("fundo limpo mesmo com flag ligada",0,
   dropPixels(config(ArgosBannerConfig.EffectsMode.FULL,true)));
  assertEquals("sem flag, faixa limpa",0,
   dropPixels(config(ArgosBannerConfig.EffectsMode.FULL,false)));
  assertEquals("efeitos OFF, faixa limpa mesmo com flag",0,
   dropPixels(config(ArgosBannerConfig.EffectsMode.OFF,true)));
 }
}
