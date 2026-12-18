package top.monitorglobal.tv;
import android.content.Context;import android.graphics.*;import android.view.View;
import org.junit.*;import static org.junit.Assert.*;import org.junit.runner.RunWith;
import org.robolectric.*;import org.robolectric.annotation.*;

/** Tarjas vivas render: laboratorio inteiro (categorias + fixtures)
 *  desenha em FULL, grafico de cotacoes aparece com serie e o modo
 *  OFF fica parado diferente do FULL. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class TarjaVivaRenderTest {
 private Bitmap render(View view,long elapsed){
  int mapSpace=view instanceof BannerScene
   ?((BannerScene)view).mapSpace():0;
  view.layout(0,0,960,126+mapSpace);
  long started=android.os.SystemClock.uptimeMillis()-elapsed;
  if(view instanceof TvBroadcastInfoView)
   ((TvBroadcastInfoView)view).startPresentation(started,true);
  else if(view instanceof NewsBannerView)
   ((NewsBannerView)view).startPresentation(started,true);
  else if(view instanceof BrazilNationalBannerView)
   ((BrazilNationalBannerView)view).startPresentation(started,true);
  Bitmap image=Bitmap.createBitmap(960,126+mapSpace,
   Bitmap.Config.ARGB_8888);
  view.draw(new Canvas(image));
  return image;
 }
 private int litPixels(Bitmap image,int left,int top,int right,int bottom){
  int lit=0;
  for(int y=top;y<Math.min(bottom,image.getHeight());y+=2)
   for(int x=left;x<Math.min(right,image.getWidth());x+=2){
    int pixel=image.getPixel(x,y);
    if(Color.red(pixel)+Color.green(pixel)+Color.blue(pixel)>90)lit++;
   }
  return lit;
 }

 @Test public void laboratoryEveryCategoryAndFixtureRendersAlive(){
  Context c=RuntimeEnvironment.getApplication();
  Prefs.get(c).edit().clear().commit();
  for(TvEffectsController.EffectsCategory category
      :TvEffectsController.EffectsCategory.values()){
   Bitmap image=render(TvEffectsDemo.create(c,category),2500);
   try{
    assertTrue(category+" body lit",
     litPixels(image,8,image.getHeight()-96,925,image.getHeight())>200);
   }finally{image.recycle();}
  }
  for(int fixture=0;fixture<TvEffectsDemo.ICON_FIXTURES;fixture++){
   Bitmap image=render(TvEffectsDemo.createIconFixture(c,fixture),2500);
   try{
    assertTrue("fixture "+fixture+" body lit",
     litPixels(image,8,image.getHeight()-96,925,image.getHeight())>200);
   }finally{image.recycle();}
  }
 }

 @Test public void marketChartDrawsFromSeriesAndHeadlineToo(){
  Context c=RuntimeEnvironment.getApplication();
  Prefs.get(c).edit().clear().commit();
  Bitmap market=render(TvEffectsDemo.create(c,
   TvEffectsController.EffectsCategory.MARKET),2500);
  try{
   // Coluna do Brent com grafico verde (alta ficticia rotulada).
   int green=0;
   for(int y=36;y<92;y++)for(int x=130;x<478;x++){
    int pixel=market.getPixel(x,y);
    if(Color.green(pixel)>120&&Color.green(pixel)>Color.red(pixel)+30)
     green++;
   }
   assertTrue("brent area chart pixels "+green,green>40);
  }finally{market.recycle();}
  Bitmap headline=render(TvEffectsDemo.createIconFixture(c,7),2500);
  try{
   // Fundo limpo (Helber, 2026-12-18): o grafico azul atras do
   // titulo COTACOES saiu -- area atras das letras limpa pra
   // enxergar legal. Grafico so no painel proprio do overlay
   // (acima) e nos cards da lateral do L. O titulo continua
   // aceso em branco, com o icone animado ao lado.
   int blue=0,white=0;
   for(int y=36;y<92;y++)for(int x=300;x<812;x++){
    int pixel=headline.getPixel(x,y);
    if(Color.blue(pixel)>110&&Color.blue(pixel)>Color.red(pixel)+25)
     blue++;
   }
   for(int y=36;y<92;y++)for(int x=20;x<250;x++){
    int pixel=headline.getPixel(x,y);
    if(Color.red(pixel)>200&&Color.green(pixel)>200
     &&Color.blue(pixel)>200)white++;
   }
   assertEquals("sem grafico atras do COTACOES",0,blue);
   assertTrue("titulo COTACOES aceso "+white,white>40);
  }finally{headline.recycle();}
 }

 @Test public void offRestsDifferentFromFull(){
  Context c=RuntimeEnvironment.getApplication();
  Prefs.get(c).edit().clear().commit();
  Bitmap full=render(TvEffectsDemo.create(c,
   TvEffectsController.EffectsCategory.WEATHER),2500);
  Prefs.get(c).edit().putString(TvEffectsPrefs.PREF_MODE,"OFF").commit();
  Bitmap off=render(TvEffectsDemo.create(c,
   TvEffectsController.EffectsCategory.WEATHER),2500);
  try{
   int different=0;
   for(int y=0;y<Math.min(full.getHeight(),off.getHeight());y++)for(int x=0;x<960;x++)
    if(full.getPixel(x,y)!=off.getPixel(x,y))different++;
   assertTrue("FULL vivo difere do OFF parado: "+different,
    different>100);
   // OFF continua legivel: corpo aceso com os campos reais.
   assertTrue(litPixels(off,8,off.getHeight()-96,925,off.getHeight())>200);
  }finally{
   full.recycle();off.recycle();
   Prefs.get(c).edit().clear().commit();
  }
 }
}
