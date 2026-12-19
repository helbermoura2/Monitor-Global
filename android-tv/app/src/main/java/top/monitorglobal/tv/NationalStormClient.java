package top.monitorglobal.tv;
import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.json.*;

/** The shared national service selects candidates only. Decode two observed INPE files locally. */
final class NationalStormClient implements AutoCloseable {
 static final String CATALOG="https://black-sky-9ba0.terrestre.workers.dev/national-weather-monitor";
 static final String LIGHTNING="https://raw.githubusercontent.com/helbermoura2/Monitor-Global/main/data/goes-19-lightning.json";
 static final String METAR="https://aviationweather.gov/api/data/metar?bbox=-35,-75,6,-28&format=json";
 static final long LIGHTNING_MAX_AGE=35*60000L;
 static final String STAC="https://data.inpe.br/bdc/stac/v1/search";
 static final String COLLECTION="br-weather-radar-cappi-1";
 static final class Pair {
  final String radar,owner;final long at,previousAt;final double[] bounds;
  Pair(String radar,String owner,long at,long previousAt,double[] bounds){this.radar=radar;this.owner=owner;this.at=at;this.previousAt=previousAt;this.bounds=bounds;}
  String key(){return owner+"/"+radar;}
 }
 interface Reader {byte[] read(String address,int limit,long deadline)throws Exception;default void close(){}}
 static final class Scan {
  final String cursor,status,radarKey;final WeatherSatelliteClient.Frame frame;final Forecast forecast;
  Scan(String cursor,String status,WeatherSatelliteClient.Frame frame){this(cursor,status,frame,cursor);}
  Scan(String cursor,String status,WeatherSatelliteClient.Frame frame,String radarKey){this(cursor,status,frame,radarKey,null);}
  Scan(String cursor,String status,WeatherSatelliteClient.Frame frame,String radarKey,Forecast forecast){
   this.cursor=cursor;this.status=status;this.frame=frame;this.radarKey=radarKey;this.forecast=forecast;
  }
 }
 private final Context context;private final Reader reader;private volatile boolean closed;
 NationalStormClient(Context c){this(c,new Network());}
 NationalStormClient(Context c,Reader reader){context=c;this.reader=reader;}
 static boolean token(String s){return s!=null&&s.matches("[A-Za-z0-9_-]{1,64}");}
 static boolean bounds(double[] b){return b.length==4&&Double.isFinite(b[0])&&Double.isFinite(b[1])&&Double.isFinite(b[2])&&Double.isFinite(b[3])&&b[0]>=-85&&b[2]<=-20&&b[1]>=-40&&b[3]<=15&&b[2]>b[0]&&b[3]>b[1]&&b[2]-b[0]<=10&&b[3]-b[1]<=10;}
 static List<Pair> parse(String raw,long now)throws JSONException{
  JSONObject root=new JSONObject(raw);if(!"national-meteo-v1".equals(root.optString("policy"))||!"catalogue-only".equals(root.optString("tracking")))throw new JSONException("Contrato nacional incompatível");
  JSONObject r=root.getJSONObject("radar");if("unavailable".equals(r.optString("status")))return Collections.emptyList();
  JSONArray rows=r.getJSONArray("pairs");if(rows.length()>100)throw new JSONException("Catálogo extenso");Map<String,Pair> out=new TreeMap<>();
  for(int i=0;i<rows.length();i++){JSONObject p=rows.optJSONObject(i);if(p==null||!"radar_pair".equals(p.optString("kind")))continue;
   String owner=p.optString("owner"),radar=p.optString("radar");long at=p.optLong("at",0),previous=p.optLong("previousAt",0);
   if(!token(owner)||!token(radar)||at>now||now-at>StormTrack.MAX_AGE||previous<=0||at-previous<StormTrack.MIN_INTERVAL||at-previous>StormTrack.MAX_INTERVAL)continue;
   JSONArray arr=p.optJSONArray("bounds");if(arr==null||arr.length()!=4)continue;double[] b=new double[4];for(int j=0;j<4;j++)b[j]=arr.optDouble(j,Double.NaN);if(!bounds(b))continue;
   Pair item=new Pair(radar,owner,at,previous,b),old=out.get(item.key());if(old==null||old.at<at)out.put(item.key(),item);
  }return new ArrayList<>(out.values());
 }
 static Pair choose(List<Pair> pairs,String cursor){if(pairs.isEmpty())return null;for(Pair p:pairs)if(p.key().compareTo(cursor)>0)return p;return pairs.get(0);}
 static String allowedAsset(String address,Pair p,long at){
  return allowedAsset(address,p.owner,p.radar,at);
 }
 static String allowedAsset(String address,String owner,String radar,long at){
  try{URI u=URI.create(address);String stamp=DateTimeFormatter.ofPattern("uuuuMMddHHmm",Locale.ROOT).withZone(ZoneOffset.UTC).format(Instant.ofEpochMilli(at));
   if(!token(owner)||!token(radar)||!"https".equals(u.getScheme())||!"data.inpe.br".equals(u.getHost())||u.getUserInfo()!=null||u.getPort()!=-1||u.getQuery()!=null||u.getFragment()!=null)return null;
   String path="/bdc/data/br-weather-radar-cappi/"+owner+"/"+radar+"/cappi/cappi3km_nc/"+stamp.substring(0,4)+"/"+stamp.substring(4,6)+"/cappi3km_"+stamp+".nc";
   return path.equals(u.getRawPath())?address:null;
  }catch(RuntimeException e){return null;}
 }
 static String[] assets(String json,Pair p)throws JSONException{
  JSONObject root=new JSONObject(json);if(!"FeatureCollection".equals(root.optString("type")))throw new JSONException("STAC inválido");
  JSONArray all=root.getJSONArray("features");if(all.length()>100)throw new JSONException("STAC extenso");String[] urls=new String[2];
  for(int i=0;i<all.length();i++)try{JSONObject f=all.getJSONObject(i),props=f.getJSONObject("properties");if(!COLLECTION.equals(f.optString("collection"))||!p.radar.equals(props.optString("radar"))||!p.owner.equals(props.optString("owner")))continue;
   long at=Instant.parse(props.getString("datetime")).toEpochMilli();int n=at==p.previousAt?0:at==p.at?1:-1;if(n<0)continue;
   JSONObject asset=f.getJSONObject("assets").getJSONObject("cappi3km");
   String url=allowedAsset(asset.getString("href"),p,at);if(url!=null){if(urls[n]!=null&&!urls[n].equals(url))throw new IllegalStateException("duplicate");urls[n]=url;}
  }catch(JSONException|java.time.DateTimeException ignored){}
  if(urls[0]==null||urls[1]==null||urls[0].equals(urls[1]))throw new JSONException("Par de arquivos indisponível");return urls;
 }
 private String readText(String url,int limit,long deadline)throws Exception{return new String(reader.read(url,limit,deadline),StandardCharsets.UTF_8);}
 Forecast environment(long now)throws Exception{
  return environment(new JSONObject(readText(CATALOG,200000,SystemClock.elapsedRealtime()+65000)),now);
 }
 private static Forecast environment(JSONObject root,long now)throws Exception{
  if(!"national-meteo-v1".equals(root.optString("policy")))throw new JSONException("Contrato nacional incompatível");
  JSONObject data=root.getJSONObject("forecast");
  Forecast forecast=forecast(root,now);
  if(forecast.at==0||now-forecast.at>=4*3600000L||data.optLong("validUntil",0)<=now||
    data.optInt("environmentValid",0)<=0)throw new IOException("Triagem indisponível");
  return forecast;
 }
 static final class ExperimentalScan {
  final List<StormTrack> candidates=new ArrayList<>();
  final int eligible;
  int compared;
  String cursor;
  ExperimentalScan(int eligible,String cursor){this.eligible=eligible;this.cursor=cursor;}
 }

