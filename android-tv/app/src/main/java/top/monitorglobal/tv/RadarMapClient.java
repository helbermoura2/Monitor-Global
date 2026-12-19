package top.monitorglobal.tv;

import android.os.SystemClock;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import org.json.*;

/** On-demand public INPE pilot; no new Worker, credentials or background polling. */
final class RadarMapClient implements AutoCloseable {
 static final String ROOT="https://data.inpe.br/bdc/stac/v1/search";
 static final String COLLECTION="br-weather-radar-cappi-1";
 private static final Set<String> PILOT=new HashSet<>(Arrays.asList("saoroque","picocouto"));
 static final class Item {
  final String radar,href;final long at;
  Item(String radar,String href,long at){this.radar=radar;this.href=href;this.at=at;}
 }
 static final class Frame {
  final long at;final List<String> radars;final List<RadarCappi> grids;
  Frame(long at,List<String> radars,List<RadarCappi> grids){this.at=at;this.radars=radars;this.grids=grids;}
  float sample(double lat,double lon){
   float max=Float.NaN;
   for(RadarCappi g:grids){float v=g.sample(lat,lon);if(Float.isFinite(v)&&(!Float.isFinite(max)||v>max))max=v;}
   return max;
  }
  String credit(){return "INPE / DECEA · "+String.join(" + ",radars)+" · CAPPI 3 km";}
  boolean hasEcho(InfraredPlan.Scope scope){
   for(RadarCappi g:grids)if(g.hasEcho(scope))return true;
   return false;
  }
 }
 private volatile boolean closed;private volatile HttpURLConnection connection;
 private long queried;private NavigableMap<Long,List<Item>> catalog=new TreeMap<>();private final LinkedHashMap<Long,Frame> history=new LinkedHashMap<>(8,0.75f,true);
 static List<Item> parse(String json,long now)throws JSONException{
  NavigableMap<Long,List<Item>> all=parseHistory(json,now);
  if(all.isEmpty())return Collections.emptyList();
  long newest=all.lastKey();for(Long at:all.descendingKeySet()){if(newest-at>10*60000L)break;if(all.get(at).size()==2)return all.get(at);}
  return all.lastEntry().getValue();
 }
 static NavigableMap<Long,List<Item>> parseHistory(String json,long now)throws JSONException{
  JSONArray list=new JSONObject(json).getJSONArray("features");
  TreeMap<Long,Map<String,Item>> frames=new TreeMap<>(Collections.reverseOrder());
  for(int i=0;i<Math.min(60,list.length());i++){
   try{
    JSONObject f=list.getJSONObject(i),p=f.getJSONObject("properties");
    String radar=p.optString("radar"),owner=p.optString("owner");
    String id=f.optString("id");java.util.regex.Matcher match=java.util.regex.Pattern.compile("decea_(saoroque|picocouto)_[0-9]{12}").matcher(id);
    if(match.matches()){if(radar.isEmpty())radar=match.group(1);if(owner.isEmpty())owner="decea";if(!radar.equals(match.group(1)))continue;}
    if(!PILOT.contains(radar)||!"decea".equals(owner)||!COLLECTION.equals(f.optString("collection",COLLECTION)))continue;
    long at=Instant.parse(p.getString("datetime")).toEpochMilli();
    if(at<=0||at>now||now-at>180*60000L)continue;
    String href=f.getJSONObject("assets").getJSONObject("cappi3km").getString("href");
    if(!allowedAsset(href,radar)||!href.endsWith("cappi3km_"+java.time.format.DateTimeFormatter.ofPattern("uuuuMMddHHmm",Locale.ROOT).withZone(java.time.ZoneOffset.UTC).format(Instant.ofEpochMilli(at))+".nc"))continue;
    frames.computeIfAbsent(at,k->new TreeMap<>()).putIfAbsent(radar,new Item(radar,href,at));
   }catch(RuntimeException|JSONException ignored){}
  }
  NavigableMap<Long,List<Item>> result=new TreeMap<>();
  for(Map.Entry<Long,Map<String,Item>> entry:frames.entrySet()){
   if(result.size()>=6)break;
   result.put(entry.getKey(),new ArrayList<>(entry.getValue().values()));
  }
  return result;
 }
 static boolean allowedAsset(String address,String radar){
  try{
   URI u=URI.create(address);
   return "https".equals(u.getScheme())&&"data.inpe.br".equals(u.getHost())&&u.getUserInfo()==null&&
    u.getPort()==-1&&u.getQuery()==null&&u.getFragment()==null&&PILOT.contains(radar)&&
    u.getRawPath().matches("/bdc/data/br-weather-radar-cappi/decea/"+radar+"/cappi/cappi3km_nc/[0-9]{4}/[0-9]{2}/cappi3km_[0-9]{12}\\.nc");
  }catch(RuntimeException e){return false;}
 }
 private static final long REGIONAL_MAX_AGE=60*60000L;
 /** Gate de frescor do frame civil: scan CAPPI com mais de ~20 min
  *  nao entra na lateral do alerta (fixture de 47 min rejeitada);
  *  cai para RainViewer/GOES frescos, nunca scan velho. */
 static final long CIVIL_MAX_AGE=20*60000L;
 static final class RegionalItem {
  final String owner,radar,href;
  final long at;
  final double west,south,east,north;
  RegionalItem(String owner,String radar,String href,long at){
   this(owner,radar,href,at,0,0,0,0);
  }
  RegionalItem(String owner,String radar,String href,long at,
               double west,double south,double east,double north){
   this.owner=owner;this.radar=radar;this.href=href;this.at=at;
   this.west=west;this.south=south;this.east=east;this.north=north;
  }
  /** Fracao do escopo (municipios do alerta) coberta pelo bbox. */
  double scopeCoverage(InfraredPlan.Scope scope){
   double w=Math.max(west,scope.west),e=Math.min(east,scope.east);
   double so=Math.max(south,scope.south),n=Math.min(north,scope.north);
   if(e<=w||n<=so)return 0;
   double area=(scope.east-scope.west)*(scope.north-scope.south);
   return area<=0?0:(e-w)*(n-so)/area;
  }
 }

