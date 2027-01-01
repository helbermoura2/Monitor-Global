package top.monitorglobal.tv;
import android.content.Context;
import android.graphics.Bitmap;
import org.junit.Test;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import java.util.*;

/**
 * Render do eco amostrado (RadarGrid generico, tiles RainViewer).
 * O fixture NetCDF do radar antigo saiu com o cliente apagado
 * (ordem do Helber, 2026-12-22); a grade sintetica cobre o mesmo
 * escopo e mantem os asserts de geometria/transparencia/cor.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w1280dp-h720dp-land-hdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RadarMapRenderTest {
 /** Grade sobre o SUDESTE: eco forte no centro, sem dado (NaN)
  *  nas bordas e abaixo da escala fora do nucleo. */
 private static RadarGrid echoGrid(){
  int n=41;double[] lat=new double[n],lon=new double[n];
  float[] dbz=new float[n*n];
  for(int i=0;i<n;i++){lat[i]=-27+i*.25;lon[i]=-54+i*.4;}
  for(int y=0;y<n;y++)for(int x=0;x<n;x++){
   boolean edge=x==0||y==0||x==n-1||y==n-1;
   boolean core=x>=14&&x<=26&&y>=14&&y<=26;
   dbz[y*n+x]=edge?Float.NaN:core?50f:0f;
  }
  return RadarGrid.sampledGrid(lat,lon,dbz);
 }
 @Test public void sampledEchoDrawsGeographicOverlayAndUnknownCellsStayTransparent()throws Exception{
  RadarGrid grid=echoGrid();
  Context c=RuntimeEnvironment.getApplication();
  WeatherSatelliteClient geography=new WeatherSatelliteClient(c);
  Bitmap bitmap=null;
  Bitmap base=Bitmap.createBitmap(InfraredPlan.WIDTH,
   InfraredPlan.SOUTHEAST.height,Bitmap.Config.ARGB_8888);
  base.eraseColor(0xff204060);
  try{
   bitmap=RadarMapRender.render(geography,InfraredPlan.SOUTHEAST,grid::sample,base,java.util.Collections.emptyList());
   assertEquals(1024,bitmap.getWidth());
   assertEquals(InfraredPlan.SOUTHEAST.height,bitmap.getHeight());
   // Fora da grade: indisponivel, nunca zero inventado.
   assertTrue(Float.isNaN(grid.sample(90,180)));
   assertTrue(Float.isNaN(grid.sample(-16,-50)));
   assertEquals(0,android.graphics.Color.alpha(RadarMapRender.color(Float.NaN,0,0)));
   assertEquals(0,android.graphics.Color.alpha(RadarMapRender.color(0,0,0)));
   assertNotEquals(RadarMapRender.color(20,0,0),RadarMapRender.color(50,0,0));
   int colored=0;for(int y=0;y<bitmap.getHeight();y+=2)for(int x=0;x<bitmap.getWidth();x+=2){
    int rgb=bitmap.getPixel(x,y);int r=(rgb>>16)&255,g=(rgb>>8)&255,b=rgb&255;
    if(Math.max(r,Math.max(g,b))-Math.min(r,Math.min(g,b))>65)colored++;
   }
   assertTrue("Observed radar echoes visible",colored>50);
  }finally{if(bitmap!=null)bitmap.recycle();base.recycle();geography.close();}
 }
 @Test public void rainViewerFrameKeepsOwnIdentityAndValidity(){
  long now=System.currentTimeMillis();
  WeatherSatelliteClient.Frame frame=WeatherSatelliteClient.Frame.rainViewer(
   Bitmap.createBitmap(16,16,Bitmap.Config.ARGB_8888),now-600000L,
   InfraredPlan.SOUTHEAST);
  try{
   assertTrue(frame.isRadar());
   assertTrue(frame.isRainViewer());
   assertEquals("RAINVIEWER",frame.radarSource());
   assertTrue(frame.credit().contains("RainViewer"));
   assertTrue(frame.validAt(now));
   assertFalse(frame.validAt(now+61*60000L));
   assertFalse(frame.validAt(now-11*60000L));
  }finally{frame.close();}
 }
}
