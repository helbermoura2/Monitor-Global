package top.monitorglobal.tv;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

/**
 * Entrega do frame civil/chuva ao Mosaico (2026-12-16): o
 * EVENT_FRAME ia sem framePresent e o receptor descartava a
 * imagem em silencio -- meta visivel, inset preto. O Bundle tem
 * que carregar a meta inteira, e o inset tem que desenhar os
 * pixels do frame que chega (placeholder preto antes, imagem
 * depois), sem caixa preta permanente.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w1280dp-h720dp-land-hdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class CivilFrameDeliveryTest {
 private static MosaicoEventDetails frameDetails(){
  MosaicoEventDetails details=new MosaicoEventDetails();
  details.framePresent=true;
  details.frameAtEpochMs=System.currentTimeMillis()-600000L;
  details.frameSource="RAINVIEWER";
  details.frameScopeName="SP";
  details.frameScopeWest=-47.95;details.frameScopeSouth=-24.08;
  details.frameScopeEast=-46.35;details.frameScopeNorth=-22.92;
  // Credito novo sem o radar antigo (Helber, 2026-12-22).
  details.frameCredit="RainViewer · rainviewer.com · cobertura parcial possível";
  return details;
 }

 @Test public void eventFrameBundleCarriesWholeMeta(){
  MosaicoFrameCodec.Encoded encoded=new MosaicoFrameCodec.Encoded(
   new byte[]{1,2,3},512,384);
  Bundle data=MosaicoSinkClient.frameBundle(
   "civil-1",frameDetails(),encoded);
  // Sem este flag o receptor trata a meta como ausencia e joga
  // a imagem fora: era o inset preto com meta visivel.
  assertTrue(data.getBoolean("framePresent",false));
  assertEquals("civil-1",data.getString("eventId"));
  assertEquals("RAINVIEWER",data.getString("frameSource"));
  assertEquals("SP",data.getString("frameScopeName"));
  assertTrue(data.getLong("frameAtEpochMs")>0);
  assertEquals("image/jpeg",data.getString("frameMime"));
  assertEquals(512,data.getInt("frameWidth"));
  assertEquals(384,data.getInt("frameHeight"));
  assertEquals(3,data.getByteArray("frameBytes").length);
 }

 @Test public void civilInsetDrawsDeliveredFramePixels(){
  long now=System.currentTimeMillis();
  MosaicoEventDetails details=frameDetails();
  ArgosBannerConfig config=new ArgosBannerConfig.Builder()
   .effectsMode(ArgosBannerConfig.EffectsMode.OFF)
   .mapSpace(254).weatherMapEnabled(true).mapRightEdge(948f)
   .build();
  ArgosTarja.MapFrameData placeholder=new ArgosTarja.MapFrameData(
   null,details.frameAtEpochMs,details.frameSource,"SP",
   details.frameScopeWest,details.frameScopeSouth,
   details.frameScopeEast,details.frameScopeNorth,
   details.frameCredit,false);
  ArgosTarja.Handle handle=ArgosTarja.civil(
   RuntimeEnvironment.getApplication(),
   new ArgosTarja.CivilData("Defesa Civil Estadual de São Paulo",
    "Chuva forte em Salto, Itu e Cabreuva.","Extreme",
    "Sedes na área CAP: Itu/SP +3",now-300000L,now+1800000L),
   false,false,false,30000L,config,placeholder);
  View view=handle.view();
  // Harness como na TV: a tarja vive anexada a uma janela overlay
  // (Banner.wm.addView) e o host e um FrameLayout com a view
  // MATCH_PARENT. Solta e sem measure, a filha media 0x0 e o inset
  // nunca desenhava -- placeholder "preto" passava trivialmente e o
  // frame entregue tambem dava zero pixel. Anexa, measure EXACTLY,
  // layout e idle, como os renders que passam (RainStripTest).
  android.content.Context context=RuntimeEnvironment.getApplication();
  org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);
  android.view.WindowManager wm=(android.view.WindowManager)
   context.getSystemService(android.content.Context.WINDOW_SERVICE);
  android.view.WindowManager.LayoutParams params=
   new android.view.WindowManager.LayoutParams(960,380,
    android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
    android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
     |android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
    android.graphics.PixelFormat.TRANSLUCENT);
  params.gravity=android.view.Gravity.TOP|android.view.Gravity.START;
  wm.addView(view,params);
  Bitmap image=Bitmap.createBitmap(256,192,Bitmap.Config.ARGB_8888);
  image.eraseColor(Color.MAGENTA);
  try{
   view.measure(View.MeasureSpec.makeMeasureSpec(960,View.MeasureSpec.EXACTLY),
    View.MeasureSpec.makeMeasureSpec(380,View.MeasureSpec.EXACTLY));
   view.layout(0,0,960,380);
   handle.startPresentation(android.os.SystemClock.uptimeMillis()-1200L,false);
   handle.setReveal(1f);
   org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
   // Desenha a tarja (filha do host) direto, como os renders de
   // pixel que passam (TvBroadcastInfoViewTest,
   // OfficialArgosLowerThirdTest): o host so posiciona/revela, quem
   // desenha o inset e a TvBroadcastInfoView.
   View row=((android.view.ViewGroup)view).getChildAt(0);
   Bitmap before=render(row);
   try{
    assertEquals("placeholder sem imagem: inset preto",
     0,magentaPixels(before));
   }finally{before.recycle();}
   assertTrue(handle.setMapFrame(new ArgosTarja.MapFrameData(
    image,details.frameAtEpochMs,"RADAR","SP",
    details.frameScopeWest,details.frameScopeSouth,
    details.frameScopeEast,details.frameScopeNorth,
    details.frameCredit,false)));
   // O fade da imagem do inset comeca transparente no primeiro
   // desenho do frame novo (imageReadyAt e marcado nesse draw;
   // licão da Fase 3 rodada 2): desenha uma vez para armar o fade,
   // avanca o relogio alem dele (400 ms no FULL) e so entao mede.
   // Avancar antes do primeiro desenho nao adianta: o fade
   // comecaria no render medido.
   Bitmap warm=render(row);warm.recycle();
   org.robolectric.shadows.ShadowSystemClock.advanceBy(
    java.time.Duration.ofMillis(1000));
   org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
   Bitmap after=render(row);
   try{
    int magenta=magentaPixels(after);
    assertTrue("frame entregue desenha pixels no inset (magenta="
     +magenta+", tarja="+row.getWidth()+"x"+row.getHeight()+")",
     magenta>5000);
   }finally{after.recycle();}
  }finally{
   image.recycle();handle.stop();wm.removeView(view);
  }
 }

 @Test public void civilDetailsCarryMunicipalitiesAndInstructions()
    throws Exception{
  long now=System.currentTimeMillis();
  org.json.JSONObject root=new org.json.JSONObject()
   .put("version",1).put("source",DefesaCivilBr.SOURCE)
   .put("scope","BRASIL").put("total",1)
   .put("checkedAt",now).put("updatedAt",now)
   .put("alerts",new org.json.JSONArray().put(new org.json.JSONObject()
    .put("id","204096/2026").put("issuer","Defesa Civil Estadual De São Paulo")
    .put("message","Chuva forte em Salto, Itu e Cabreuva.")
    .put("area","Sedes na área CAP: Araçariguama/SP, Cabreúva/SP, Indaiatuba/SP, Itu/SP +3")
    .put("severity","Extreme").put("sent",now-300000L)
    .put("expires",now+1800000L)
    .put("municipalities",new org.json.JSONArray()
     .put("Araçariguama").put("Cabreúva").put("Indaiatuba")
     .put("Itu").put("Salto").put("Itu"))
    .put("safetyInstructions","Evite áreas alagadas. Abrigue-se!")));
  DefesaCivilBr parsed=DefesaCivilBr.parse(root,now);
  assertEquals(1,parsed.alerts.size());
  DefesaCivilBr.Notice national=parsed.alerts.get(0);
  assertEquals(java.util.Arrays.asList(
   "Araçariguama","Cabreúva","Indaiatuba","Itu","Salto"),
   national.municipalities);
  assertEquals("Evite áreas alagadas. Abrigue-se!",
   national.safetyInstructions);
  DefesaCivilSp.Notice notice=new DefesaCivilSp.Notice(
   national.id,national.issuer,national.message,national.severity,
   national.sent,national.expires,national.area,
   national.municipalities,national.safetyInstructions);
  MosaicoEventDetails details=
   MosaicoEventDetails.civil(notice,false,false,false,now).sanitized();
  assertEquals(national.municipalities,details.municipalities);
  assertEquals(national.safetyInstructions,details.safetyInstructions);
 }

 private static Bitmap render(View view){
  Bitmap bitmap=Bitmap.createBitmap(960,380,Bitmap.Config.ARGB_8888);
  view.draw(new Canvas(bitmap));
  return bitmap;
 }
 private static int magentaPixels(Bitmap bitmap){
  int count=0;
  for(int y=40;y<190;y++)for(int x=760;x<940;x++){
   int pixel=bitmap.getPixel(x,y);
   if(Color.red(pixel)>200&&Color.green(pixel)<80
      &&Color.blue(pixel)>200)count++;
  }
  return count;
 }
}