 static List<RegionalItem> regionalItems(String json,InfraredPlan.Scope scope,long now)throws JSONException{
  return regionalItems(json,scope,now,REGIONAL_MAX_AGE);
 }
 static List<RegionalItem> regionalItems(String json,InfraredPlan.Scope scope,long now,long maxAge)throws JSONException{
  JSONObject response=new JSONObject(json);
  if(!"FeatureCollection".equals(response.optString("type")))throw new JSONException("Catálogo inválido");
  JSONArray features=response.getJSONArray("features");
  List<RegionalItem> result=new ArrayList<>();
  for(int i=0;i<features.length();i++)try{
   JSONObject item=features.getJSONObject(i),properties=item.getJSONObject("properties");
   if(!COLLECTION.equals(item.optString("collection")))continue;
   JSONArray bounds=item.getJSONArray("bbox");
   if(bounds.length()!=4)continue;
   if(!(bounds.getDouble(0)<scope.east&&bounds.getDouble(2)>scope.west&&
        bounds.getDouble(1)<scope.north&&bounds.getDouble(3)>scope.south))continue;
   long at=Instant.parse(properties.getString("datetime")).toEpochMilli();
   if(at<=0||at>now||now-at>maxAge)continue;
   String owner=properties.getString("owner"),radar=properties.getString("radar");
   String href=item.getJSONObject("assets").getJSONObject("cappi3km").getString("href");
   if(NationalStormClient.allowedAsset(href,owner,radar,at)!=null)
    result.add(new RegionalItem(owner,radar,href,at,
     bounds.getDouble(0),bounds.getDouble(1),bounds.getDouble(2),bounds.getDouble(3)));
  }catch(RuntimeException|JSONException unsupported){}
  // STAC ordenado de verdade: mais novo primeiro; no mesmo scan,
  // quem cobre mais do escopo dos municipios vem antes.
  result.sort(Comparator.comparingLong((RegionalItem item)->item.at).reversed()
   .thenComparing(Comparator.comparingDouble(
    (RegionalItem item)->item.scopeCoverage(scope)).reversed()));
  return result;
 }

