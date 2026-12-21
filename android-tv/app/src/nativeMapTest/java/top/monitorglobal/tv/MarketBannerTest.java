package top.monitorglobal.tv;
import android.content.Context;import android.graphics.*;import org.junit.*;import static org.junit.Assert.*;import org.junit.runner.RunWith;import org.robolectric.*;import org.robolectric.annotation.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=35) @GraphicsMode(GraphicsMode.Mode.NATIVE)
public class MarketBannerTest {
 @Test public void independentMarketLabelsAndNoInventedPricesRender()throws Exception{
  Context c=RuntimeEnvironment.getApplication();Prefs.get(c).edit().clear().commit();long now=System.currentTimeMillis();
  BrentQuote b=new BrentQuote(78.35,77.5,.85,1.1,now-60000,"Yahoo Finance");DollarQuote d=new DollarQuote(5.23,.01,.19,now-60000,"Yahoo Finance");
  for(boolean missing:new boolean[]{false,true}){
   TvBroadcastInfoView v=TvBroadcastInfoView.market(c,missing?null:b,missing?null:d,new MarketState(MarketState.CLOSED,"Fechado segundo a fonte"),new MarketState(MarketState.OPEN,"Estado informado pelo Yahoo Finance"),false);
   String text=v.getContentDescription().toString();assertTrue(text.contains("BRENT · NYMEX · FECHADO"));assertTrue(text.contains("DÓLAR USD/BRL · YAHOO · "));assertFalse(text.contains("NÃO É B3"));if(missing)assertTrue(text.contains("sem cotação confirmada"));else assertTrue(text.contains("última conhecida"));
   v.layout(0,0,960,126);v.startPresentation(android.os.SystemClock.uptimeMillis()-1000,false);Bitmap image=Bitmap.createBitmap(960,126,Bitmap.Config.ARGB_8888);v.draw(new Canvas(image));try(java.io.FileOutputStream out=new java.io.FileOutputStream("/tmp/monitor-tv-banner-market-"+(missing?"missing":"states")+".png")){image.compress(Bitmap.CompressFormat.PNG,100,out);}image.recycle();
  }
 }

 @Test public void marketHeadlineStripIsOnlyCotacoes(){
  Context c=RuntimeEnvironment.getApplication();
  TvBroadcastInfoView v=TvBroadcastInfoView.marketHeadline(c,false,
   ArgosBannerConfig.defaults(c));
  String text=v.getContentDescription().toString();
  assertTrue(text.contains("COTAÇÕES"));
  assertFalse(text.contains("US$"));
  assertFalse(text.contains("R$"));
  assertFalse(text.contains("BRENT"));
  v.layout(0,0,960,126);
  android.graphics.Bitmap image=android.graphics.Bitmap.createBitmap(
   960,126,android.graphics.Bitmap.Config.ARGB_8888);
  v.draw(new android.graphics.Canvas(image));image.recycle();
 }

