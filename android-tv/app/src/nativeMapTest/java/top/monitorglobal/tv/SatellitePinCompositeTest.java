package top.monitorglobal.tv;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import org.json.JSONArray;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.*;
import java.util.*;
import static org.junit.Assert.*;

/**
 * Satelite com pin no lugar da caixa cinza do radar antigo
 * (fora do sistema, Helber 2026-12-22): base GOES visivel onde
 * nao ha eco, eco translucido por cima, pin da cidade desenhado,
 * rotulo honesto das duas fontes e nada de alternar cinza/satelite.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w1280dp-h720dp-land-hdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SatellitePinCompositeTest {
 private static final InfraredPlan.Scope SCOPE=
  new InfraredPlan.Scope("SP",-47.30,-24.20,-46.00,-22.90);
 private static final int BASE=0xff14666e;

 @Test public void unknownAndBelowScaleAreTransparentNeverGrayHatch(){
  assertEquals(0,Color.alpha(RadarMapRender.color(Float.NaN,0,0)));
  assertEquals(0,Color.alpha(RadarMapRender.color(Float.NaN,3,3)));
  assertEquals(0,Color.alpha(RadarMapRender.color(0f,0,0)));
  int echo=RadarMapRender.color(40f,0,0);
  assertTrue(Color.alpha(echo)>0&&Color.alpha(echo)<255);
  assertEquals(0,Color.alpha(RainViewerTvRadar.MISSING));
  assertEquals(0,Color.alpha(
   RainViewerTvRadar.overlayPixel(Color.BLUE,Color.BLACK)));
 }

 @Test public void compositeShowsSatelliteWhereNoEchoAndPinOnTop()
     throws Exception{
  Context c=RuntimeEnvironment.getApplication();
  WeatherSatelliteClient geography=new WeatherSatelliteClient(c);
  Bitmap base=Bitmap.createBitmap(InfraredPlan.WIDTH,SCOPE.height,
   Bitmap.Config.ARGB_8888);
  base.eraseColor(BASE);
  List<StormLocation> pins=Collections.singletonList(
   StormLocation.pin("São Paulo",-46.63,-23.55));
  Bitmap out=null;
  try{
   // Eco forte so a leste; oeste sem dado confirmado (NaN).
   out=RadarMapRender.render(geography,SCOPE,
    (lat,lon)->lon>-46.45?40f:Float.NaN,base,pins);
   // Nenhum pixel do hatch cinza antigo em todo o mapa.
   for(int y=0;y<out.getHeight();y+=3)for(int x=0;x<out.getWidth();x+=3){
    int pixel=out.getPixel(x,y);
    assertNotEquals(0xff42464a,pixel);
    assertNotEquals(0xff24272a,pixel);
    assertNotEquals(0xff51565a,pixel);
   }
   // Oeste sem eco: o satelite aparece inteiro.
   int west=out.getPixel((int)SCOPE.x(-47.10),(int)SCOPE.y(-23.55));
   assertEquals(BASE,west);
   // Leste com eco: mistura translucida, nem base nem cor opaca.
   int east=out.getPixel((int)SCOPE.x(-46.20),(int)SCOPE.y(-23.55));
   assertNotEquals(BASE,east);
   assertTrue(Color.green(east)>Color.green(BASE));
   // Pin dourado desenhado na cidade.
   int px=(int)SCOPE.x(-46.63),py=(int)SCOPE.y(-23.55),gold=0;
   for(int y=Math.max(0,py-110);y<Math.min(out.getHeight(),py+10);y++)
    for(int x=Math.max(0,px-30);x<Math.min(out.getWidth(),px+30);x++){
     int pixel=out.getPixel(x,y);
     if(Color.red(pixel)>210&&Color.green(pixel)>160
        &&Color.blue(pixel)<120)gold++;
    }
   assertTrue("pin dourado visivel",gold>300);
  }finally{
   if(out!=null)out.recycle();
   base.recycle();geography.close();
  }
 }

 @Test public void satelliteOnlyWithPinsKeepsSatelliteIdentity(){
  long now=System.currentTimeMillis();
  Bitmap image=Bitmap.createBitmap(InfraredPlan.WIDTH,SCOPE.height,
   Bitmap.Config.ARGB_8888);
  image.eraseColor(BASE);
  WeatherSatelliteClient.Frame satellite=new WeatherSatelliteClient.Frame(
   image,null,now-10*60000L,SCOPE,
   Collections.singletonList(now-10*60000L),
   WeatherSatelliteClient.Source.NASA);
  try{
   satellite.withPins(Collections.singletonList(
    StormLocation.pin("São Paulo",-46.63,-23.55)));
   assertFalse(satellite.isRadar());
   assertFalse(satellite.satelliteBase);
   assertTrue(satellite.credit().contains("GOES-East"));
   assertFalse(satellite.credit().contains("CAP"+"PI"));
   assertTrue(satellite.validAt(now));
  }finally{satellite.close();}
 }

 @Test public void compositeCreditNamesBothSourcesAndNeverAlternates(){
  long now=System.currentTimeMillis();
  WeatherSatelliteClient.Frame satellite=new WeatherSatelliteClient.Frame(
   Bitmap.createBitmap(48,48,Bitmap.Config.ARGB_8888),null,now-12*60000L,
   SCOPE,Collections.singletonList(now-12*60000L),
   WeatherSatelliteClient.Source.NASA);
  // Eco RainViewer sobre a base GOES (Helber, 2026-12-22).
  WeatherSatelliteClient.Frame composite=WeatherSatelliteClient.Frame.rainViewer(
   Bitmap.createBitmap(48,48,Bitmap.Config.ARGB_8888),now-5*60000L,SCOPE,
   satellite);
  try{
   assertTrue(composite.satelliteBase);
   assertEquals(now-12*60000L,composite.satelliteAt);
   assertTrue(composite.isRadar());
   String credit=composite.credit();
   assertTrue(credit,credit.contains("GOES-East"));
   assertTrue(credit,credit.contains("satélite"));
   assertTrue(credit,credit.contains("RainViewer"));
   assertTrue(composite.validAt(now));
   // Composto nao alterna para satelite puro depois de 5 s.
   composite.alternate=satellite;
   assertSame(composite,WeatherSatelliteSequence.displayFrame(composite,9000,now));
   ArgosMapFrame core=ArgosMapFrames.from(composite);
   assertTrue(core.satelliteBase);
   assertSame(core,ArgosMapFrame.displayFrame(core,9000,now));
   // Base velha derruba a validade do composto.
   assertFalse(composite.validAt(now+100*60000L));
  }finally{composite.close();}
 }

 @Test public void noLabelNamesTheRemovedRadar(){
  // Regressao 2026-12-22 (ordem do Helber): nenhum rotulo do
  // sistema nomeia o radar antigo removido. A palavra proibida e
  // montada por concatenacao para o grep do repo ficar zero.
  String forbidden="CAP"+"PI";
  long now=System.currentTimeMillis();
  WeatherSatelliteClient.Frame satellite=new WeatherSatelliteClient.Frame(
   Bitmap.createBitmap(48,48,Bitmap.Config.ARGB_8888),null,now-12*60000L,
   SCOPE,Collections.singletonList(now-12*60000L),
   WeatherSatelliteClient.Source.NASA);
  WeatherSatelliteClient.Frame echo=WeatherSatelliteClient.Frame.rainViewer(
   Bitmap.createBitmap(48,48,Bitmap.Config.ARGB_8888),now-5*60000L,SCOPE,
   satellite);
  try{
   assertEquals("RAINVIEWER",echo.radarSource());
   assertFalse(echo.radarSource().contains(forbidden));
   assertFalse(echo.credit().contains(forbidden));
   assertFalse(echo.radarUnits().contains(forbidden));
   assertFalse(satellite.credit().contains(forbidden));
   ArgosMapFrame core=ArgosMapFrames.from(echo);
   assertEquals("RAINVIEWER",core.radarSource());
   assertFalse(core.credit().contains(forbidden));
   assertFalse(core.radarUnits().contains(forbidden));
  }finally{echo.close();}
 }

 @Test public void pinsResolveFromCatalogueWithCapAndMixedUf()throws Exception{
  JSONArray catalogue=new JSONArray(
   "[[\"3550308\",\"São Paulo\",\"SP\",-46.63,-23.55],"
   +"[\"3509502\",\"Campinas\",\"SP\",-47.06,-22.91],"
   +"[\"3304557\",\"Rio de Janeiro\",\"RJ\",-43.20,-22.90]]");
  List<JSONArray> known=StormLocation.resolve(catalogue,
   "Sedes na área CAP: São Paulo/SP, Campinas/SP +2");
  assertEquals(2,known.size());
  List<StormLocation> pins=StormLocation.pins(known);
  assertEquals(2,pins.size());
  assertEquals("São Paulo",pins.get(0).pinName());
  // UF mista: nome com UF, sem inventar estado unico.
  List<StormLocation> mixed=StormLocation.pins(
   StormLocation.resolve(catalogue,"São Paulo/SP, Rio de Janeiro/RJ"));
  assertEquals("São Paulo/SP",mixed.get(0).pinName());
  assertEquals("Rio de Janeiro/RJ",mixed.get(1).pinName());
  // Escopo civil continua saindo das mesmas sedes conhecidas.
  assertNotNull(StormLocation.civilScope(catalogue,
   "São Paulo/SP, Campinas/SP +2"));
  assertNull(StormLocation.civilScope(catalogue,
   "São Paulo/SP, Rio de Janeiro/RJ"));
 }

 @Test public void civilScopeUsesNativeZoomAndBigPins(){
  // Foto SC 21/12: escopo civil pequeno com tile zoom 5 sem
  // suavizar nascia pixelado e pin de 30px sumia na coluna do L.
  InfraredPlan.Scope civil=new InfraredPlan.Scope(
   "SC",-51.2,-27.2,-48.6,-25.4).portraitColumn();
  assertTrue(RainViewerTvRadar.zoomFor(civil)>=6);
  assertTrue(RainViewerTvRadar.tile(
   new RainViewerTvRadar.Stamp(1,"/v2/radar/abc"),1,2,7)
   .contains("/512/7/1/2/2/1_0.png"));
  assertTrue(RadarMapRender.PIN_TEXT_SIZE>=54f);
 }

 @Test public void ecoWithoutBaseIsRefusedNeverDarkBlue()
     throws Exception{
  // Regressao foto Defesa Civil PR 2027-01-01 15:29: eco
  // RainViewer 15:10 sobre fundo azul escuro porque a base
  // satelite+relevo nao entrou e o frame sem base foi
  // aceito. Sem base, o render recusa; a lateral fica so
  // com texto e a tarja nao muda.
  Context c=RuntimeEnvironment.getApplication();
  WeatherSatelliteClient geography=new WeatherSatelliteClient(c);
  try{
   try{
    RadarMapRender.render(geography,SCOPE,(lat,lon)->40f,null,
     Collections.emptyList());
    fail("eco sem base tinha que ser recusado");
   }catch(java.io.IOException expected){
    assertTrue(expected.getMessage().contains("sem base"));
   }
   Bitmap recycled=Bitmap.createBitmap(8,8,
    Bitmap.Config.ARGB_8888);
   recycled.recycle();
   try{
    RadarMapRender.render(geography,SCOPE,(lat,lon)->40f,
     recycled,Collections.emptyList());
    fail("base reciclada tinha que ser recusada");
   }catch(java.io.IOException expected){
    assertTrue(expected.getMessage().contains("sem base"));
   }
  }finally{geography.close();}
 }
}