 static int regionalCoverage(InfraredPlan.Scope scope,RadarMapRender.Sampler sampler){
  double latitude=(scope.south+scope.north)/2,longitude=(scope.west+scope.east)/2;
  if(!Float.isFinite(sampler.sample(latitude,longitude)))return 0;
  int present=0;
  for(int row=1;row<=5;row++)for(int column=1;column<=5;column++){
   double lat=scope.south+(scope.north-scope.south)*row/6;
   double lon=scope.west+(scope.east-scope.west)*column/6;
   if(Float.isFinite(sampler.sample(lat,lon)))present++;
  }
  return present;
 }

 /** Resultado regional: frame composto (eco sobre satelite ou
  *  fundo escuro) ou null quando nao ha eco/falha -- quem chama
  *  fica com o satelite puro + pins. echo distingue "scan fresco
  *  sem chuva confirmada" de falha de fonte. */
 static final class Regional {
  final WeatherSatelliteClient.Frame frame;final boolean echo,scanned;
  Regional(WeatherSatelliteClient.Frame frame,boolean echo,boolean scanned){
   this.frame=frame;this.echo=echo;this.scanned=scanned;
  }
 }

 WeatherSatelliteClient.Frame regional(WeatherSatelliteClient geography,InfraredPlan.Scope scope,long now,long budget)throws Exception{
  Regional result=regional(geography,scope,now,budget,true,null,Collections.emptyList());
  return result==null?null:result.frame;
 }

 Regional regional(WeatherSatelliteClient geography,InfraredPlan.Scope scope,long now,long budget,
                   WeatherSatelliteClient.Frame satellite,List<StormLocation> pins)throws Exception{
  return regional(geography,scope,now,budget,true,satellite,pins);
 }

 /** Hourly: satelite + pin de Sao Paulo e o mapa padrao; eco real
  *  entra translucido por cima. Sem satelite e sem eco, o scan
  *  CAPPI fresco ainda prova a observacao sobre fundo escuro
  *  premium com pin -- nunca a caixa cinza vazia. */
 WeatherSatelliteClient.Frame hourly(WeatherSatelliteClient geography,InfraredPlan.Scope scope,long now,long budget,
                                     WeatherSatelliteClient.Frame satellite,List<StormLocation> pins)throws Exception{
  Regional result=regional(geography,scope,now,budget,false,satellite,pins);
  if(result!=null&&result.frame!=null)return result.frame;
  if(satellite!=null)return satellite.withPins(pins);
  return null;
 }

