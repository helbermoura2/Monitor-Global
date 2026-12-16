package top.monitorglobal.tv;
import org.json.*;

/** Real USD/BRL spot quote from Yahoo Finance. Never synthesize a price or
 * substitute Brent dollars for a currency quotation. Availability is optional.
 */
final class DollarQuote {
 static final long MAX_AGE=75*60000L;
 final MarketState session;final double price;final Double change,percent;final long at;final String source;
 /** Serie real de closes de 1 min do chart BRL=X (mini grafico da
  *  lateral do L), no maximo 48 pontos; vazia sem serie da fonte. */
 final double[] series;
 DollarQuote(double price,Double change,Double percent,long at,String source){
  this(price,change,percent,at,source,MarketState.unknown());
 }
 DollarQuote(double price,Double change,Double percent,long at,String source,MarketState state){
  this(price,change,percent,at,source,state,null);
 }
 DollarQuote(double price,Double change,Double percent,long at,String source,MarketState state,double[] closes){
  this.price=price;this.change=change;this.percent=percent;this.at=at;this.source=source;session=state;
  series=cleanSeries(closes);
 }
 /** So closes reais plausiveis, teto 48 (amostragem uniforme, ultimo
  *  ponto preservado); menos de 2 pontos vira ausencia. */
 static double[] cleanSeries(double[] closes){
  if(closes==null)return new double[0];
  java.util.List<Double> valid=new java.util.ArrayList<>();
  for(double close:closes)if(valid(close))valid.add(close);
  if(valid.size()<2)return new double[0];
  if(valid.size()<=48){
   double[] out=new double[valid.size()];
   for(int i=0;i<out.length;i++)out[i]=valid.get(i);
   return out;
  }
  double[] out=new double[48];
  for(int i=0;i<48;i++)out[i]=valid.get((int)Math.round(i*(valid.size()-1)/47.0));
  return out;
 }
 /** Closes reais do chart ate o instante da cotacao; timestamp e
  *  close casando no mesmo indice, nada interpolado. */
 private static double[] chartSeries(JSONObject row,long at){
  JSONArray times=row==null?null:row.optJSONArray("timestamp");
  JSONObject indicators=row==null?null:row.optJSONObject("indicators");
  JSONArray quotes=indicators==null?null:indicators.optJSONArray("quote");
  JSONObject item=quotes==null?null:quotes.optJSONObject(0);
  JSONArray closes=item==null?null:item.optJSONArray("close");
  if(times==null||closes==null||times.length()!=closes.length()
   ||times.length()>2000)return new double[0];
  java.util.List<Double> out=new java.util.ArrayList<>();
  for(int i=0;i<times.length();i++){
   Object time=times.opt(i),close=closes.opt(i);
   if(!(time instanceof Number)||!(close instanceof Number))continue;
   long candle=((Number)time).longValue()*1000L;
   double value=((Number)close).doubleValue();
   if(candle>0&&candle<=at&&valid(value))out.add(value);
  }
  double[] raw=new double[out.size()];
  for(int i=0;i<raw.length;i++)raw[i]=out.get(i);
  return cleanSeries(raw);
 }
 private static boolean valid(double price){return Double.isFinite(price)&&price>=1&&price<=15;}
 static DollarQuote fromYahoo(JSONObject raw,long now){
  if(raw==null||now<=0)return null;
  JSONObject chart=raw.optJSONObject("chart");
  if(chart==null||!chart.isNull("error"))return null;
  JSONArray result=chart.optJSONArray("result");
  if(result==null||result.length()!=1)return null;
  JSONObject row=result.optJSONObject(0),meta=row==null?null:row.optJSONObject("meta");
  if(meta==null||!"BRL=X".equals(meta.optString("symbol"))||!"BRL".equals(meta.optString("currency")))return null;
  Object rawPrice=meta.opt("regularMarketPrice"),rawTime=meta.opt("regularMarketTime");
  double price=rawPrice instanceof Number?((Number)rawPrice).doubleValue():Double.NaN;
  long at=rawTime instanceof Number?((Number)rawTime).longValue()*1000L:0;
  if(!valid(price)||at<=0||at>now+120000||now-at>MAX_AGE)return null;
  Double change=null,percent=null;
  Object rawPrevious=meta.opt("chartPreviousClose");
  if(!(rawPrevious instanceof Number))rawPrevious=meta.opt("previousClose");
  if(rawPrevious instanceof Number){
   double prev=((Number)rawPrevious).doubleValue();
   if(valid(prev)){
    double value=Math.round((price-prev)*10000d)/10000d;
    double pct=Math.round((price-prev)/prev*10000d)/100d;
    if(Double.isFinite(pct)&&Math.abs(pct)<25){change=value;percent=pct;}
   }
  }
  return new DollarQuote(price,change,percent,at,"Yahoo Finance",MarketState.fromMeta(meta,"BRL=X",now),chartSeries(row,at));
 }
}