 // Overlay fora do L (Helber, 2026-12-18): grafico nunca atras dos
 // numeros. A serie real mora no painel proprio sob status/pilula;
 // atras de preco/pilula/status/referencia nao ha pixel do grafico,
 // e o corpo assentado (pos-entrada) e preto OLED puro, sem veu.
 @Test public void overlayChartLivesInOwnPanelNeverBehindNumbers(){
  // Geometria: painel abaixo da pilula (fundo maximo com balanco)
  // e acima da linha de acento; referencia nao alcanca o painel.
  assertTrue(TvBroadcastInfoView.MARKET_CHART_TOP>
   TvBroadcastInfoView.MARKET_PRICE_BASELINE+7f+1.6f);
  assertTrue(TvBroadcastInfoView.MARKET_CHART_BOTTOM<=
   TarjaViva.ACCENT_Y-1f);
  assertTrue(TvBroadcastInfoView.MARKET_BRENT_PRICE_X+
   TvBroadcastInfoView.MARKET_BRENT_REFERENCE_MAX<
   TvBroadcastInfoView.MARKET_BRENT_CHART_LEFT);
  assertTrue(TvBroadcastInfoView.MARKET_DOLLAR_X+
   TvBroadcastInfoView.MARKET_DOLLAR_REFERENCE_MAX<
   TvBroadcastInfoView.MARKET_DOLLAR_CHART_LEFT);
  // Grade simetrica: rotulos dos dois ativos na mesma linha,
  // acima da linha do preco, sem tocar o topo do preco; e a
  // subcoluna preco->pilula com a mesma largura nos dois cards
  // (Brent depois do icone, dolar na borda do painel).
  assertTrue(TvBroadcastInfoView.MARKET_LABEL_BASELINE<
   TvBroadcastInfoView.MARKET_PRICE_BASELINE-18f);
  assertEquals(130f,TvBroadcastInfoView.MARKET_BRENT_PRICE_X,0.01f);
  assertEquals(TvBroadcastInfoView.MARKET_DOLLAR_STATUS_X-
   TvBroadcastInfoView.MARKET_DOLLAR_X,
   TvBroadcastInfoView.MARKET_BRENT_STATUS_X-
   TvBroadcastInfoView.MARKET_BRENT_PRICE_X,1f);
  Context c=RuntimeEnvironment.getApplication();
  Prefs.get(c).edit().clear().commit();
  TvEffectsPrefs.select(c,TvEffectsController.EffectsMode.FULL);
  long now=System.currentTimeMillis();
  double[] brentSeries={77.9,78.0,78.2,78.1,78.35,78.3,78.5,78.35};
  double[] dollarSeries={5.20,5.21,5.22,5.21,5.23,5.22,5.24,5.23};
  BrentQuote b=new BrentQuote(78.35,77.5,.85,1.1,now-60000,
   "Yahoo Finance",new MarketState(MarketState.OPEN,"Aberto"),
   brentSeries);
  DollarQuote d=new DollarQuote(5.23,.01,.19,now-60000,
   "Yahoo Finance",new MarketState(MarketState.OPEN,"Aberto"),
   dollarSeries);
  TvBroadcastInfoView v=TvBroadcastInfoView.market(c,b,d,
   new MarketState(MarketState.OPEN,"Aberto"),
   new MarketState(MarketState.OPEN,"Aberto"),false);
  v.layout(0,0,960,126);
  // Corpo assentado: entrada terminou ha muito (sem veu residual).
  v.startPresentation(android.os.SystemClock.uptimeMillis()-10000,
   true);
  Bitmap image=Bitmap.createBitmap(960,126,Bitmap.Config.ARGB_8888);
  v.draw(new Canvas(image));
  // Grafico presente nos dois paineis proprios...
  assertTrue("grafico Brent no painel",greenish(image,
   (int)TvBroadcastInfoView.MARKET_BRENT_CHART_LEFT,
   (int)TvBroadcastInfoView.MARKET_CHART_TOP,
   (int)TvBroadcastInfoView.MARKET_BRENT_CHART_RIGHT,
   (int)TvBroadcastInfoView.MARKET_CHART_BOTTOM)>20);
  assertTrue("grafico Dolar no painel",greenish(image,
   (int)TvBroadcastInfoView.MARKET_DOLLAR_CHART_LEFT,
   (int)TvBroadcastInfoView.MARKET_CHART_TOP,
   (int)TvBroadcastInfoView.MARKET_DOLLAR_CHART_RIGHT,
   (int)TvBroadcastInfoView.MARKET_CHART_BOTTOM)>20);
  // ...e nenhum pixel do grafico atras dos precos.
  assertEquals("sem grafico atras do preco Brent",0,greenish(image,
   20,38,330,76));
  assertEquals("sem grafico atras do preco Dolar",0,greenish(image,
   502,38,700,76));
  // Fundo do corpo assentado: preto OLED puro, sem tint/veu.
  assertEquals(Color.BLACK,image.getPixel(200,34));
  assertEquals(Color.BLACK,image.getPixel(680,34));
  assertEquals(Color.BLACK,image.getPixel(125,84));
  image.recycle();
 }

 // Pos-entrada sem overlay residual tambem no critico: o tint
 // vermelho e so da cena de abertura; o corpo do ALERTA EXTREMO
 // assenta no preto OLED puro (icones/reguas vivos a parte).
 @Test public void extremeBodySettlesWithoutResidualVeil(){
  Context c=RuntimeEnvironment.getApplication();
  Prefs.get(c).edit().clear().commit();
  TvEffectsPrefs.select(c,TvEffectsController.EffectsMode.FULL);
  long now=System.currentTimeMillis();
  DefesaCivilSp.Notice notice=new DefesaCivilSp.Notice("cap-x",
   "Defesa Civil","Chuva extrema com risco de alagamento",
   "Extreme",now-60000,now+3600000,"São Paulo – SP");
  TvBroadcastInfoView v=TvBroadcastInfoView.civilAlert(c,notice);
  v.layout(0,0,960,126);
  v.startPresentation(android.os.SystemClock.uptimeMillis()-10000,
   true);
  Bitmap image=Bitmap.createBitmap(960,126,Bitmap.Config.ARGB_8888);
  v.draw(new Canvas(image));
  assertEquals(Color.BLACK,image.getPixel(400,33));
  assertEquals(Color.BLACK,image.getPixel(700,33));
  assertEquals(Color.BLACK,image.getPixel(820,60));
  image.recycle();
 }

 private static int greenish(Bitmap image,int left,int top,
                             int right,int bottom){
  int count=0;
  for(int y=top;y<bottom;y++)for(int x=left;x<right;x++){
   int pixel=image.getPixel(x,y);
   int r=Color.red(pixel),g=Color.green(pixel),b=Color.blue(pixel);
   if(g>150&&g>r+40&&g>b+20)count++;
  }
  return count;
 }
}