 private Regional regional(WeatherSatelliteClient geography,InfraredPlan.Scope scope,long now,long budget,boolean requireLocalReturns,
                           WeatherSatelliteClient.Frame satellite,List<StormLocation> pins)throws Exception{
  long deadline=SystemClock.elapsedRealtime()+budget;
  long maxAge=requireLocalReturns?CIVIL_MAX_AGE:REGIONAL_MAX_AGE;
  String period=URLEncoder.encode(Instant.ofEpochMilli(now-maxAge)+"/"+Instant.ofEpochMilli(now),"UTF-8");
  String box=String.format(Locale.ROOT,"%.5f,%.5f,%.5f,%.5f",scope.west,scope.south,scope.east,scope.north);
  // sortby do STAC: sem ele o limit=60 pode cortar justamente o scan
  // mais novo; a ordenacao local em regionalItems e a segunda trava.
  String url=ROOT+"?collections="+COLLECTION+"&bbox="+box+"&datetime="+period
   +"&limit=60&sortby="+URLEncoder.encode("-properties.datetime","UTF-8");
  List<RegionalItem> items=regionalItems(
   new String(read(url,2*1024*1024,deadline),StandardCharsets.UTF_8),scope,now,maxAge);
  Set<String> tried=new HashSet<>();
  int index=0;
  while(index<items.size()){
   if(closed||Thread.currentThread().isInterrupted()||SystemClock.elapsedRealtime()>=deadline)break;
   long scanAt=items.get(index).at;
   RegionalItem bestItem=null;RadarCappi bestGrid=null;int bestCoverage=-1;
   boolean decodedAny=false;
   // Mesmo scan, radares diferentes: escolhe pela cobertura real do
   // escopo dos municipios, nao pela ordem que o STAC devolveu.
   while(index<items.size()&&items.get(index).at==scanAt){
    RegionalItem item=items.get(index++);
    if(tried.size()>=3||!tried.add(item.href))continue;
    try{
     RadarCappi grid=RadarCappi.decode(read(item.href,12*1024*1024,deadline));
     decodedAny=true;
     if(requireLocalReturns){
      if(!grid.hasLocalReturns(scope))continue;
     }else if(RadarCappi.nearest(grid.lat,(scope.south+scope.north)/2)<0||
              RadarCappi.nearest(grid.lon,(scope.west+scope.east)/2)<0)continue;
     int coverage=regionalCoverage(scope,grid::sample);
     if(coverage>bestCoverage){bestCoverage=coverage;bestItem=item;bestGrid=grid;}
    }catch(IOException unavailable){
     if(closed||Thread.currentThread().isInterrupted())throw unavailable;
    }
   }
   if(bestItem!=null){
    if(SystemClock.elapsedRealtime()>=deadline)return null;
    boolean echo=bestGrid.hasEcho(scope);
    // Sem eco real e com satelite na mao: satelite puro + pins
    // (quem chama devolve o satelite). Sem satelite, o hourly
    // ainda mostra o scan fresco sobre fundo escuro com pin.
    if(!echo&&satellite!=null)return new Regional(null,false,true);
    android.graphics.Bitmap image=RadarMapRender.render(geography,scope,bestGrid::sample,
     satellite==null?null:satellite.image,pins);
    if(SystemClock.elapsedRealtime()>=deadline){image.recycle();return null;}
    return new Regional(WeatherSatelliteClient.Frame.cappi(
     image,bestItem.at,scope,bestItem.owner,bestItem.radar,bestCoverage<18,satellite),echo,true);
   }
   // Scan mais novo decodificou mas nao tem eco/cobertura no escopo:
   // e o fato atual. Nunca voltar a scan antigo procurando eco --
   // quem chama cai para RainViewer/GOES frescos. So falha de
   // download do scan novo tenta o anterior ainda fresco.
   if(decodedAny)return new Regional(null,false,true);
  }
  return null;
 }

