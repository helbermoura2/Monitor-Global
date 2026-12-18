package top.monitorglobal.tv;

import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;
import android.widget.FrameLayout;
import java.io.*;
import java.time.Duration;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w1280dp-h720dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class BannerOpeningTest {
 private Context c;
 @Before public void setup(){org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofSeconds(60));c=RuntimeEnvironment.getApplication();Prefs.get(c).edit().clear().commit();OfficialArgosLogo.prepare(c);}
 static TvEffectsController policy(View v){return v instanceof NewsBannerView?((NewsBannerView)v).effects:v instanceof BrazilNationalBannerView?((BrazilNationalBannerView)v).effects:((TvBroadcastInfoView)v).effects;}
 static Bitmap scene(Context context,View row,long elapsed){
  int h=row instanceof BrazilNationalBannerView?(int)BrazilNationalBannerView.HEIGHT:126+(row instanceof TvBroadcastInfoView?((TvBroadcastInfoView)row).mapSpace:Banner.insetDp(context));
  BannerRevealLayout host=new BannerRevealLayout(context);host.addView(row,new FrameLayout.LayoutParams(-1,-1));host.configure(policy(row),20000);host.reveal(1);
  host.measure(View.MeasureSpec.makeMeasureSpec(960,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));host.layout(0,0,960,h);
  long when=SystemClock.uptimeMillis()-elapsed;host.startPresentation(when);
  if(row instanceof NewsBannerView)((NewsBannerView)row).startPresentation(when,true);else if(row instanceof BrazilNationalBannerView)((BrazilNationalBannerView)row).startPresentation(when,true);else ((TvBroadcastInfoView)row).startPresentation(when+host.openingLead(),true);
  Bitmap b=Bitmap.createBitmap(960,h,Bitmap.Config.ARGB_8888);host.draw(new Canvas(b));host.removeAllViews();return b;
 }
 @Test public void allRequestedHeadlinesAreExplicit(){
  assertEquals("CHUVA",BannerOpening.title(TvEffectsController.EffectsCategory.RAIN));
  assertEquals("SISMO NO BRASIL",BannerOpening.title(TvEffectsController.EffectsCategory.BRAZIL));
  assertEquals("SISMO REGIONAL",BannerOpening.title(TvEffectsController.EffectsCategory.REGIONAL));
  assertEquals("TEMPERATURA",BannerOpening.title(TvEffectsController.EffectsCategory.WEATHER));
  assertEquals("RESUMO DIÁRIO",BannerOpening.title(TvEffectsController.EffectsCategory.SUMMARY));
  assertEquals("TSUNAMI",BannerOpening.title(TvEffectsController.EffectsCategory.TSUNAMI));
  assertEquals("COTAÇÕES",BannerOpening.title(TvEffectsController.EffectsCategory.MARKET));
 }
 @Test public void fullOpeningTitleIsCenteredOnTheTvCanvas(){
  BannerOpening opening=new BannerOpening(new TvEffectsController(TvEffectsController.EffectsCategory.CIVIL,false,TvEffectsPrefs.selected(c)),
    15000,"ALERTA SEVERO","AO VIVO");
  Bitmap image=Bitmap.createBitmap(960,126,Bitmap.Config.ARGB_8888);
  try{
   opening.draw(new Canvas(image),1400,126);
   int left=960,right=-1;
   for(int y=36;y<90;y++)for(int x=100;x<800;x++){
    int pixel=image.getPixel(x,y);
    if(Math.max(Color.red(pixel),Math.max(Color.green(pixel),Color.blue(pixel)))>220){
     left=Math.min(left,x);right=Math.max(right,x);
    }
   }
   assertTrue("Opening title rendered",right>left);
   assertEquals(480f,(left+right)/2f,3f);
  }finally{opening.stop();image.recycle();}
 }
 @Test public void openerNeverDrawsTheDataUnderItAndWipeHasDisjointPixels(){
  class Data extends View {int draws;final Paint p=new Paint();Data(){super(c);}protected void onDraw(Canvas canvas){draws++;canvas.drawColor(Color.MAGENTA);}}
  TvEffectsController effects=new TvEffectsController(TvEffectsController.EffectsCategory.RAIN,false,TvEffectsPrefs.selected(c));
  Data data=new Data();BannerRevealLayout host=new BannerRevealLayout(c);host.addView(data,new FrameLayout.LayoutParams(-1,-1));host.configure(effects,12000);host.reveal(1);
  int h=126+Banner.insetDp(c);host.measure(View.MeasureSpec.makeMeasureSpec(960,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));host.layout(0,0,960,h);
  Bitmap b=Bitmap.createBitmap(960,h,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(b);
  try{
   host.startPresentation(SystemClock.uptimeMillis()-1200);host.draw(canvas);assertEquals("no normal banner is rendered beneath the opening",0,data.draws);
   host.startPresentation(SystemClock.uptimeMillis()-2975);b.eraseColor(Color.TRANSPARENT);host.draw(canvas);assertEquals(1,data.draws);
   assertEquals("left of wipe is ONLY data",Color.MAGENTA,b.getPixel(100,Banner.insetDp(c)+60));
   assertNotEquals("right of wipe is ONLY opening",Color.MAGENTA,b.getPixel(800,Banner.insetDp(c)+60));
   host.startPresentation(SystemClock.uptimeMillis()-3350);b.eraseColor(Color.TRANSPARENT);host.draw(canvas);assertEquals(Color.MAGENTA,b.getPixel(800,Banner.insetDp(c)+60));
  }finally{b.recycle();}
 }
 @Test public void weatherIconLoopsPremiumInFullInsideItsSlot(){
  WeatherForecast.Summary weather=new WeatherForecast.Summary(
   "28°C","Chuva","Vento 11 km/h","Umidade 60%","Modelo horário",
   System.currentTimeMillis()+600000,false,"28°C","29°C","60%","11 km/h","19 km/h","Rain");
  TvBroadcastInfoView row=TvBroadcastInfoView.weather(c,null,weather,false);
  Bitmap moving=scene(c,row,3750), settled=scene(c,row,4400), later=scene(c,row,5000);
  try{
   int changes=0,loopChanges=0;
   for(int y=row.mapSpace+35;y<row.mapSpace+76;y++)for(int x=246;x<285;x++){
    if(moving.getPixel(x,y)!=settled.getPixel(x,y))changes++;
    if(settled.getPixel(x,y)!=later.getPixel(x,y))loopChanges++;
   }
   assertTrue("visible weather icon must move after the opening",changes>25);
   // FULL premium loop (demo aprovada): the hero keeps moving gently
   // inside its box instead of freezing after the entrance.
   assertTrue("FULL icon keeps looping inside its slot",loopChanges>0);
   // Containment: nothing of the icon leaks outside its slot.
   for(int y=row.mapSpace+35;y<row.mapSpace+76;y++)
    for(int x:new int[]{240,241,242,243,244,245,282,283,284,285,286,287,288,289})
     assertEquals("icon movement stays inside its slot",
      settled.getPixel(x,y),later.getPixel(x,y));
  }finally{moving.recycle();settled.recycle();later.recycle();}
 }
 @Test public void urgentAndShortPresentationsNeverWaitForOpening(){
  TvEffectsController urgent=new TvEffectsController(TvEffectsController.EffectsCategory.TSUNAMI,false,TvEffectsPrefs.selected(c));
  Alert bulletin=new Alert("test","tsunami","","","","warning",0,0,false);
  assertTrue(NewsBannerView.urgentTsunami(bulletin));
  urgent.disableOpening();
  assertFalse(new BannerOpening(urgent,15000).visible(500));
  TvEffectsController routine=new TvEffectsController(TvEffectsController.EffectsCategory.TSUNAMI,false,TvEffectsPrefs.selected(c));
  assertTrue(new BannerOpening(routine,15000).visible(500));
  TvEffectsController rain=new TvEffectsController(TvEffectsController.EffectsCategory.RAIN,false,TvEffectsPrefs.selected(c));
  assertFalse(new BannerOpening(rain,3000).visible(500));rain.disableOpening();assertFalse(new BannerOpening(rain,12000).visible(500));
  TvEffectsPrefs.select(c,TvEffectsController.EffectsMode.OFF);assertFalse(new BannerOpening(new TvEffectsController(TvEffectsController.EffectsCategory.MARKET,false,TvEffectsPrefs.selected(c)),12000).visible(500));
 }
 @Test public void fullAndSoftHaveOneFiniteOpeningAndDoNotRestart(){
  for(TvEffectsController.EffectsMode mode:new TvEffectsController.EffectsMode[]{TvEffectsController.EffectsMode.FULL,TvEffectsController.EffectsMode.SOFT}){
   TvEffectsPrefs.select(c,mode);BannerOpening intro=new BannerOpening(new TvEffectsController(TvEffectsController.EffectsCategory.WEATHER,false,TvEffectsPrefs.selected(c)),15000);
   assertTrue(intro.visible(100));assertFalse(intro.visible(intro.duration()));assertFalse(intro.visible(8000));assertEquals(1,intro.contentFraction(intro.duration()),0);intro.stop();assertFalse(intro.visible(100));
  }
 }
 @Test public void mapWaitsForTheStripOnEntryAndRetractsBeforeItOnExit(){
  assertEquals(0f,BannerRevealLayout.mapProgress(.2f,false),0f);
  assertEquals(1f,BannerRevealLayout.mapProgress(1f,false),0f);
  assertTrue(BannerRevealLayout.mapProgress(.6f,false)>0f);
  assertTrue(BannerRevealLayout.mapProgress(.6f,false)<1f);
  assertEquals(1f,BannerRevealLayout.mapProgress(1f,true),0f);
  assertEquals(0f,BannerRevealLayout.mapProgress(.4f,true),0f);
 }
 @Test public void exportActualOpeningFramesForAllRequestedEvents()throws Exception{
  for(TvEffectsController.EffectsCategory category:new TvEffectsController.EffectsCategory[]{TvEffectsController.EffectsCategory.GLOBAL_M6,TvEffectsController.EffectsCategory.RAIN,TvEffectsController.EffectsCategory.BRAZIL,TvEffectsController.EffectsCategory.REGIONAL,TvEffectsController.EffectsCategory.WEATHER,TvEffectsController.EffectsCategory.MARKET}){
   for(int frame=0;frame<45;frame++){
    View row=TvEffectsDemo.create(c,category);Bitmap b=scene(c,row,frame*100L);
    try(FileOutputStream out=new FileOutputStream(String.format(java.util.Locale.ROOT,"/tmp/monitor-tv-banner-opening-%s-%03d.png",category,frame))){assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,out));}finally{b.recycle();}
   }
  }
 }

 @Test public void everyEventHasItsOwnEntranceVariant(){
  assertEquals(BannerOpening.Variant.BREAKING,BannerOpening.variant(TvEffectsController.EffectsCategory.GLOBAL_M6,"BREAKING NEWS"));
  assertEquals(BannerOpening.Variant.BRAZIL,BannerOpening.variant(TvEffectsController.EffectsCategory.BRAZIL,"SISMO NO BRASIL"));
  assertEquals(BannerOpening.Variant.REGIONAL,BannerOpening.variant(TvEffectsController.EffectsCategory.REGIONAL,"SISMO REGIONAL"));
  assertEquals(BannerOpening.Variant.TSUNAMI,BannerOpening.variant(TvEffectsController.EffectsCategory.TSUNAMI,"TSUNAMI"));
  assertEquals(BannerOpening.Variant.WEATHER,BannerOpening.variant(TvEffectsController.EffectsCategory.WEATHER,"TEMPERATURA"));
  assertEquals(BannerOpening.Variant.RAIN,BannerOpening.variant(TvEffectsController.EffectsCategory.RAIN,"CHUVA"));
  assertEquals(BannerOpening.Variant.MARKET,BannerOpening.variant(TvEffectsController.EffectsCategory.MARKET,"COTAÇÕES"));
  assertEquals(BannerOpening.Variant.SUMMARY,BannerOpening.variant(TvEffectsController.EffectsCategory.SUMMARY,"RESUMO DIÁRIO"));
  assertEquals(BannerOpening.Variant.SATELLITE,BannerOpening.variant(TvEffectsController.EffectsCategory.SATELLITE,"SATÉLITE"));
  assertEquals(BannerOpening.Variant.VOICE,BannerOpening.variant(TvEffectsController.EffectsCategory.VOICE,"CONSULTA POR VOZ"));
  assertEquals(BannerOpening.Variant.HAIL,BannerOpening.variant(TvEffectsController.EffectsCategory.VOICE,"POSSIBILIDADE DE GRANIZO"));
  assertEquals(BannerOpening.Variant.SEVERE_POTENTIAL,BannerOpening.variant(TvEffectsController.EffectsCategory.VOICE,"POTENCIAL SEVERO"));
  assertEquals(BannerOpening.Variant.BULLETIN,BannerOpening.variant(TvEffectsController.EffectsCategory.VOICE,"BOLETIM DO TEMPO"));
  assertEquals(BannerOpening.Variant.SEVERE,BannerOpening.variant(TvEffectsController.EffectsCategory.CIVIL,"ALERTA SEVERO"));
  assertEquals(BannerOpening.Variant.EXTREME,BannerOpening.variant(TvEffectsController.EffectsCategory.CIVIL,"ALERTA EXTREMO"));
 }
 @Test public void extremeIsMuchStrongerThanSevere(){
  assertTrue(BannerOpening.intensity(BannerOpening.Variant.EXTREME)>
   BannerOpening.intensity(BannerOpening.Variant.SEVERE));
  assertNotEquals(BannerOpening.accent(BannerOpening.Variant.EXTREME),
   BannerOpening.accent(BannerOpening.Variant.SEVERE));
  // Fundo limpo, movimento nas letras (demo v3): EXTREMO entra da
  // esquerda e pisca duas vezes ao assentar; SEVERO sobe de baixo
  // pra cima, macio, sem piscar nunca.
  assertEquals(-1,BannerOpening.letterDirection(BannerOpening.Variant.EXTREME));
  assertEquals(0,BannerOpening.letterDirection(BannerOpening.Variant.SEVERE));
  assertEquals(0,BannerOpening.letterDirection(BannerOpening.Variant.MARKET));
  assertEquals(1,BannerOpening.letterDirection(BannerOpening.Variant.TSUNAMI));
  assertTrue("extremo pisca ao assentar",
   BannerOpening.extremeBlinkAlpha(BannerOpening.Variant.EXTREME,690,true)<0.6f);
  assertTrue("segunda piscada",
   BannerOpening.extremeBlinkAlpha(BannerOpening.Variant.EXTREME,970,true)<0.6f);
  assertEquals(1f,BannerOpening.extremeBlinkAlpha(
   BannerOpening.Variant.EXTREME,1800,true),0f);
  for(long t=0;t<3350;t+=70)
   assertEquals("severo nunca pisca",1f,BannerOpening.extremeBlinkAlpha(
    BannerOpening.Variant.SEVERE,t,true),0f);
 }
 @Test public void entranceNeverDrawsOutsideTheStrip(){
  for(String headline:new String[]{"ALERTA EXTREMO","TSUNAMI","POSSIBILIDADE DE GRANIZO"}){
   TvEffectsController.EffectsCategory category=headline.startsWith("ALERTA")?TvEffectsController.EffectsCategory.CIVIL
    :headline.equals("TSUNAMI")?TvEffectsController.EffectsCategory.TSUNAMI:TvEffectsController.EffectsCategory.VOICE;
   BannerOpening opening=new BannerOpening(new TvEffectsController(category,false,TvEffectsPrefs.selected(c)),15000,headline,"AO VIVO");
   Bitmap image=Bitmap.createBitmap(960,220,Bitmap.Config.ARGB_8888);
   try{
    for(long elapsed:new long[]{350,900,1800,3000}){
     image.eraseColor(Color.TRANSPARENT);
     opening.draw(new Canvas(image),elapsed,126);
     for(int y=0;y<220;y++)for(int x=0;x<960;x++){
      if(x>=8&&x<925&&y<126)continue;
      assertEquals(headline+" drew outside the strip at "+x+","+y,Color.TRANSPARENT,image.getPixel(x,y));
     }
    }
   }finally{opening.stop();image.recycle();}
  }
 }
 @Test public void entranceTimingIsUnchangedForEveryEvent(){
  for(TvEffectsController.EffectsCategory category:TvEffectsController.EffectsCategory.values()){
   TvEffectsPrefs.select(c,TvEffectsController.EffectsMode.FULL);
   BannerOpening full=new BannerOpening(new TvEffectsController(category,false,TvEffectsPrefs.selected(c)),20000);
   assertEquals(category+" FULL duration",3350,full.duration());
   assertEquals(category+" FULL seam start",2600,full.transitionStart());
   TvEffectsPrefs.select(c,TvEffectsController.EffectsMode.SOFT);
   BannerOpening soft=new BannerOpening(new TvEffectsController(category,false,TvEffectsPrefs.selected(c)),20000);
   assertEquals(category+" SOFT duration",750,soft.duration());
  }
 }

 @Test public void openingBackgroundIsCleanBehindLetters(){
  // Fundo limpo sempre (Helber, 2026-12-18): sem tint, anel, sweep,
  // motivo ou grafico atras das letras -- corpo preto OLED puro em
  // volta da chamada, extremo e severo, e COTACOES sem grafico azul
  // atras do titulo mesmo com serie real entregue ao host.
  TvEffectsPrefs.select(c,TvEffectsController.EffectsMode.FULL);
  for(String headline:new String[]{"ALERTA EXTREMO","ALERTA SEVERO"}){
   BannerOpening opening=new BannerOpening(new TvEffectsController(
    TvEffectsController.EffectsCategory.CIVIL,false,
    TvEffectsPrefs.selected(c)),15000,headline,"AO VIVO");
   Bitmap image=Bitmap.createBitmap(960,126,Bitmap.Config.ARGB_8888);
   try{
    opening.draw(new Canvas(image),1800,126);
    for(int[] point:new int[][]{{120,40},{790,40},{120,86},{790,86},{480,36}}){
     int pixel=image.getPixel(point[0],point[1]);
     assertTrue(headline+" fundo limpo em "+point[0]+","+point[1]
      +" pixel="+Integer.toHexString(pixel),
      Math.max(Color.red(pixel),Math.max(Color.green(pixel),
       Color.blue(pixel)))<40);
    }
    // Diagramacao: maior vazio entre letras e o espaco natural da
    // palavra, nunca ALERTA longe do SEVERO/EXTREMO.
    int left=960,right=-1,maxGap=0,gap=0;
    for(int x=100;x<812;x++){
     boolean ink=false;
     for(int y=38;y<90;y++){
      int pixel=image.getPixel(x,y);
      if(Math.max(Color.red(pixel),Math.max(Color.green(pixel),
       Color.blue(pixel)))>150){ink=true;break;}
     }
     if(ink){left=Math.min(left,x);right=Math.max(right,x);
      maxGap=Math.max(maxGap,gap);gap=0;}
     else if(right>=0)gap++;
    }
    assertTrue(headline+" titulo desenhado",right>left);
    assertTrue(headline+" espacamento natural, maior vazio="+maxGap,
     maxGap<45);
   }finally{opening.stop();image.recycle();}
  }
  BannerOpening market=new BannerOpening(new TvEffectsController(
   TvEffectsController.EffectsCategory.MARKET,false,
   TvEffectsPrefs.selected(c)),12000,"COTAÇÕES","AO VIVO");
  market.marketSeries(new double[]{5.1,5.2,5.15,5.3,5.25,5.4});
  Bitmap image=Bitmap.createBitmap(960,126,Bitmap.Config.ARGB_8888);
  try{
   market.draw(new Canvas(image),1800,126);
   int chartBlue=0;
   for(int y=34;y<92;y++)for(int x=40;x<812;x++){
    int pixel=image.getPixel(x,y);
    // Cor do grafico de area antigo (0xff6aa7f4), nao a do acento.
    if(Math.abs(Color.red(pixel)-0x6a)<28
     &&Math.abs(Color.green(pixel)-0xa7)<28
     &&Math.abs(Color.blue(pixel)-0xf4)<28)chartBlue++;
   }
   assertEquals("sem grafico azul atras do COTACOES",0,chartBlue);
  }finally{market.stop();image.recycle();}
 }
 @Test public void civilPlateIsOneCenteredEmblem(){
  float center=TvBroadcastInfoView.CIVIL_PLATE_CENTER_X;
  assertEquals(97f,center,0f);
  assertEquals(20f,TvBroadcastInfoView.CIVIL_ICON_SIZE,0f);
  assertEquals(center,TvBroadcastInfoView.CIVIL_ICON_X
   +TvBroadcastInfoView.CIVIL_ICON_SIZE/2f,0f);
  // Regua dividida simetrica dos dois lados do icone, mesmo centro.
  assertEquals(center,(TvBroadcastInfoView.CIVIL_RULE_LEFT
   +TvBroadcastInfoView.CIVIL_RULE_RIGHT)/2f,0f);
  assertTrue(TvBroadcastInfoView.CIVIL_RULE_LEFT<center);
  assertTrue(TvBroadcastInfoView.CIVIL_RULE_RIGHT>center);
 }
 @Test public void bodyIconSettlesExactlyAtOpeningEnd(){
  // O relogio do corpo comeca no transitionStart; lead+delay tem
  // que fechar no fim da abertura: FULL 3350, SOFT 750, OFF 0.
  TvEffectsPrefs.select(c,TvEffectsController.EffectsMode.FULL);
  BannerOpening full=new BannerOpening(new TvEffectsController(
   TvEffectsController.EffectsCategory.CIVIL,false,
   TvEffectsPrefs.selected(c)),20000,"ALERTA EXTREMO","AO VIVO");
  assertEquals(3350,full.presentationSettleMs());
  assertEquals(3350,full.transitionStart()+full.bodyIconDelayMs());
  assertEquals(750,full.bodyIconDelayMs());
  // Na revelacao completa o pulso nasce do repouso, sem meio ciclo.
  assertEquals(0f,BroadcastIcons.alertPulse(true,
   full.bodyIconDelayMs(),full.bodyIconDelayMs(),
   TvEffectsController.EffectsMode.FULL),0f);
  TvEffectsPrefs.select(c,TvEffectsController.EffectsMode.SOFT);
  BannerOpening soft=new BannerOpening(new TvEffectsController(
   TvEffectsController.EffectsCategory.CIVIL,false,
   TvEffectsPrefs.selected(c)),20000,"ALERTA SEVERO","AO VIVO");
  assertEquals(750,soft.presentationSettleMs());
  assertEquals(750,soft.transitionStart()+soft.bodyIconDelayMs());
  TvEffectsPrefs.select(c,TvEffectsController.EffectsMode.OFF);
  BannerOpening off=new BannerOpening(new TvEffectsController(
   TvEffectsController.EffectsCategory.CIVIL,false,
   TvEffectsPrefs.selected(c)),20000,"ALERTA EXTREMO","AO VIVO");
  assertFalse(off.visible(0));
  assertEquals(0,off.presentationSettleMs());
  assertEquals(0,off.bodyIconDelayMs());
 }
}