 ExperimentalScan experimental(long now,String cursor)throws Exception{
  String raw=readText(CATALOG,200000,SystemClock.elapsedRealtime()+65000);
  List<Pair> pairs=parse(raw,now);
  Forecast model=environment(new JSONObject(raw),now);
  ExperimentalScan result=new ExperimentalScan(pairs.size(),cursor);
  BrazilGeoStates states=BrazilGeoStates.load(context);
  if(states==null)throw new IOException("Contorno estadual indisponível");
  long deadline=SystemClock.elapsedRealtime()+55000;
  for(Pair pair:rotation(pairs,cursor,3)){
   if(closed||Thread.currentThread().isInterrupted()||SystemClock.elapsedRealtime()>=deadline)break;
   result.cursor=pair.key();
   try{
    RadarCappi[] grids=loadPair(pair,Math.min(deadline,SystemClock.elapsedRealtime()+22000));
    List<StormTrack> tracks=StormTrack.match(grids[0],grids[1],pair.previousAt,pair.at,System.currentTimeMillis());
    result.compared++;
    for(StormTrack track:tracks){
     if(states.fromCoordinates(track.lon,track.lat)==null||!matchesEnvironment(track,model))continue;
     if(result.candidates.stream().noneMatch(old->StormTrack.distance(old.lat,old.lon,track.lat,track.lon)<=12)){
      result.candidates.add(track);
     }
    }
   }catch(Exception unavailable){
    // A radar without comparable files contributes no coverage in this round.
   }
  }
  return result;
 }

