package top.monitorglobal.tv;
import android.content.Context;import android.graphics.*;import android.os.SystemClock;import android.view.View;import org.junit.Test;import org.junit.runner.RunWith;import org.robolectric.*;import org.robolectric.annotation.*;import static org.junit.Assert.*;
/** Cotacao: abertura centralizada segurada ate o fim do slot (opt-in
 *  do core, so marketHeadline), narracao Camila com valores do dolar
 *  e do Brent, e Defesa Civil falando cidade + UF. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=35,qualifiers="w1280dp-h720dp-land-hdpi") @GraphicsMode(GraphicsMode.Mode.NATIVE)
public class MarketOpeningNarrationTest {
 private ArgosBannerConfig config(boolean hold){
  return new ArgosBannerConfig.Builder()
   .effectsMode(ArgosBannerConfig.EffectsMode.FULL).mapSpace(0)
   .weatherMapEnabled(false).marketOpeningHold(hold).build();
 }
 /** Pixels do azul de destaque MARKET na faixa central do corpo:
  *  "COTAÇÕES" e palavra unica, entao o titulo gigante da abertura
  *  pinta inteiro na cor de destaque (keyword), nao em branco; o
  *  corpo estatico marketHeadline desenha "COTAÇÕES" branco a
  *  esquerda e nao pinta azul no centro. O motif do grafico entra
  *  com alpha baixo e fica abaixo do limiar. */
 private int centerPixels(boolean hold,boolean exiting){
  Context c=RuntimeEnvironment.getApplication();
  ArgosTarja.Handle handle=ArgosTarja.marketHeadline(c,false,12000,config(hold));
  View view=handle.view();
  view.measure(View.MeasureSpec.makeMeasureSpec(960,View.MeasureSpec.EXACTLY),
   View.MeasureSpec.makeMeasureSpec(126,View.MeasureSpec.EXACTLY));
  view.layout(0,0,960,126);
  handle.setReveal(exiting?0.5f:1f);
  if(exiting)handle.setExiting();
  // 6s dentro do slot: a abertura normal (3,35s) ja teria seamado
  // para o corpo; segurada, ela continua na tela.
  handle.startPresentation(SystemClock.uptimeMillis()-6000,true);
  Bitmap bitmap=Bitmap.createBitmap(960,126,Bitmap.Config.ARGB_8888);
  view.draw(new Canvas(bitmap));
  int count=0;
  for(int y=42;y<84;y++)for(int x=400;x<570;x++){
   int pixel=bitmap.getPixel(x,y);
   // Limiar compativel com a saida em reveal 0.5 (alpha metade);
   // o motif com alpha baixo continua abaixo dele.
   if(Color.blue(pixel)>70&&Color.blue(pixel)-Color.red(pixel)>25
    &&Color.green(pixel)-Color.red(pixel)>10)count++;
  }
  bitmap.recycle();
  return count;
 }
 @Test public void marketOpeningHoldKeepsCenteredOpeningUntilSlotEnd(){
  assertFalse(ArgosBannerConfig.defaults().marketOpeningHold());
  assertTrue(config(true).marketOpeningHold());
  assertTrue("toBuilder preserva a flag",
   config(true).toBuilder().build().marketOpeningHold());
  TvEffectsController market=new TvEffectsController(
   TvEffectsController.EffectsCategory.MARKET,false,false,
   TvEffectsController.fromConfig(ArgosBannerConfig.EffectsMode.FULL),null);
  BannerOpening held=new BannerOpening(market,12000);
  held.holdUntilSlotEnd(true);
  assertTrue(held.holding());
  assertTrue("visivel no meio do slot",held.visible(6000));
  assertTrue("visivel ate o fim do slot",held.visible(11999));
  assertTrue("sem flash do corpo apos o slot",held.visible(12500));
  assertEquals("sem seam para o corpo",0f,held.contentFraction(6000),0f);
  assertEquals(12000,held.transitionStart());
  BannerOpening normal=new BannerOpening(market,12000);
  assertFalse(normal.holding());
  assertFalse("sem opt-in a abertura termina como hoje",normal.visible(6000));
  assertTrue(normal.contentFraction(6000)>0f);
  // Demais categorias inalteradas: hold nao pega fora de MARKET.
  TvEffectsController weather=new TvEffectsController(
   TvEffectsController.EffectsCategory.WEATHER,false,false,
   TvEffectsController.fromConfig(ArgosBannerConfig.EffectsMode.FULL),null);
  BannerOpening other=new BannerOpening(weather,12000);
  other.holdUntilSlotEnd(true);
  assertFalse(other.holding());
  assertFalse(other.visible(6000));
 }
 @Test public void heldOpeningPaintsCenteredAndExitsWithoutBodyFlash(){
  Context c=RuntimeEnvironment.getApplication();
  assertEquals("openingLead = slot inteiro, sem seam",
   12000,ArgosTarja.marketHeadline(c,false,12000,config(true)).openingLeadMs());
  assertTrue("sem flag, lead da abertura normal",
   ArgosTarja.marketHeadline(c,false,12000,config(false)).openingLeadMs()<4000);
  assertTrue("abertura centralizada ainda na tela aos 6s",
   centerPixels(true,false)>200);
  assertTrue("sem flag, corpo estatico aos 6s (centro vazio)",
   centerPixels(false,false)<50);
  assertTrue("saida desenha a abertura, sem flash do corpo",
   centerPixels(true,true)>50);
 }
 @Test public void camilaSpeaksDollarAndBrentValues(){
  BrentQuote brent=new BrentQuote(82.35,null,null,null,0,"test");
  DollarQuote dollar=new DollarQuote(5.42,null,null,0,"test");
  String text=TvNarration.summaryText(
   TvNarration.marketSummary(brent,dollar,false,"Cotações."));
  assertEquals("Brent oitenta e dois vírgula trinta e cinco, "
   +"Dólar cinco vírgula quarenta e dois.",text);
  // Valor ausente nao e inventado; o outro continua falado.
  assertEquals("Brent oitenta e dois vírgula trinta e cinco.",
   TvNarration.summaryText(
    TvNarration.marketSummary(brent,null,false,"Cotações.")));
  assertEquals("Dólar cinco vírgula quarenta e dois.",
   TvNarration.summaryText(
    TvNarration.marketSummary(null,dollar,false,"Cotações.")));
  // Nome sem valor representavel nao e falado.
  BrentQuote absurd=new BrentQuote(1500,null,null,null,0,"test");
  assertEquals("Dólar cinco vírgula quarenta e dois.",
   TvNarration.summaryText(
    TvNarration.marketSummary(absurd,dollar,false,"Cotações.")));
 }
 @Test public void civilNarrationSpeaksCityAndState(){
  DefesaCivilSp.Notice several=new DefesaCivilSp.Notice("",
   "Defesa Civil","Chuva intensa com risco de alagamento.","Severe",0,0,
   "Sedes na área CAP: Pedreira/SP, Amparo/SP");
  String text=TvNarration.summaryText(
   TvNarration.civilSummary(several,false,"Defesa Civil. Alerta severo."));
  assertTrue("cidade + UF na frase da Camila: "+text,
   text.contains("Pedreira e região, São Paulo"));
  DefesaCivilSp.Notice single=new DefesaCivilSp.Notice("",
   "Defesa Civil","Chuva intensa.","Extreme",0,0,
   "Sedes na área CAP: Campinas/SP");
  String singleText=TvNarration.summaryText(
   TvNarration.civilSummary(single,false,"Defesa Civil. Alerta extremo."));
  assertTrue("cidade unica + UF: "+singleText,
   singleText.contains("Campinas, São Paulo"));
  // UFs mistas: nenhuma UF e atribuida a cidade errada.
  DefesaCivilSp.Notice mixed=new DefesaCivilSp.Notice("",
   "Defesa Civil","Chuva intensa.","Severe",0,0,
   "Sedes na área CAP: Pedreira/SP, Extrema/MG");
  String mixedText=TvNarration.summaryText(
   TvNarration.civilSummary(mixed,false,"Defesa Civil. Alerta severo."));
  assertFalse(mixedText,mixedText.contains(", São Paulo"));
  assertFalse(mixedText,mixedText.contains(", Minas Gerais"));
 }
}
