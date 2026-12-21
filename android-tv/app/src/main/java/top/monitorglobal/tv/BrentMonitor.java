package top.monitorglobal.tv;
import android.content.*;import android.os.*;import java.net.*;import java.io.*;
import java.util.concurrent.*;import java.util.function.BooleanSupplier;import org.json.*;

/** Hourly TV market card. Does not touch the 30-second seismic poll or alarm queue. */
final class BrentMonitor {
 private static final String URL="https://black-sky-9ba0.terrestre.workers.dev/tv-brent";
 private final Context context;private final BooleanSupplier allowed;private final Callable<JSONObject> reader;private final boolean externalReader;
 private final BrentOverlay overlay;private final Handler main=new Handler(Looper.getMainLooper());
 private ExecutorService io;private volatile HttpURLConnection connection;
 private java.util.function.Consumer<String> feedback;
 private Runnable onPresented;
 private boolean manualRequest;private long manualDisplayUntil;
 void setFeedback(java.util.function.Consumer<String> listener){feedback=listener;}
 void setOnPresented(Runnable listener){onPresented=listener;}
 private void presented(){
  if(onPresented!=null)onPresented.run();
  manualDisplayUntil=SystemClock.elapsedRealtime()+BrentQuote.DISPLAY+800;
 }
 private boolean busy,closed;private long knownSlot=-1,nextRetry;private JSONObject quote;private DollarQuote dollar,lastDollar;private BrentQuote lastBrent;private MarketState brentState=MarketState.unknown(),dollarState=MarketState.unknown();
 BrentMonitor(Context c,BooleanSupplier canShow){this(c,canShow,null);}
 BrentMonitor(Context c,BooleanSupplier canShow,Callable<JSONObject> source){
  context=c;allowed=canShow;overlay=new BrentOverlay(c);externalReader=source!=null;reader=source==null?this::read:source;
 }
 boolean showing(){return overlay.showing();}
 private void progress(String message){
  main.post(()->{if(manualRequest&&!closed)status(message);});
 }
 private void status(String message){
  if(manualRequest&&feedback!=null)feedback.accept(message);
  if(!message.equals(Prefs.get(context).getString("brentStatus","")))
   Prefs.get(context).edit().putString("brentStatus",message).apply();
 }
 private String problem(JSONObject response){
  if(response==null)return "Servidor Brent inacessível. Confira a conexão.";
  if(!response.optBoolean("marketOpen",true))return "Brent fechado ou em pausa de negociação.";
  String reason=response.optString("reason","");
  if(response.optBoolean("directAttempted")){
   if("source-stale-or-invalid".equals(reason))return "Worker sem preço; Yahoo consultado diretamente na TV, mas sem cotação recente válida.";
   return "Worker sem preço; tentativa direta da TV ao Yahoo também indisponível. Nova tentativa em até 5 min.";
  }
  if("source-stale-or-invalid".equals(reason))return "Yahoo sem negociação recente validada. Próxima tentativa automática em até 5 min.";
  if("source-unavailable".equals(reason))return "Worker sem cotação do Yahoo. Próxima tentativa automática em até 5 min.";
  return "Não foi possível confirmar uma cotação real recente.";
 }
 void checkNow(){
  if(closed)return;
  manualRequest=true;
  long now=System.currentTimeMillis();
  if(!screen()){status("Tela da TV desligada: verificação adiada.");manualRequest=false;return;}
  // Cinema/destruido (allowed=false): recusa explicita sem
  // consultar a fonte. Aviso prioritario na tela nao bloqueia:
  // allowed continua true e a tarja espera a vez na fila serial.
  if(!allowed.getAsBoolean()){status("Outro aviso tem prioridade sobre o Brent. Tente novamente após ele terminar.");manualRequest=false;return;}
  // Open the official hourly Brent/Dollar lower-third NOW, not the obsolete
  // "Consulta por voz" corner card. Replace this very same view on result.
  if(!overlay.showPending()){
   status("Não foi possível abrir a tarja oficial. Verifique permissão para exibir sobre outros apps.");
   manualRequest=false;return;
  }
  if(busy){status("Cotação real já em consulta. Atualizando a tarja oficial.");return;}
  status(BrentQuote.marketOpen(now)?"Consultando cotação REAL do Brent, sem simulação…":"Consultando estado dos mercados. Brent fora da sessão regular; sem preço atual inventado.");
  knownSlot=BrentQuote.slot(now);
  load(true);
 }
 private boolean screen(){
  PowerManager power=context.getSystemService(PowerManager.class);return power==null||power.isInteractive();
 }
 void tick(){
  if(closed||CinemaMode.enabled(context)||manualRequest||SystemClock.elapsedRealtime()<manualDisplayUntil)return;
  boolean enabled=Prefs.get(context).getBoolean("brentHourly",true);
  long now=System.currentTimeMillis();
  boolean brentOpen=BrentQuote.marketOpen(now);
  boolean forexOpen=MarketState.forexRegular(now).value==MarketState.OPEN;
  if(!enabled||!screen()||!brentOpen&&!forexOpen){
   hide();
   if(!enabled)status("Tarja de cotações desativada.");
   else status("Brent e câmbio USD/BRL fora dos horários regulares.");
   return;
  }
  long slot=BrentQuote.slot(now);
  if(knownSlot!=slot){knownSlot=slot;quote=null;dollar=null;nextRetry=0;}
  boolean dueBrent=BrentQuote.due(Prefs.get(context).getLong("brentLastSlot",0),now);
  boolean dueFX=forexOpen&&now>=slot&&now<slot+45*BrentQuote.MINUTE&&
    Prefs.get(context).getLong("yahooFxLastSlot",0)!=slot;
  if(!dueBrent&&!dueFX)return;
  BrentQuote valid=BrentQuote.parse(quote,now);
  // A fresh Yahoo BRL=X quote can be shown even if NYMEX Brent is unavailable.
  if(valid!=null||dollar!=null){
   MarketState bs=valid==null?MarketState.brentRegular(now):valid.session;
   Runnable markSlot=()->{
    android.content.SharedPreferences.Editor update=Prefs.get(context).edit();
    if(dueBrent)update.putLong("brentLastSlot",slot);
    if(dueFX)update.putLong("yahooFxLastSlot",slot);
    update.apply();
   };
   // Brent fechado/pausado com cambio aberto (domingo 19h15, pausa
   // diaria): entra o ultimo fechamento real rotulado FECHADO, nao
   // some da tarja/L deixando so o dolar sem explicacao.
   BrentQuote shownBrent=valid!=null?valid
    :bs.closed()?previousBrent(now):null;
   // Dolar sem cotacao recente da fonte (domingo 21h15: Yahoo
   // BRL=X parado as 19h45, idade >75 min recusada pelo gate de
   // preco vivo) entra com a ultima conhecida real rotulada
   // FECHADO, nao some da tarja/L deixando so o Brent.
   DollarQuote shownDollar=dollar!=null?dollar:previousDollar(now);
   MarketState shownDollarState=dollar!=null?dollarState
    :shownDollar==null?dollarState:staleDollarState(now);
   boolean displayed=valid!=null||bs.closed()
    ?overlay.showMarket(shownBrent,shownDollar,bs,shownDollarState,false,markSlot)
    :overlay.showUnavailable(shownDollar,bs,shownDollarState,markSlot);
   if(displayed){
    status("COTAÇÕES · "+(shownBrent==null?"Brent sem preço confirmado":("Brent US$ "+String.format(java.util.Locale.forLanguageTag("pt-BR"),"%.2f",shownBrent.price)+(valid==null?" · "+bs.label()+" · última conhecida "+BrentQuote.reference(shownBrent.at):"")))+
      " · "+(shownDollar==null?"USD/BRL indisponível":"Yahoo USD/BRL R$ "+String.format(java.util.Locale.forLanguageTag("pt-BR"),"%.3f",shownDollar.price)+
       (shownDollarState.closed()?" · "+shownDollarState.label()+" · última conhecida "+BrentQuote.reference(shownDollar.at):" · "+BrentQuote.clock(shownDollar.at)))+" · referência internacional");
   }
   return;
  }
  if(!busy&&SystemClock.elapsedRealtime()>=nextRetry)load(false);
 }
 private void load(boolean manual){
  busy=true;nextRetry=SystemClock.elapsedRealtime()+5*60000L;
  if(io==null)io=Executors.newSingleThreadExecutor();
  final long requestSlot=knownSlot;
  io.execute(()->{
   JSONObject data=null;
   try{long now=System.currentTimeMillis();if(!BrentQuote.marketOpen(now))data=new JSONObject().put("version","tv-brent-v1").put("symbol","BZ=F").put("marketOpen",false).put("marketState",MarketState.brentRegular(now).value==MarketState.PAUSED?"PAUSED":"CLOSED").put("checkedAt",now);else data=reader.call();}catch(Exception ignored){}
   final JSONObject result=data;
   DollarResult fx=new DollarResult(null,MarketState.unknown());
   boolean brentValid=BrentQuote.parse(result,System.currentTimeMillis())!=null;
   boolean closedSession=!BrentQuote.marketOpen(System.currentTimeMillis());
   // Do not spend another 13 seconds looking up optional USD/BRL when the
   // requested Brent source already failed in an open session.
   boolean forexOpen=MarketState.forexRegular(System.currentTimeMillis()).value==MarketState.OPEN;
   if(!externalReader&&(forexOpen||brentValid||manual&&closedSession)){
    if(manual||manualRequest)progress("Brent consultado. Verificando a cotação do dólar…");
    fx=readDollar();
   }
   // Fechado: busca o ultimo fechamento real no Yahoo (preco e hora
   // do ultimo negocio) pra tarja/L mostrarem FECHADO com valor e
   // referencia, em vez de omitir o Brent. Nunca vira preco vivo:
   // BrentQuote.parse continua recusando fora da sessao.
   BrentQuote lastKnown=closedSession&&!externalReader
    ?readLastKnownBrent():null;
   final DollarResult verifiedDollar=fx;
   final BrentQuote verifiedLastKnown=lastKnown;
   main.post(()->{
    busy=false;
    boolean requested=manual||manualRequest;
    if(closed||!requested&&requestSlot!=knownSlot)return;
    quote=result;dollar=verifiedDollar.quote;dollarState=verifiedDollar.state;BrentQuote observed=BrentQuote.parse(result,System.currentTimeMillis());brentState=observed==null?MarketState.fromWorker(result,System.currentTimeMillis()):observed.session;if(observed!=null)rememberBrent(observed);else if(verifiedLastKnown!=null)rememberBrent(verifiedLastKnown);if(dollar!=null)rememberDollar(dollar);
    if((result==null||!result.optBoolean("ok"))&&dollar==null
      &&verifiedLastKnown==null)status(problem(result));
    else if(BrentQuote.parse(result,System.currentTimeMillis())==null
      &&verifiedLastKnown==null&&!brentState.closed())
     status("A fonte respondeu, mas o preço ou horário não passou pela validação da TV.");
    if(requested){
     BrentQuote valid=BrentQuote.parse(result,System.currentTimeMillis());
     if(!screen()){
      status("Consulta concluída, mas a TV está desligada.");
      manualRequest=false;return;
     }
     if(valid==null){
      // A consulta por voz não pode terminar em "Consultando..." e sumir.
      // Sem preço confirmado: mostra a MESMA tarja do Brent, com US$ — e
      // estado real conhecido. Não transforma dados antigos em preço ao vivo.
      long current=System.currentTimeMillis();
      boolean closed=brentState.closed();
      BrentQuote previous=closed?previousBrent(current):null;
      DollarQuote usd=dollar!=null?dollar:previousDollar(current);
      MarketState usdState=dollar!=null?dollarState
       :usd==null?dollarState:staleDollarState(current);
      boolean shown=closed
       ?overlay.showMarket(previous,usd,brentState,usdState,false)
       :overlay.showUnavailable(usd,brentState,usdState);
      if(shown){
       presented();
       if(closed)status("BRENT · "+brentState.label()+" · DÓLAR · "+usdState.label()+" · valores anteriores, quando disponíveis, identificados por data e hora.");
       else status("BRENT · sem cotação confirmada nesta consulta. A tarja mostra o estado do mercado, sem valor inventado.");
      }else status("Consulta do Brent sem cotação e sem permissão para exibir tarja. Confira sobreposição.");
      manualRequest=false;return;
     }
     DollarQuote shownDollar=dollar!=null?dollar
      :previousDollar(System.currentTimeMillis());
     MarketState shownDollarState=dollar!=null?dollarState
      :shownDollar==null?dollarState
      :staleDollarState(System.currentTimeMillis());
     if(overlay.showMarket(valid,shownDollar,valid.session,shownDollarState,false)){
      presented();
      long now=System.currentTimeMillis(),slot=BrentQuote.slot(now);
      android.content.SharedPreferences.Editor update=Prefs.get(context).edit();
      if(BrentQuote.due(Prefs.get(context).getLong("brentLastSlot",0),now))update.putLong("brentLastSlot",slot);
      if(MarketState.forexRegular(now).value==MarketState.OPEN)update.putLong("yahooFxLastSlot",slot);
      update.apply();
      status("REAL · US$ "+String.format(java.util.Locale.forLanguageTag("pt-BR"),"%.2f",valid.price)+" · "+BrentQuote.clock(valid.at)+" · Yahoo Finance"+(result.optBoolean("directFromTv")?" (direto da TV)":" (Worker)"));
     }else status("Cotação real validada, porém falta permissão de sobreposição.");
     manualRequest=false;return;
    }
    tick();
   });
  });
 }
 /** Ultimo Brent real conhecido (memoria ou persistido, ate 7 dias):
  *  sobrevive a reinicio do app no fim de semana. */
 private BrentQuote previousBrent(long now){
  if(lastBrent==null){
   android.content.SharedPreferences prefs=Prefs.get(context);
   long at=prefs.getLong("brentLastKnownAt",0);
   double price=Double.longBitsToDouble(
    prefs.getLong("brentLastKnownPrice",0));
   if(at>0&&Double.isFinite(price)&&price>=5&&price<=400)
    lastBrent=new BrentQuote(price,null,null,null,at,"Yahoo Finance",
     MarketState.brentRegular(now));
  }
  return lastBrent!=null&&now-lastBrent.at<=7*86400000L
   &&lastBrent.at<=now+120000L?lastBrent:null;
 }
 private void rememberBrent(BrentQuote quote){
  lastBrent=quote;
  Prefs.get(context).edit()
   .putLong("brentLastKnownAt",quote.at)
   .putLong("brentLastKnownPrice",Double.doubleToLongBits(quote.price))
   .apply();
 }
 /** Ultimo dolar real conhecido (memoria ou persistido, ate 7
  *  dias): sobrevive a reinicio e a fonte parada no domingo. */
 private DollarQuote previousDollar(long now){
  if(lastDollar==null){
   android.content.SharedPreferences prefs=Prefs.get(context);
   long at=prefs.getLong("dollarLastKnownAt",0);
   double price=Double.longBitsToDouble(
    prefs.getLong("dollarLastKnownPrice",0));
   long pctBits=prefs.getLong("dollarLastKnownPercent",0);
   Double percent=pctBits==0?null:Double.longBitsToDouble(pctBits);
   if(at>0&&Double.isFinite(price)&&price>=1&&price<=15)
    lastDollar=new DollarQuote(price,null,percent,at,"Yahoo Finance",
     staleDollarState(now));
  }
  return lastDollar!=null&&now-lastDollar.at<=7*86400000L
   &&lastDollar.at<=now+120000L?lastDollar:null;
 }
 private void rememberDollar(DollarQuote quote){
  lastDollar=quote;
  Prefs.get(context).edit()
   .putLong("dollarLastKnownAt",quote.at)
   .putLong("dollarLastKnownPrice",Double.doubleToLongBits(quote.price))
   .putLong("dollarLastKnownPercent",quote.percent==null?0
    :Double.doubleToLongBits(quote.percent))
   .apply();
 }
 /** Dolar velho da fonte nunca e preco vivo: FECHADO rotulado,
  *  com a referencia da ultima conhecida ao lado do valor. */
 static MarketState staleDollarState(long now){
  MarketState regular=MarketState.forexRegular(now);
  return regular.closed()?regular:new MarketState(MarketState.CLOSED,
   "Dólar sem cotação recente da fonte · última conhecida identificada");
 }
 private BrentQuote readLastKnownBrent(){
  for(String host:new String[]{"query1.finance.yahoo.com","query2.finance.yahoo.com"})try{
   JSONObject raw=readRemote("https://"+host
    +"/v8/finance/chart/BZ=F?interval=1m&range=1d",180000,3000,3500);
   BrentQuote quote=lastKnownBrent(raw,System.currentTimeMillis());
   if(quote!=null)return quote;
  }catch(Exception ignored){}
  return null;
 }
 /** Ultimo fechamento real do chart Yahoo com o mercado fechado:
  *  regularMarketPrice/Time casados, ate 7 dias, sessao fechada.
  *  Com mercado aberto retorna null -- preco vivo e so pelo gate
  *  estrito de BrentQuote.parse/adaptYahooChart. */
 static BrentQuote lastKnownBrent(JSONObject raw,long now){
  if(raw==null||now<=0||BrentQuote.marketOpen(now))return null;
  JSONObject chart=raw.optJSONObject("chart");
  if(chart==null||!chart.isNull("error"))return null;
  JSONArray result=chart.optJSONArray("result");
  if(result==null||result.length()!=1)return null;
  JSONObject row=result.optJSONObject(0),
   meta=row==null?null:row.optJSONObject("meta");
  if(meta==null||!"BZ=F".equals(meta.optString("symbol"))
   ||!"USD".equals(meta.optString("currency")))return null;
  Object rawPrice=meta.opt("regularMarketPrice"),
   rawTime=meta.opt("regularMarketTime");
  double price=rawPrice instanceof Number
   ?((Number)rawPrice).doubleValue():Double.NaN;
  long at=rawTime instanceof Number
   ?((Number)rawTime).longValue()*1000L:0;
  if(!Double.isFinite(price)||price<5||price>400||at<=0
   ||at>now+120000L||now-at>7*86400000L)return null;
  Double percent=null;
  Object rawPrevious=meta.opt("chartPreviousClose");
  if(!(rawPrevious instanceof Number))rawPrevious=meta.opt("previousClose");
  if(rawPrevious instanceof Number){
   double prev=((Number)rawPrevious).doubleValue();
   if(Double.isFinite(prev)&&prev>=5&&prev<=400){
    double pct=Math.round((price-prev)/prev*10000d)/100d;
    if(Double.isFinite(pct)&&Math.abs(pct)<=50)percent=pct;
   }
  }
  return new BrentQuote(price,null,null,percent,at,"Yahoo Finance",
   MarketState.brentRegular(now),chartCloses(row,at,5,400));
 }
 /** Closes reais do chart ate o instante da ultima conhecida,
  *  timestamp e close casando no indice: o card fechado ganha o
  *  mesmo mini grafico do card vivo, sem serie inventada. */
 private static double[] chartCloses(JSONObject row,long at,
                                     double min,double max){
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
   if(candle>0&&candle<=at&&Double.isFinite(value)
    &&value>=min&&value<=max)out.add(value);
  }
  double[] raw=new double[out.size()];
  for(int i=0;i<raw.length;i++)raw[i]=out.get(i);
  return DollarQuote.cleanSeries(raw);
 }
 private JSONObject read()throws Exception{
  // Prefer the reviewed Cloudflare service. Its real session check may return
  // source-unavailable when Yahoo blocks Cloudflare egress, even while Yahoo is
  // accessible from the device network.
  long started=System.currentTimeMillis();if(!BrentQuote.marketOpen(started))return new JSONObject().put("version","tv-brent-v1").put("ok",false).put("marketOpen",false).put("symbol","BZ=F").put("marketState",MarketState.brentRegular(started).value==MarketState.PAUSED?"PAUSED":"CLOSED").put("checkedAt",started);
  JSONObject worker=null;
  try{worker=readRemote(URL,6000,7000,10000);}
  catch(Exception ignored){ /* Attempt bounded, source-validated device fallback. */ }
  long now=System.currentTimeMillis();
  if(worker!=null&&(BrentQuote.parse(worker,now)!=null||MarketState.fromWorker(worker,now).closed()))return worker;
  if(!BrentQuote.marketOpen(now))return worker;
  progress("Fonte principal sem cotação confirmada. Verificando diretamente no Yahoo Finance…");
  String[] yahoo={
   "https://query1.finance.yahoo.com/v8/finance/chart/BZ=F?interval=1m&range=1d",
   "https://query2.finance.yahoo.com/v8/finance/chart/BZ=F?interval=1m&range=1d"
  };
  boolean invalid=false;
  for(String endpoint:yahoo){
   try{
    JSONObject raw=readRemote(endpoint,250000,5000,6500);
    JSONObject validated=BrentQuote.adaptYahooChart(raw,System.currentTimeMillis());
    if(validated!=null)return validated;
    invalid=true;
   }catch(Exception ignored){ /* Only a second fixed Yahoo address; never invent prices. */ }
  }
  return new JSONObject().put("ok",false).put("marketOpen",true)
   .put("reason",invalid?"source-stale-or-invalid":"source-unavailable")
   .put("directAttempted",true);
 }
 /** Dollar is an optional independent Yahoo spot quote. It never delays seismic polling,
  * and a failure displays an honest unavailable label beside a valid Brent price. */
 private static final class DollarResult {final DollarQuote quote;final MarketState state;DollarResult(DollarQuote q,MarketState s){quote=q;state=s;}}
 private DollarResult readDollar(){
  MarketState last=MarketState.unknown();
  for(String host:new String[]{"query1.finance.yahoo.com","query2.finance.yahoo.com"})try{
   JSONObject raw=readRemote("https://"+host+"/v8/finance/chart/BRL=X?interval=1m&range=1d",180000,3000,3500);long now=System.currentTimeMillis();DollarQuote q=DollarQuote.fromYahoo(raw,now);if(q!=null)return new DollarResult(q,q.session);
   // Fonte parada (idade >75 min): a ultima conhecida real do
   // mesmo chart entra rotulada FECHADO em vez de o card sumir.
   DollarQuote known=lastKnownDollar(raw,now);
   if(known!=null)return new DollarResult(known,known.session);
   JSONObject chart=raw.optJSONObject("chart");JSONArray rows=chart==null?null:chart.optJSONArray("result");JSONObject item=rows!=null&&rows.length()==1?rows.optJSONObject(0):null,meta=item==null?null:item.optJSONObject("meta");
   if(chart!=null&&chart.isNull("error")&&meta!=null&&"BRL".equals(meta.optString("currency"))){MarketState state=MarketState.fromMeta(meta,"BRL=X",now);if(state.value!=MarketState.UNKNOWN)last=state;if(state.closed())return new DollarResult(null,state);}
  }catch(Exception ignored){}
  return new DollarResult(null,last);
 }
 /** Ultima conhecida real do chart BRL=X quando o preco vivo e
  *  recusado por idade: regularMarketPrice/Time casados, ate 7
  *  dias, sessao FECHADA. Cotacao fresca retorna null -- preco
  *  vivo e so pelo gate estrito de DollarQuote.fromYahoo. */
 static DollarQuote lastKnownDollar(JSONObject raw,long now){
  if(raw==null||now<=0)return null;
  JSONObject chart=raw.optJSONObject("chart");
  if(chart==null||!chart.isNull("error"))return null;
  JSONArray result=chart.optJSONArray("result");
  if(result==null||result.length()!=1)return null;
  JSONObject row=result.optJSONObject(0),
   meta=row==null?null:row.optJSONObject("meta");
  if(meta==null||!"BRL=X".equals(meta.optString("symbol"))
   ||!"BRL".equals(meta.optString("currency")))return null;
  Object rawPrice=meta.opt("regularMarketPrice"),
   rawTime=meta.opt("regularMarketTime");
  double price=rawPrice instanceof Number
   ?((Number)rawPrice).doubleValue():Double.NaN;
  long at=rawTime instanceof Number
   ?((Number)rawTime).longValue()*1000L:0;
  if(!Double.isFinite(price)||price<1||price>15||at<=0
   ||at>now+120000L||now-at>7*86400000L)return null;
  if(now-at<=DollarQuote.MAX_AGE)return null;
  Double percent=null;
  Object rawPrevious=meta.opt("chartPreviousClose");
  if(!(rawPrevious instanceof Number))rawPrevious=meta.opt("previousClose");
  if(rawPrevious instanceof Number){
   double prev=((Number)rawPrevious).doubleValue();
   if(Double.isFinite(prev)&&prev>=1&&prev<=15){
    double pct=Math.round((price-prev)/prev*10000d)/100d;
    if(Double.isFinite(pct)&&Math.abs(pct)<25)percent=pct;
   }
  }
  return new DollarQuote(price,null,percent,at,"Yahoo Finance",
   staleDollarState(now),chartCloses(row,at,1,15));
 }
 private JSONObject readRemote(String endpoint,int maxBytes,int connectMs,int readMs)throws Exception{
  HttpURLConnection c=(HttpURLConnection)new URL(endpoint).openConnection();connection=c;
  c.setConnectTimeout(connectMs);c.setReadTimeout(readMs);c.setInstanceFollowRedirects(false);
  c.setRequestProperty("Accept","application/json");
  c.setRequestProperty("User-Agent","MonitorGlobalTV-Brent/"+BuildConfig.VERSION_NAME);
  try{
   if(c.getResponseCode()!=200)throw new IOException("HTTP "+c.getResponseCode());
   if(c.getContentLengthLong()>maxBytes)throw new IOException("Oversized source");
   ByteArrayOutputStream out=new ByteArrayOutputStream();
   try(InputStream in=c.getInputStream()){
    byte[] buffer=new byte[4096];int n;
    while((n=in.read(buffer))!=-1){
     if(out.size()+n>maxBytes)throw new IOException("Oversized source");
     out.write(buffer,0,n);
    }
   }
   return new JSONObject(out.toString("UTF-8"));
  }finally{c.disconnect();if(connection==c)connection=null;}
 }
 void demo(){
  if(!closed&&screen()&&allowed.getAsBoolean())
   if(overlay.show(new BrentQuote(78.35,77.50,0.85,1.10,System.currentTimeMillis(),"DEMONSTRAÇÃO"),
    new DollarQuote(5.23,0.01,0.19,System.currentTimeMillis(),"SIMULAÇÃO"),true));
 }
 void hide(){manualDisplayUntil=0;overlay.hide();}
 void close(){closed=true;hide();main.removeCallbacksAndMessages(null);if(connection!=null)connection.disconnect();if(io!=null)io.shutdownNow();quote=null;}
}


