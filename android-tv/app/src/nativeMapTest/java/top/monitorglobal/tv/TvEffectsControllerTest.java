package top.monitorglobal.tv;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.os.*;
import android.view.View;
import android.widget.FrameLayout;
import java.io.*;
import java.time.Duration;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowSettings;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w1280dp-h720dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class TvEffectsControllerTest {
 private Context c;
 @Before public void setup(){org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofSeconds(30));c=RuntimeEnvironment.getApplication();Prefs.get(c).edit().clear().putBoolean("sound",false).commit();ShadowSettings.setCanDrawOverlays(true);}
 private TvEffectsController policy(View v){return v instanceof NewsBannerView?((NewsBannerView)v).effects:v instanceof BrazilNationalBannerView?((BrazilNationalBannerView)v).effects:((TvBroadcastInfoView)v).effects;}
 private void start(View v,long elapsed){long when=SystemClock.uptimeMillis()-elapsed;if(v instanceof NewsBannerView)((NewsBannerView)v).startPresentation(when,true);else if(v instanceof BrazilNationalBannerView)((BrazilNationalBannerView)v).startPresentation(when,true);else ((TvBroadcastInfoView)v).startPresentation(when,true);}
 // Brasil tambem ocupa HEIGHT+mapSpace (a view escala o corpo
 // para HEIGHT+mapSpace e translada mapSpace quando o mapa fica
 // acima): renderizar so HEIGHT comprimia o corpo para baixo da
 // faixa varrida e o corpo vivo do Brasil nunca era amostrado.
 private int height(View v){return v instanceof BrazilNationalBannerView?(int)BrazilNationalBannerView.HEIGHT+((BrazilNationalBannerView)v).mapSpace:126+(v instanceof TvBroadcastInfoView?((TvBroadcastInfoView)v).mapSpace:Banner.insetDp(c));}
 private Bitmap render(View v,long elapsed){v.layout(0,0,960,height(v));start(v,elapsed);Bitmap b=Bitmap.createBitmap(960,height(v),Bitmap.Config.ARGB_8888);v.draw(new Canvas(b));return b;}
 private void export(Bitmap b,String name)throws Exception{try(FileOutputStream out=new FileOutputStream("/tmp/monitor-tv-banner-effects-"+name+".png")){assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,out));}}
 private Bitmap exit(View v){BannerRevealLayout host=new BannerRevealLayout(c);host.addView(v,new FrameLayout.LayoutParams(-1,-1));host.configure(policy(v));host.exiting();host.reveal(.25f);host.measure(View.MeasureSpec.makeMeasureSpec(960,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height(v),View.MeasureSpec.EXACTLY));host.layout(0,0,960,height(v));start(v,TvEffectsDemo.duration(policy(v).category)-100);Bitmap b=Bitmap.createBitmap(960,height(v),Bitmap.Config.ARGB_8888);host.draw(new Canvas(b));host.removeAllViews();return b;}
 @Test public void modesPersistAndReplaysDowngradeWithoutChangingUserChoice(){
  for(TvEffectsController.EffectsMode m:TvEffectsController.EffectsMode.values()){
   TvEffectsPrefs.select(c,m);assertEquals(m,TvEffectsPrefs.selected(c.getApplicationContext()));
   TvEffectsController live=new TvEffectsController(TvEffectsController.EffectsCategory.BRAZIL,false,TvEffectsPrefs.selected(c)),replay=new TvEffectsController(TvEffectsController.EffectsCategory.BRAZIL,true,TvEffectsPrefs.selected(c));
   assertEquals(m,live.mode());assertEquals(m==TvEffectsController.EffectsMode.FULL?TvEffectsController.EffectsMode.SOFT:m,replay.mode());
   // Abertura do replay continua SOFT; o CORPO fica no modo
   // escolhido (FULL continuo), sem parar depois de um gesto.
   assertEquals(m,live.bodyMode());assertEquals(m,replay.bodyMode());
   live.start(100);assertEquals(50,live.elapsed(150));live.stop();assertFalse(live.animated());live.start(200);assertEquals(m,live.mode());
  }
 }
 @Test public void systemReductionOverridesEveryCategoryAndM6Switch()throws Exception{
  java.lang.reflect.Method scale=ValueAnimator.class.getDeclaredMethod("setDurationScale",float.class);scale.setAccessible(true);
  scale.invoke(null,0f);
  try{for(TvEffectsController.EffectsCategory category:TvEffectsController.EffectsCategory.values()){
   View v=TvEffectsDemo.create(c,category);assertFalse(policy(v).animated());assertEquals(255,policy(v).opacity(0));assertEquals(0,policy(v).entranceMs());
   Bitmap a=render(v,100),b=render(v,500);
   try{assertTrue("reduced-motion frame remains static: "+category,a.sameAs(b));export(a,category+"-SYSTEM-REDUCED");}finally{a.recycle();b.recycle();}
  }}finally{scale.invoke(null,1f);}
 }
 @Test public void allTenLayoutsHaveFullSoftOffProofAtEntryMiddleAndExit()throws Exception{
  for(TvEffectsController.EffectsMode mode:TvEffectsController.EffectsMode.values()){
   TvEffectsPrefs.select(c,mode);
   for(TvEffectsController.EffectsCategory category:TvEffectsController.EffectsCategory.values()){
    View v=TvEffectsDemo.create(c,category);String description=v.getContentDescription().toString();
    assertTrue("fixtures are explicitly fictitious",description.toUpperCase(java.util.Locale.ROOT).contains("SIMULA" )||description.toUpperCase(java.util.Locale.ROOT).contains("FICT"));
    for(long at:new long[]{100,8000,TvEffectsDemo.duration(category)-100}){
     Bitmap b=at==TvEffectsDemo.duration(category)-100?exit(v):render(v,at);try{export(b,category+"-"+mode+"-"+at);}finally{b.recycle();}
    }
   }
  }
 }
 @Test public void brazilHostDoesNotCropFooterAtEitherPositionOrMode()throws Exception{
  for(boolean top:new boolean[]{true,false})for(TvEffectsController.EffectsMode mode:TvEffectsController.EffectsMode.values())for(int model:new int[]{1,2}){
   Prefs.get(c).edit().putBoolean("themeTop",top).putInt(BrazilNationalBannerView.PREF_MODEL,model).commit();TvEffectsPrefs.select(c,mode);
   Alert brazilQuake=TvEffectsDemo.quake(true,false);BrazilNationalBannerView v=new BrazilNationalBannerView(c,brazilQuake,true,false,TvBannerHost.config(c,brazilQuake));
   BannerRevealLayout host=new BannerRevealLayout(c,TvBannerHost.config(c));host.setPadding(0,12,0,12);host.addView(v,new FrameLayout.LayoutParams(-1,-1));host.configure(v.effects);host.reveal(mode==TvEffectsController.EffectsMode.OFF?0:.6f);
   // Brazil now has the exact same 180-unit map viewport as regional and satellite.
   // Keep the host test realistic: the footer sits below the inset in bottom mode.
   int height=150+v.mapSpace;
   host.measure(View.MeasureSpec.makeMeasureSpec(960,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));host.layout(0,0,960,height);v.startPresentation(SystemClock.uptimeMillis()-1000,true);
   Bitmap image=Bitmap.createBitmap(960,height,Bitmap.Config.ARGB_8888);try{host.draw(new Canvas(image));int footerY=130+(top?0:v.mapSpace);assertTrue("Brazil footer remains visible while the host moves",Color.alpha(image.getPixel(400,footerY))>100);export(image,"BRAZIL-host-"+mode+"-"+model+"-"+top);}finally{image.recycle();}
  }
 }
 @Test public void civilStripUsesBreakingNewsTimingAndRespectsMotionSettings(){
  for(TvEffectsController.EffectsMode mode:TvEffectsController.EffectsMode.values()){
   TvEffectsPrefs.select(c,mode);
   BannerOpening global=new BannerOpening(new TvEffectsController(TvEffectsController.EffectsCategory.GLOBAL_M6,false,TvEffectsPrefs.selected(c)),15000);
   BannerOpening civil=new BannerOpening(new TvEffectsController(TvEffectsController.EffectsCategory.CIVIL,false,TvEffectsPrefs.selected(c)),15000);
   assertEquals(global.duration(),civil.duration());
   assertEquals(global.transitionStart(),civil.transitionStart());
   assertEquals(global.standard(),civil.standard());
   assertEquals(mode!=TvEffectsController.EffectsMode.OFF,civil.visible(0));
  }
 }
 @Test public void noFabricatedWeatherAndNoNewPriceCounters(){
  assertFalse(TvEffectsController.wet(null));assertFalse(TvEffectsController.storm(null,null));
  TvEffectsPrefs.select(c,TvEffectsController.EffectsMode.OFF);
  TvBroadcastInfoView missing=TvBroadcastInfoView.market(c,null,null,false,TvBannerHost.config(c));
  assertTrue(missing.getContentDescription().toString().contains("sem cotação confirmada"));
  assertEquals(255,missing.effects.imageOpacity(0));assertEquals(15000,TvEffectsDemo.duration(TvEffectsController.EffectsCategory.REGIONAL));assertEquals(6000,BannerTimeline.SUMMARY_PAGE_MS);
 }
 @Test public void hiddenBannerCannotResurrectFromAnOldExitCallback(){
  for(TvEffectsController.EffectsMode mode:TvEffectsController.EffectsMode.values()){
   TvEffectsPrefs.select(c,mode);Banner banner=new Banner(c);assertTrue(banner.showEffectsDemo(TvEffectsController.EffectsCategory.BRAZIL));banner.forceHide();
   Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(25));assertNull(banner.activeView());
  }
 }
 @Test public void simulationSequenceCanBeCancelledWithoutStoppingMonitoring()throws Exception{
  MonitorService service=Robolectric.buildService(MonitorService.class).create().get();
  try{
   Prefs.get(service).edit().putBoolean("enabled",false).commit();
   service.onStartCommand(new android.content.Intent().setAction(MonitorService.TEST+"_EFFECTS"),0,1);
   java.lang.reflect.Field tasks=MonitorService.class.getDeclaredField("demoTasks");tasks.setAccessible(true);
   // One task per category, the icon fixtures (tempestade, granizo,
   // extremo) plus the final sequence-completion task.
   assertEquals(TvEffectsController.EffectsCategory.values().length
    +TvEffectsDemo.ICON_FIXTURES+1,((java.util.List<?>)tasks.get(service)).size());
   service.onStartCommand(new android.content.Intent().setAction(MonitorService.TEST+"_EFFECTS_CANCEL"),0,2);
   assertTrue(((java.util.List<?>)tasks.get(service)).isEmpty());
   assertFalse(Prefs.get(service).getBoolean("enabled",false));
  }finally{service.onDestroy();}
 }
 @Test public void settledInformationKeepsTheSameLayoutAcrossModes(){
  for(TvEffectsController.EffectsCategory category:TvEffectsController.EffectsCategory.values()){
   // Sample the tsunami page before its crossfade into the next bulletin page.
   long settled=category==TvEffectsController.EffectsCategory.TSUNAMI?BannerTimeline.PAGE_MS-200:8000;
   // Instante fixo (meio do minuto/dia em Sao Paulo) para baseline,
   // FULL e SOFT: hora/data do corpo vem do issuedAt do fixture e
   // nao pode virar entre renderizacoes (flake TSUNAMI/SOFT).
   long fixtureNow=1797964230000L;
   TvEffectsPrefs.select(c,TvEffectsController.EffectsMode.OFF);Bitmap baseline=render(TvEffectsDemo.create(c,category,fixtureNow),settled);
   try{for(TvEffectsController.EffectsMode mode:new TvEffectsController.EffectsMode[]{TvEffectsController.EffectsMode.FULL,TvEffectsController.EffectsMode.SOFT}){
    TvEffectsPrefs.select(c,mode);Bitmap next=render(TvEffectsDemo.create(c,category,fixtureNow),settled);
    try{int top=category==TvEffectsController.EffectsCategory.MARKET||category==TvEffectsController.EffectsCategory.VOICE||category==TvEffectsController.EffectsCategory.CIVIL?31:Banner.insetDp(c)+31;
     int bottom=Math.min(top+60,Math.min(baseline.getHeight(),next.getHeight()));
     int heroDifferences=0;
     for(int y=top;y<bottom;y++)for(int x=category==TvEffectsController.EffectsCategory.BRAZIL?272:223;x<812;x++){
      // Tarjas vivas: hero icon, market percent pills (bobbing in
      // the real direction) and the live chart endpoint intentionally
      // animate in FULL/SOFT and rest in OFF; those boxes are the
      // only allowed differences. Every other settled pixel keeps
      // the exact same layout across modes.
      // Fundo limpo (Helber, 2026-12-18): o grafico de cotacoes
      // saiu de tras dos numeros e vive em painel proprio sob
      // status/pilula (y78-91 no corpo); a caixa permitida do
      // endpoint acompanha o painel novo, ate o fim da faixa
      // escaneada (top+60). Intencao identica: so pilula e ponta
      // viva do grafico podem diferir; layout fora disso exato.
      // Pilula MARKET: topo real = baseline69-tamanho25+2-balanco1,6
      // = 44,4 (top+13,4); a caixa permitida cobre a pilula inteira
      // balancando, sem afrouxar o resto do layout assentado.
      boolean heroBox=category==TvEffectsController.EffectsCategory.WEATHER
       &&x>=246&&x<286&&y>=top+5&&y<top+46
       ||category==TvEffectsController.EffectsCategory.MARKET
       &&((x>=336&&x<488&&y>=top+13&&y<top+60)
        ||(x>=468&&x<488&&y>=top+7&&y<top+60)
        ||(x>=709&&y>=top+13&&y<top+60));
      if(heroBox){if(baseline.getPixel(x,y)!=next.getPixel(x,y))heroDifferences++;continue;}
      // Sismo vivo premium (2026-12-18): em FULL o corpo sismico
      // continua animado depois de assentado -- onda discreta de
      // brilho NOS glifos do headline (fundo limpo atras das
      // letras, sem efeito atras), bandeira respirando com
      // moldura pulsando e ponto do MMI EST. pulsando. Layout
      // (posicao/texto) nao muda: fora da caixa da bandeira/MMI
      // a diferenca e so a onda nas letras (delta <=40 por
      // canal; deslocamento de glifo daria delta cheio). SOFT
      // repousa depois de um gesto e segue pixel-identico ao OFF.
      boolean seismic=category==TvEffectsController.EffectsCategory.GLOBAL_M6
       ||category==TvEffectsController.EffectsCategory.BRAZIL
       ||category==TvEffectsController.EffectsCategory.REGIONAL
       ||category==TvEffectsController.EffectsCategory.TSUNAMI
       ||category==TvEffectsController.EffectsCategory.SUMMARY;
      int stripY=y-top+31;
      boolean living=seismic
       &&mode==TvEffectsController.EffectsMode.FULL
       &&stripY>=36&&stripY<=90;
      if(living&&x>=300&&x<600&&stripY>=48){
       if(baseline.getPixel(x,y)!=next.getPixel(x,y))heroDifferences++;
       continue;
      }
      if(living){
       int before=baseline.getPixel(x,y),after=next.getPixel(x,y);
       if(before!=after)heroDifferences++;
       assertTrue("settled seismic layout, living letters only: "
        +category+" / "+mode+" at "+x+","+y,
        Math.abs(Color.red(before)-Color.red(after))<=40
        &&Math.abs(Color.green(before)-Color.green(after))<=40
        &&Math.abs(Color.blue(before)-Color.blue(after))<=40
        &&Color.alpha(before)==Color.alpha(after));
       continue;
      }
      assertEquals("settled content layout: "+category+" / "+mode+" at "+x+","+y,baseline.getPixel(x,y),next.getPixel(x,y));
     }
     if(category==TvEffectsController.EffectsCategory.WEATHER
      &&mode==TvEffectsController.EffectsMode.FULL)
      assertTrue("FULL hero icon animates inside its box",heroDifferences>0);
     boolean seismicCategory=category==TvEffectsController.EffectsCategory.GLOBAL_M6
      ||category==TvEffectsController.EffectsCategory.BRAZIL
      ||category==TvEffectsController.EffectsCategory.REGIONAL
      ||category==TvEffectsController.EffectsCategory.TSUNAMI
      ||category==TvEffectsController.EffectsCategory.SUMMARY;
     if(seismicCategory&&mode==TvEffectsController.EffectsMode.FULL)
      assertTrue("FULL seismic body stays alive after settling: "
       +category,heroDifferences>0);
    }finally{next.recycle();}
   }}finally{baseline.recycle();}
  }
 }
 @Test public void newPresentationDoesNotCountItsIdleGapAsJank(){
  RuntimeDiagnostics.resetFrameClock();long before=RuntimeDiagnostics.frameSnapshot().optLong("gapsOver100ms");
  RuntimeDiagnostics.frame(1000000000L,1000000,true);
  TvEffectsController policy=new TvEffectsController(TvEffectsController.EffectsCategory.WEATHER,false,false,TvEffectsPrefs.selected(c),TvBannerHost.config(c).frameListener());policy.start(2000);
  RuntimeDiagnostics.frame(3600000000000L,1000000,true);
  assertEquals(before,RuntimeDiagnostics.frameSnapshot().optLong("gapsOver100ms"));policy.stop();
 }
 @Test public void approvedM6OpeningIsExclusiveToFullAndIndependentSwitch()throws Exception{
  for(TvEffectsController.EffectsMode mode:TvEffectsController.EffectsMode.values())for(boolean opening:new boolean[]{true,false}){
   TvEffectsPrefs.select(c,mode);Prefs.get(c).edit().putBoolean(TvBannerHost.GLOBAL_M6_INTRO_PREF,opening).commit();
   Bitmap b=BannerOpeningTest.scene(c,TvEffectsDemo.create(c,TvEffectsController.EffectsCategory.GLOBAL_M6),500);
   try{int red=0;for(int y=Banner.insetDp(c)+48;y<Banner.insetDp(c)+88;y++)for(int x=270;x<800;x++){
    int color=b.getPixel(x,y);if(Color.red(color)>125&&Color.green(color)<65&&Color.blue(color)<115)red++;
   }
   if(mode==TvEffectsController.EffectsMode.FULL&&opening)assertTrue(red>100);
   export(b,"GLOBAL_M6-"+mode+"-opening-"+opening);
   }finally{b.recycle();}
  }
 }
 // Pos-entrada sem overlay residual (Helber, 2026-12-18: "parece
 // que todas as tarjas tem um overlay por cima depois que entra o
 // efeito de entrada"): em TODAS as categorias, FULL e SOFT, a
 // cena de abertura (tint/motivo/sweep) some no fim da gramatica,
 // a costura entrega o corpo inteiro e a opacidade do corpo volta
 // a 255 -- nenhuma camada de entrada fica parada por cima. O que
 // segue vivo e so o corpo premium (icones/brilhos/numeros).
 @Test public void entranceLayersAllEndNoResidualVeil(){
  for(TvEffectsController.EffectsMode mode:new
   TvEffectsController.EffectsMode[]{
    TvEffectsController.EffectsMode.FULL,
    TvEffectsController.EffectsMode.SOFT}){
   TvEffectsPrefs.select(c,mode);
   for(TvEffectsController.EffectsCategory category:
    TvEffectsController.EffectsCategory.values()){
    TvEffectsController policy=new TvEffectsController(category,
     false,mode);
    BannerOpening opening=new BannerOpening(policy,30000);
    assertTrue(category+" abertura visivel no inicio",
     opening.visible(100));
    assertFalse(category+" abertura some no fim",
     opening.visible(opening.duration()));
    assertFalse(category+" abertura nao volta",
     opening.visible(opening.duration()+10000));
    assertEquals(category+" costura entrega o corpo inteiro",
     1f,opening.contentFraction(opening.duration()),0f);
    assertEquals(category+" corpo opaco apos a entrada",255,
     policy.opacity(policy.entranceMs()));
    assertEquals(category+" corpo opaco assentado",255,
     policy.opacity(30000));
   }
  }
 }
}