 /**
  * Fonte de eco CAPPI da sequencia: SO scans ja decodificados no
  * cache (history, teto atual de 2) -- sequenciar CAPPI baixando
  * .nc de ate 12 MB por timestamp nao e viavel no Fire Stick.
  * Sem scan cacheado do slot, o slot cai; RainViewer e a fonte
  * primaria da sequencia composta.
  */
 WeatherSatelliteClient.EchoSource cachedEchoSource(){
  return new WeatherSatelliteClient.EchoSource(){
   public List<Long> echoTimes(long now,long deadline){
    List<Long> times=new ArrayList<>();
    for(Long at:history.keySet())
     if(at<=now&&now-at<=60*60000L)times.add(at);
    Collections.sort(times);
    return times;
   }
   public WeatherSatelliteClient.Echo echo(long echoAt){
    Frame frame=history.get(echoAt);
    if(frame==null)return null;
    String credit="INPE / DECEA · "+String.join(" + ",frame.radars)
     +" · CAPPI 3 km";
    return new WeatherSatelliteClient.Echo(frame.at,
     WeatherSatelliteClient.Source.RADAR,credit,false,
     (geography,scope,base,pins,deadline)->
      RadarMapRender.render(geography,scope,frame::sample,base,pins,
       MapSequencePlan.WIDTH));
   }
  };
 }
 List<Long> times(long now)throws Exception{
  refresh(now,SystemClock.elapsedRealtime()+25000);return new ArrayList<>(catalog.keySet());
 }
 private void refresh(long now,long deadline)throws Exception{
  if(closed)throw new IOException("Cancelado");
  if(queried>0&&now>=queried&&now-queried<10*60000L){
   if(catalog.isEmpty())throw new IOException("Nova tentativa em até 10 minutos");
   return;
  }
  queried=now;
  String period=URLEncoder.encode(Instant.ofEpochMilli(now-3*3600000L)+"/"+Instant.ofEpochMilli(now),"UTF-8");
  String url=ROOT+"?collections="+COLLECTION+"&bbox=-47.8,-24.5,-45.5,-22.8&datetime="+period+"&limit=60";
  NavigableMap<Long,List<Item>> result=parseHistory(new String(read(url,4*1024*1024,deadline),StandardCharsets.UTF_8),now);
  if(result.isEmpty())throw new IOException("Histórico indisponível");
  catalog=result;
  history.keySet().retainAll(catalog.keySet());
 }
 RadarMapClient.Frame previous(long at,long now)throws Exception{
  Long prev=catalog.lowerKey(at);if(prev==null||at-prev>20*60000L)return null;
  return frame(prev,now);
 }
 Frame latest(long now)throws Exception{
  return latestWithin(now,50000);
 }
 Frame latestWithin(long now,long budget)throws Exception{
  long deadline=SystemClock.elapsedRealtime()+Math.max(1,Math.min(budget,50000));refresh(now,deadline);
  for(long at:catalog.descendingKeySet()){
   if(now-at>60*60000L||at>now)continue;
   try{return frame(at,now,Math.min(deadline,SystemClock.elapsedRealtime()+12000));}catch(IOException e){if(closed||Thread.currentThread().isInterrupted())throw e;if(SystemClock.elapsedRealtime()>=deadline)break;android.util.Log.w("ArgosRadar","Quadro "+at+" indisponível; tentando observação anterior",e);}
  }
  throw new IOException("Radar recente indisponível");
 }
 Frame frame(long at,long now)throws Exception{return frame(at,now,SystemClock.elapsedRealtime()+25000);}
 private Frame frame(long at,long now,long deadline)throws Exception{
  if(closed||at>now||now-at>180*60000L)throw new IOException("Quadro indisponível");
  Frame existing=history.get(at);if(existing!=null)return existing;
  List<Item> items=catalog.get(at);if(items==null)throw new IOException("Quadro não publicado");
  List<RadarCappi> grids=new ArrayList<>();List<String> radars=new ArrayList<>();
  for(Item item:items){
   try{
    RadarCappi grid=RadarCappi.decode(read(item.href,12*1024*1024,Math.min(deadline,SystemClock.elapsedRealtime()+8000)));
    if(closed)throw new IOException("Cancelado");
    grids.add(grid);radars.add(item.radar.equals("saoroque")?"São Roque":"Pico do Couto");
   }catch(IOException failure){if(closed)throw failure;}
  }
  if(grids.isEmpty()||closed)throw new IOException("Radar indisponível");
  Frame result=new Frame(at,radars,grids);history.put(at,result);
  while(history.size()>2)history.remove(history.keySet().iterator().next());
  return result;
 }
 private byte[] read(String address,int limit,long deadline)throws IOException{
  if(closed||Thread.currentThread().isInterrupted())throw new IOException("Cancelado");
  long left=deadline-SystemClock.elapsedRealtime();if(left<=0)throw new IOException("Tempo esgotado");
  HttpURLConnection c=(HttpURLConnection)new URL(address).openConnection();connection=c;
  c.setInstanceFollowRedirects(false);c.setConnectTimeout((int)Math.min(5000,left));c.setReadTimeout((int)Math.min(8000,left));
  c.setRequestProperty("User-Agent","ArgosOrbisTV/"+BuildConfig.VERSION_NAME);
  try{
   if(closed||c.getResponseCode()!=200||c.getContentLengthLong()>limit)throw new IOException("Fonte indisponível");
   ByteArrayOutputStream out=new ByteArrayOutputStream();
   try(InputStream in=c.getInputStream()){
    byte[] buf=new byte[8192];int n;
    while((n=in.read(buf))!=-1){
     if(closed||Thread.currentThread().isInterrupted()||SystemClock.elapsedRealtime()>deadline||out.size()+n>limit)throw new IOException("Limite de leitura");
     out.write(buf,0,n);
    }
   }
   return out.toByteArray();
  }finally{connection=null;c.disconnect();}
 }
 public void close(){closed=true;HttpURLConnection c=connection;if(c!=null)c.disconnect();}
}