 static boolean matchesEnvironment(StormTrack track,Forecast model){
  if(track.peak<50||track.previousPeak<50)return false;
  for(Potential sample:model.potential){
   if(Math.abs(sample.at-track.at)<=3600000L&&
     StormTrack.distance(sample.lat,sample.lon,track.lat,track.lon)<=75)return true;
  }
  return false;
 }

 enum Phenomenon { LIGHTNING, THUNDER, VICINITY_THUNDER, HAIL }
 static final class Observation {
  final double lon,lat;
  final long start,end;
  final int count;
  final BrazilGeoStates.State state;
  final Phenomenon kind;
  final String station;
  Observation(double lon,double lat,long start,long end,int count,BrazilGeoStates.State state,Phenomenon kind,String station){
   this.lon=lon;this.lat=lat;this.start=start;this.end=end;this.count=count;this.state=state;this.kind=kind;this.station=station;
  }
  boolean fresh(long now){return end<=now&&now-end<=(kind==Phenomenon.LIGHTNING?LIGHTNING_MAX_AGE:60*60000L);}
  String title(){
   switch(kind){
    case HAIL:return "GRANIZO REGISTRADO";
    case THUNDER:return "TROVOADA REGISTRADA";
    case VICINITY_THUNDER:return "TROVOADA NAS PROXIMIDADES";
    default:return "RAIOS DETECTADOS";
   }
  }
 }
 List<Observation> observations(long now){
  BrazilGeoStates states=BrazilGeoStates.load(context);
  if(states==null)return Collections.emptyList();
  List<Observation> out=new ArrayList<>();
  try{out.addAll(metar(new JSONArray(readText(METAR,300000,SystemClock.elapsedRealtime()+10000)),now,states));}
  catch(Exception unavailable){}
  try{out.addAll(lightning(new JSONObject(readText(LIGHTNING,900000,SystemClock.elapsedRealtime()+10000)),now,states,true));}
  catch(Exception unavailable){}
  return out;
 }
 static List<Observation> metar(JSONArray rows,long now,BrazilGeoStates states){
  if(rows.length()>600)return Collections.emptyList();
  Map<String,Observation> byStation=new TreeMap<>();
  for(int i=0;i<rows.length();i++){
   JSONObject row=rows.optJSONObject(i);
   if(row==null)continue;
   String station=row.optString("icaoId");
   if(!station.matches("S[BDNSW][A-Z]{2}"))continue;
   long seconds=row.optLong("obsTime",0);
   if(seconds<now/1000-3600||seconds>now/1000)continue;
   double lon=row.optDouble("lon"),lat=row.optDouble("lat");
   if(!Double.isFinite(lon)||!Double.isFinite(lat))continue;
   BrazilGeoStates.State state=states.fromCoordinates(lon,lat);
   if(state==null)continue;
   long at=seconds*1000;
   Observation previous=byStation.get(station);
   if(previous!=null&&previous.end>at)continue;
   Phenomenon kind=metarPhenomenon(row.optString("wxString"));
   // A newer report without the phenomenon supersedes an older report at the same station.
   byStation.put(station,new Observation(lon,lat,at,at,0,state,kind,station));
  }
  List<Observation> out=new ArrayList<>();
  for(Observation observation:byStation.values())if(observation.kind!=null)out.add(observation);
  return out;
 }
 private static Phenomenon metarPhenomenon(String weather){
  Phenomenon result=null;
  for(String token:weather.trim().split("\\s+")){
   if(token.matches("[+-]?(TS|SH)?(?:DZ|RA|SN|SG|IC|PL|GR|GS|UP)*GR(?:DZ|RA|SN|SG|IC|PL|GR|GS|UP)*"))return Phenomenon.HAIL;
   if(token.matches("[+-]?TS(?:DZ|RA|SN|SG|IC|PL|GS|UP)*"))result=Phenomenon.THUNDER;
   else if(token.equals("VCTS")&&result==null)result=Phenomenon.VICINITY_THUNDER;
  }
  return result;
 }
 static List<Observation> lightning(JSONObject root,long now,BrazilGeoStates states){
  return lightning(root,now,states,false);
 }
 private static List<Observation> lightning(JSONObject root,long now,BrazilGeoStates states,boolean local){
  long start=root.optLong("start",0),end=root.optLong("end",0);
  JSONArray cells=root.optJSONArray("cells");
  if(root.optInt("version")!=1||!"NOAA GOES-19 GLM".equals(root.optString("source"))||
    root.optDouble("resolution")!=.25||root.optInt("expected")!=45||
    root.optInt("files")<38||root.optInt("files")>45||start<=0||end>now||
    now-end>LIGHTNING_MAX_AGE||end-start<11*60000L||end-start>16*60000L||
    cells==null||cells.length()>8000)return Collections.emptyList();
  Map<String,Observation> byState=new TreeMap<>();
  for(int i=0;i<cells.length();i++){
   JSONArray cell=cells.optJSONArray(i);
   if(cell==null||cell.length()!=3)continue;
   double lon=cell.optDouble(0),lat=cell.optDouble(1);
   int count=cell.optInt(2,0);
   if(!Double.isFinite(lon)||!Double.isFinite(lat)||lon< -75||lon> -28||lat< -35||lat>6||count<=0)continue;
   BrazilGeoStates.State state=states.fromCoordinates(lon,lat);
   if(state==null)continue;
   if(local&&!StormMonitor.inLiberdade(lat,lon))continue;
   Observation previous=byState.get(state.uf);
   if(previous==null||count>previous.count)byState.put(state.uf,new Observation(lon,lat,start,end,count,state,Phenomenon.LIGHTNING,""));
  }
  return new ArrayList<>(byState.values());
 }
 /**
  * Janelas GLM para o mapa animado: evolucao real 3x5 min quando
  * o JSON traz windows5 valido (3 janelas contiguas de ~5 min,
  * arquivos suficientes, fim fresco no gate de 35 min); senao a
  * janela unica de 15 min de hoje, rotulada, sem fingir evolucao.
  * Celulas cruas lon/lat/contagem (teto de desenho no plano).
  */
 List<MapSequencePlan.LightningWindow> lightningWindows(long now){
  try{
   return lightningWindows(new JSONObject(
    readText(LIGHTNING,900000,SystemClock.elapsedRealtime()+10000)),now);
  }catch(Exception unavailable){return Collections.emptyList();}
 }
 static List<MapSequencePlan.LightningWindow> lightningWindows(
     JSONObject root,long now){
  if(root==null||root.optInt("version")!=1
    ||!"NOAA GOES-19 GLM".equals(root.optString("source"))
    ||root.optDouble("resolution")!=.25)return Collections.emptyList();
  JSONArray slices=root.optJSONArray("windows5");
  if(slices!=null&&slices.length()==3){
   List<MapSequencePlan.LightningWindow> out=new ArrayList<>();
   long previousEnd=0;boolean valid=true;
   for(int i=0;i<3&&valid;i++){
    JSONObject slice=slices.optJSONObject(i);
    if(slice==null){valid=false;break;}
    long start=slice.optLong("start",0),end=slice.optLong("end",0);
    int files=slice.optInt("files",0),expected=slice.optInt("expected",0);
    // Cobertura honesta: >=85% dos arquivos de 20 s da janela.
    if(start<=0||end<=start||end>now||now-end>LIGHTNING_MAX_AGE
      ||end-start<3*60000L||end-start>7*60000L
      ||expected!=15||files<13||files>15
      ||previousEnd>0&&Math.abs(start-previousEnd)>90000L){
     valid=false;break;
    }
    List<double[]> cells=lightningCells(slice.optJSONArray("cells"));
    if(cells==null){valid=false;break;}
    out.add(new MapSequencePlan.LightningWindow(start,end,cells));
    previousEnd=end;
   }
   if(valid&&out.size()==3)return out;
  }
  long start=root.optLong("start",0),end=root.optLong("end",0);
  if(root.optInt("expected")!=45||root.optInt("files")<38
    ||root.optInt("files")>45||start<=0||end>now
    ||now-end>LIGHTNING_MAX_AGE||end-start<11*60000L
    ||end-start>16*60000L)return Collections.emptyList();
  List<double[]> cells=lightningCells(root.optJSONArray("cells"));
  if(cells==null)return Collections.emptyList();
  return Collections.singletonList(
   new MapSequencePlan.LightningWindow(start,end,cells));
 }
 private static List<double[]> lightningCells(JSONArray rows){
  if(rows==null||rows.length()>8000)return null;
  List<double[]> out=new ArrayList<>();
  for(int i=0;i<rows.length();i++){
   JSONArray cell=rows.optJSONArray(i);
   if(cell==null||cell.length()!=3)continue;
   double lon=cell.optDouble(0),lat=cell.optDouble(1);
   int count=cell.optInt(2,0);
   if(!Double.isFinite(lon)||!Double.isFinite(lat)
     ||lon<-75||lon>-28||lat<-35||lat>6||count<=0)continue;
   out.add(new double[]{lon,lat,count});
  }
  return out;
 }
 static final class Risk {
  final double lat,lon;final int score;final boolean hail;final long at;final String models;
  Risk(double lat,double lon,int score,boolean hail,long at,String models){
   this.lat=lat;this.lon=lon;this.score=score;this.hail=hail;this.at=at;this.models=models;
  }
  boolean hailInNextHour(long now){return hail&&at>now-3600000L&&at<=now+3600000L;}
 }
 private static String modelNames(JSONArray models){
  boolean icon=false,gfs=false;
  for(int i=0;models!=null&&i<models.length();i++){
   icon|="icon_seamless".equals(models.optString(i));
   gfs|="ncep_gfs_seamless".equals(models.optString(i));
  }
  return icon&&gfs?"ICON + GFS":icon?"ICON":gfs?"GFS":"Open-Meteo";
 }
 static final class Potential {
  final double lat,lon;
  final long at;
  final String models;
  Potential(double lat,double lon,long at,String models){this.lat=lat;this.lon=lon;this.at=at;this.models=models;}
  boolean nearTerm(long now){return at>now-3600000L&&at<=now+3600000L;}
  String label(){return "POTENCIAL SEVERO · MODELO "+models+" · "+BrDates.time(at);}
 }
 private static void addPotential(List<Potential> out,JSONArray periods,double lat,double lon,long now){
  for(int i=0;periods!=null&&i<Math.min(6,periods.length());i++){
   JSONObject period=periods.optJSONObject(i);if(period==null)continue;
   long at=period.optLong("at",0);
   if(at<=now-3600000L||at>now+6*3600000L)continue;
   JSONArray profiles=period.optJSONArray("profiles"),models=new JSONArray();
   for(int j=0;profiles!=null&&j<Math.min(2,profiles.length());j++){
    JSONObject profile=profiles.optJSONObject(j);if(profile==null)continue;
    String model=profile.optString("model");
    if(!"icon_seamless".equals(model)&&!"ncep_gfs_seamless".equals(model))continue;
    double cape=profile.optDouble("cape"),shear=profile.optDouble("shear850500");
    if(Double.isFinite(cape)&&cape>=1000&&Double.isFinite(shear)&&shear>=15)models.put(model);
   }
   if(models.length()>0)out.add(new Potential(lat,lon,at,modelNames(models)));
  }
 }
 static final class Forecast {
  final List<Risk> risks;final List<Potential> potential;final int valid,total;final long at;
  Forecast(List<Risk> risks,List<Potential> potential,int valid,int total,long at){
   this.risks=risks;this.potential=potential;this.valid=valid;this.total=total;this.at=at;
  }
  Potential nearbyPotential(double lat,double lon,long now){
   Potential best=null;
   double nearest=75;
   for(Potential candidate:potential){
    if(!candidate.nearTerm(now))continue;
    double distance=StormTrack.distance(lat,lon,candidate.lat,candidate.lon);
    if(distance>nearest||distance==nearest&&best!=null&&candidate.at>=best.at)continue;
    best=candidate;nearest=distance;
   }
   return best;
  }
  String coverage(){
   if(valid<=0)return "previsão indisponível";
   int hail=0;for(Risk risk:risks)if(risk.hail)hail++;
   return "previsão 6 h · "+valid+"/"+total+" pontos · "+
    (risks.isEmpty()?"sem sinal de trovoada nos pontos válidos":risks.size()+" com sinal de trovoada, "+hail+" com possibilidade de granizo");
  }
 }
 static Forecast forecast(JSONObject root,long now){
  List<Risk> risks=new ArrayList<>();List<Potential> potential=new ArrayList<>();JSONObject f=root.optJSONObject("forecast");
  if(f==null||"unavailable".equals(f.optString("status")))return new Forecast(risks,potential,0,0,0);
  long at=f.optLong("at",0);JSONArray samples=f.optJSONArray("samples");
  if(at<=0||at>now+60000L||now-at>4*3600000L||samples==null||samples.length()>200)return new Forecast(risks,potential,0,0,0);
  int valid=0,total=Math.max(samples.length(),Math.min(200,f.optInt("total",samples.length())));
  for(int i=0;i<samples.length();i++){
   JSONObject p=samples.optJSONObject(i);if(p==null)continue;
   double lat=p.optDouble("lat",Double.NaN),lon=p.optDouble("lon",Double.NaN);
   if(!Double.isFinite(lat)||!Double.isFinite(lon)||lat< -35||lat>6||lon< -75||lon> -28)continue;
   addPotential(potential,p.optJSONArray("potential"),lat,lon,now);
   if(p.optInt("validHours",0)<=0)continue;
   valid++;JSONArray signals=p.optJSONArray("signals");if(signals==null||signals.length()>12)continue;
   Risk best=null;
   for(int j=0;j<signals.length();j++){JSONObject s=signals.optJSONObject(j);if(s==null)continue;
    long time=s.optLong("at",0);int code=s.optInt("code",-1);
    if(time<=now-3600000L||time>now+6*3600000L||(code!=95&&code!=96&&code!=99))continue;
    boolean hail=code==96||code==99;
    int value=(code==95?2:4)+("both".equals(s.optString("agreement"))?2:0)+(time<=now+2*3600000L?2:0);
    Risk next=new Risk(lat,lon,value,hail,time,modelNames(s.optJSONArray(hail?"hailModels":"stormModels")));
    if(best==null||next.hailInNextHour(now)&&!best.hailInNextHour(now)||
       next.hailInNextHour(now)==best.hailInNextHour(now)&&stronger(next,best))best=next;
   }
   if(best!=null)risks.add(best);
  }
  return new Forecast(risks,potential,valid,total,at);
 }
 static boolean stronger(Risk a,Risk b){
  if(a.hail!=b.hail)return a.hail;
  if(a.score!=b.score)return a.score>b.score;
  return a.at<b.at;
 }
 static int riskScore(Pair pair,Forecast forecast){
  int score=0;for(Risk r:forecast.risks)if(r.lon>=pair.bounds[0]&&r.lon<=pair.bounds[2]&&r.lat>=pair.bounds[1]&&r.lat<=pair.bounds[3])score=Math.max(score,r.score);return score;
 }
 static final class Candidate {final Pair pair;final boolean regular;Candidate(Pair pair,boolean regular){this.pair=pair;this.regular=regular;}}
 static List<Candidate> plan(List<Pair> pairs,String cursor,Forecast forecast){
  List<Pair> regular=rotation(pairs,cursor,6),priority=new ArrayList<>(pairs);Set<String> reserved=new HashSet<>();
  for(Pair p:regular)reserved.add(p.key());
  priority.removeIf(p->reserved.contains(p.key())||riskScore(p,forecast)<=0);
  priority.sort(Comparator.<Pair>comparingInt(p->riskScore(p,forecast)).reversed().thenComparing(Pair::key));
  List<Candidate> out=new ArrayList<>();
  for(int i=0;i<regular.size();i++){
   out.add(new Candidate(regular.get(i),true));
   if((i==0||i==2)&&!priority.isEmpty()&&out.size()<8)out.add(new Candidate(priority.remove(0),false));
  }
  return out;
 }
 Scan scan(long now,String cursor)throws Exception{
  return scan(now,cursor,Collections.emptyMap());
 }
 Scan scan(long now,String cursor,Map<String,Long> cooldowns)throws Exception{
  if(closed)throw new IOException("Cancelado");
  String raw=readText(CATALOG,200000,SystemClock.elapsedRealtime()+65000);
  List<Pair> pairs=new ArrayList<>(parse(raw,now));JSONObject data=new JSONObject(raw);Forecast forecast=forecast(data,now);
  pairs.removeIf(pair->StormMonitor.LIBERDADE_LON<pair.bounds[0]||StormMonitor.LIBERDADE_LON>pair.bounds[2]
   ||StormMonitor.LIBERDADE_LAT<pair.bounds[1]||StormMonitor.LIBERDADE_LAT>pair.bounds[3]);
  forecast=new Forecast(
   forecast.risks.stream().filter(risk->StormMonitor.inLiberdade(risk.lat,risk.lon)).collect(java.util.stream.Collectors.toList()),
   forecast.potential.stream().filter(point->StormMonitor.inLiberdade(point.lat,point.lon)).collect(java.util.stream.Collectors.toList()),
   forecast.valid,forecast.total,forecast.at);
  List<Candidate> batch=plan(pairs,cursor,forecast);
  if(batch.isEmpty())return new Scan(cursor,"Liberdade · São Paulo – SP · "+
   ("unavailable".equals(data.getJSONObject("radar").optString("status"))?"catálogo de radar indisponível":"sem pares recentes de radar"),null,"",forecast);
  long deadline=SystemClock.elapsedRealtime()+120000;int inspected=0;String nextCursor=cursor,bestKey="";WeatherSatelliteClient.Frame best=null;
  try{
   for(Candidate candidate:batch){
    if(closed||Thread.currentThread().isInterrupted()||SystemClock.elapsedRealtime()>=deadline)break;
    Pair pair=candidate.pair;long delivered=cooldowns.getOrDefault(pair.key(),0L);
    boolean show=delivered<=0||delivered>now||now-delivered>=StormMonitor.COOLDOWN;
    Scan result=scanPair(pair,Math.min(deadline,SystemClock.elapsedRealtime()+24000),show);
    inspected++;if(candidate.regular)nextCursor=pair.key();
    if(result.frame!=null){
     if(best==null||stronger(result.frame,best)){if(best!=null)best.close();best=result.frame;bestKey=pair.key();}else result.frame.close();
    }
   }
   if(closed||Thread.currentThread().isInterrupted()){if(best!=null){best.close();best=null;}return new Scan(nextCursor,"Varredura cancelada",null);}
   Scan result=new Scan(nextCursor,"Liberdade · São Paulo – SP · "+inspected+"/"+pairs.size()+" radares elegíveis nesta rodada · cobertura parcial"+(best==null?"":" · núcleo observado "+best.scope.name),best,bestKey,forecast);
   best=null;return result;
  }finally{if(best!=null)best.close();}
 }
 static boolean stronger(WeatherSatelliteClient.Frame a,WeatherSatelliteClient.Frame b){
  if(a.storm.hailPossible()!=b.storm.hailPossible())return a.storm.hailPossible();
  return a.storm.peak>b.storm.peak||(a.storm.peak==b.storm.peak&&a.at>b.at);
 }
 static List<Pair> rotation(List<Pair> pairs,String cursor,int limit){
  List<Pair> sorted=new ArrayList<>(pairs);sorted.sort(Comparator.comparing(Pair::key));
  List<Pair> result=new ArrayList<>();if(sorted.isEmpty()||limit<=0)return result;
  Pair first=choose(sorted,cursor);int start=sorted.indexOf(first);
  for(int i=0;i<Math.min(limit,sorted.size());i++)result.add(sorted.get((start+i)%sorted.size()));
  return result;
 }
 private RadarCappi[] loadPair(Pair pair,long deadline)throws Exception{
   String bbox=String.format(Locale.ROOT,"%.5f,%.5f,%.5f,%.5f",pair.bounds[0],pair.bounds[1],pair.bounds[2],pair.bounds[3]);
   String url=STAC+"?collections="+COLLECTION+"&bbox="+bbox+"&datetime="+URLEncoder.encode(Instant.ofEpochMilli(pair.previousAt)+"/"+Instant.ofEpochMilli(pair.at),"UTF-8")+"&limit=100";
   String[] links=assets(readText(url,2*1024*1024,deadline),pair);
   return new RadarCappi[]{RadarCappi.decode(reader.read(links[0],12*1024*1024,deadline)),
    RadarCappi.decode(reader.read(links[1],12*1024*1024,deadline))};
 }
 private Scan scanPair(Pair pair,long deadline,boolean show){
  try{
   RadarCappi[] grids=loadPair(pair,deadline);
   RadarCappi a=grids[0],b=grids[1];
   if(closed||Thread.currentThread().isInterrupted())throw new IOException("Cancelado");
   BrazilGeoStates states=BrazilGeoStates.load(context);if(states==null)throw new IOException("Contorno estadual indisponível");
   for(StormTrack t:StormTrack.match(a,b,pair.previousAt,pair.at,System.currentTimeMillis())){
    if(!StormMonitor.inLiberdade(t.lat,t.lon))continue;
    BrazilGeoStates.State state=states.fromCoordinates(t.lon,t.lat);if(state==null)continue;
    if(!show)return new Scan(pair.key(),"Núcleo observado · intervalo de repetição ativo",null);
    double half=Math.max(1.5,Math.max(Math.abs(t.lon-t.previousLon),Math.abs(t.lat-t.previousLat))+1);
    InfraredPlan.Scope scope=new InfraredPlan.Scope(state.uf,t.lon-half,t.lat-half*1.1,t.lon+half,t.lat+half*1.1);
    try(WeatherSatelliteClient geo=new WeatherSatelliteClient(context)){
     // Base satelite do mesmo escopo sob o eco do nucleo; sem
     // GOES fresco, fundo escuro premium -- nunca cinza.
     WeatherSatelliteClient.Frame satellite=null;
     long left=deadline-SystemClock.elapsedRealtime();
     if(left>1500&&!closed){
      try{satellite=geo.latest(scope,System.currentTimeMillis(),
       Math.min(6000,left-1000));}
      catch(Exception|OutOfMemoryError unavailable){satellite=null;}
     }
     Bitmap image;
     try{
      image=RadarMapRender.render(geo,scope,b::sample,
       satellite==null?null:satellite.image,java.util.Collections.emptyList());
     }catch(Exception|OutOfMemoryError e){
      if(satellite!=null)satellite.close();throw e;
     }
     t.projection=StormLocation.project(context,t);
     try{Canvas c=new Canvas(image);WeatherBroadcastCartography.states(context,c,scope);drawTrack(c,scope,t);
      StormLocation location=StormLocation.near(context,state,t);
      if(location!=null)location.draw(c,geo,scope);
      if(closed||!t.fresh(System.currentTimeMillis())){
       image.recycle();if(satellite!=null)satellite.close();
       return new Scan(pair.key(),"Observação vencida",null);
      }
      WeatherSatelliteClient.Frame frame=WeatherSatelliteClient.Frame.storm(
       image,t,scope,pair.owner,pair.radar,"Liberdade · São Paulo – SP",satellite);
      if(satellite!=null)satellite.close();
      return new Scan(pair.key(),"Núcleo intenso observado · "+state.uf,frame);
     }catch(Exception|OutOfMemoryError e){
      image.recycle();if(satellite!=null)satellite.close();throw e;
     }
    }
   }
   return new Scan(pair.key(),"Par analisado · nenhum núcleo elegível neste radar (cobertura parcial)",null);
  }catch(Exception error){return new Scan(pair.key(),"Par indisponível ou incompatível · "+pair.radar,null);}
 }
 static void drawTrack(Canvas c,InfraredPlan.Scope scope,StormTrack t){
  Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);float x=scope.x(t.lon),y=scope.y(t.lat),a=scope.x(t.previousLon),b=scope.y(t.previousLat);p.setColor(0xffffd778);p.setStrokeWidth(8);p.setStyle(Paint.Style.STROKE);c.drawCircle(x,y,20,p);
  if(Double.isFinite(t.bearing)){c.drawLine(a,b,x,y,p);double angle=Math.atan2(y-b,x-a);Path arrow=new Path();arrow.moveTo(x,y);arrow.lineTo(x-30*(float)Math.cos(angle-.5),y-30*(float)Math.sin(angle-.5));arrow.moveTo(x,y);arrow.lineTo(x-30*(float)Math.cos(angle+.5),y-30*(float)Math.sin(angle+.5));c.drawPath(arrow,p);}
  if(t.projection!=null&&t.projection.confident){
   // Projected straight-line path for the next hour (estimate, capped by the scope).
   double hours=t.projection.hasCity()?t.projection.etaMinutes/60.0:1.0;
   double dist=t.speed*hours,heading=Math.toRadians(t.bearing);
   double destLat=t.lat+dist*Math.cos(heading)/111.32;
   double destLon=t.lon+dist*Math.sin(heading)/(111.32*Math.cos(Math.toRadians(t.lat)));
   float dx=scope.x(destLon),dy=scope.y(destLat);
   p.setStrokeWidth(5);c.drawLine(x,y,dx,dy,p);c.drawCircle(dx,dy,12,p);
  }
  p.setStyle(Paint.Style.FILL);p.setTextSize(36);p.setTypeface(Typeface.DEFAULT_BOLD);p.setShadowLayer(4,0,0,Color.BLACK);String text=t.movement();c.drawText(text,Math.max(8,Math.min(x+26,InfraredPlan.WIDTH-p.measureText(text)-8)),Math.max(40,y-28),p);
 }
 public void close(){closed=true;reader.close();}
 private static final class Network implements Reader{
  private volatile boolean closed;private volatile HttpURLConnection active;
  public byte[] read(String address,int limit,long deadline)throws Exception{
   URI u=URI.create(address);if(closed||Thread.currentThread().isInterrupted()||!"https".equals(u.getScheme())||u.getPort()!=-1||u.getUserInfo()!=null||u.getFragment()!=null||!(address.equals(CATALOG)||address.equals(LIGHTNING)||address.equals(METAR)||"data.inpe.br".equals(u.getHost())&&(u.getPath().equals("/bdc/stac/v1/search")||u.getQuery()==null&&u.getRawPath().matches("/bdc/data/br-weather-radar-cappi/[A-Za-z0-9_-]{1,64}/[A-Za-z0-9_-]{1,64}/cappi/cappi3km_nc/[0-9]{4}/[0-9]{2}/cappi3km_[0-9]{12}[.]nc"))))throw new IOException("Fonte inválida");
   long remaining=deadline-SystemClock.elapsedRealtime();if(remaining<=0)throw new IOException("Tempo esgotado");
   HttpURLConnection c=(HttpURLConnection)u.toURL().openConnection();active=c;c.setInstanceFollowRedirects(false);c.setConnectTimeout((int)Math.min(5000,remaining));c.setReadTimeout((int)Math.min(address.equals(CATALOG)?65000:8000,remaining));c.setRequestProperty("User-Agent","ArgosOrbisTV/"+BuildConfig.VERSION_NAME);
   try{if(closed||c.getResponseCode()!=200||c.getContentLengthLong()>limit)throw new IOException("Fonte indisponível");ByteArrayOutputStream out=new ByteArrayOutputStream();try(InputStream in=c.getInputStream()){byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){if(closed||Thread.currentThread().isInterrupted()||SystemClock.elapsedRealtime()>deadline||out.size()+n>limit)throw new IOException("Limite de leitura");out.write(buf,0,n);}}return out.toByteArray();}finally{active=null;c.disconnect();}
  }
  public void close(){closed=true;HttpURLConnection c=active;if(c!=null)c.disconnect();}
 }
}
