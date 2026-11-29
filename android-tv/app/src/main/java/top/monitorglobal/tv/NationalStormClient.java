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
 static final String STAC="https://data.inpe.br/bdc/stac/v1/search";
 static final String COLLECTION="br-weather-radar-cappi-1";
 static final class Pair {
  final String radar,owner;final long at,previousAt;final double[] bounds;
  Pair(String radar,String owner,long at,long previousAt,double[] bounds){this.radar=radar;this.owner=owner;this.at=at;this.previousAt=previousAt;this.bounds=bounds;}
  String key(){return owner+"/"+radar;}
 }
 interface Reader {byte[] read(String address,int limit,long deadline)throws Exception;default void close(){}}
 static final class Scan {final String cursor,status;final WeatherSatelliteClient.Frame frame;Scan(String cursor,String status,WeatherSatelliteClient.Frame frame){this.cursor=cursor;this.status=status;this.frame=frame;}}
 private final Context context;private final Reader reader;private volatile boolean closed;
 NationalStormClient(Context c){this(c,new Network());}
 NationalStormClient(Context c,Reader reader){context=c;this.reader=reader;}
 static boolean token(String s){return s!=null&&s.matches("[A-Za-z0-9_-]{1,64}");}
 static boolean bounds(double[] b){return b.length==4&&Double.isFinite(b[0])&&Double.isFinite(b[1])&&Double.isFinite(b[2])&&Double.isFinite(b[3])&&b[0]>=-85&&b[2]<=-20&&b[1]>=-40&&b[3]<=15&&b[2]>b[0]&&b[3]>b[1]&&b[2]-b[0]<=10&&b[3]-b[1]<=10;}
 static List<Pair> parse(String raw,long now)throws JSONException{
  JSONObject root=new JSONObject(raw);if(!"national-meteo-v1".equals(root.optString("policy"))||!"catalogue-only".equals(root.optString("tracking")))throw new JSONException("Contrato nacional incompatível");
  JSONObject r=root.getJSONObject("radar");if("unavailable".equals(r.optString("status")))throw new JSONException("Catálogo indisponível");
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
  try{URI u=URI.create(address);String stamp=DateTimeFormatter.ofPattern("uuuuMMddHHmm",Locale.ROOT).withZone(ZoneOffset.UTC).format(Instant.ofEpochMilli(at));
   if(!token(p.owner)||!token(p.radar)||!"https".equals(u.getScheme())||!"data.inpe.br".equals(u.getHost())||u.getUserInfo()!=null||u.getPort()!=-1||u.getQuery()!=null||u.getFragment()!=null)return null;
   String path="/bdc/data/br-weather-radar-cappi/"+p.owner+"/"+p.radar+"/cappi/cappi3km_nc/"+stamp.substring(0,4)+"/"+stamp.substring(4,6)+"/cappi3km_"+stamp+".nc";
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
 Scan scan(long now,String cursor)throws Exception{
  if(closed)throw new IOException("Cancelado");
  List<Pair> pairs=parse(readText(CATALOG,200000,SystemClock.elapsedRealtime()+65000),now);
  List<Pair> batch=rotation(pairs,cursor,3);if(batch.isEmpty())return new Scan(cursor,"Sem pares recentes compatíveis · cobertura parcial",null);
  long deadline=SystemClock.elapsedRealtime()+54000;Scan last=null;int inspected=0;
  for(Pair pair:batch){
   if(closed||Thread.currentThread().isInterrupted()||SystemClock.elapsedRealtime()>=deadline)break;
   last=scanPair(pair,Math.min(deadline,SystemClock.elapsedRealtime()+24000));inspected++;
   if(last.frame!=null)return last;
  }
  return last==null?new Scan(cursor,"Varredura interrompida · cobertura parcial",null):new Scan(last.cursor,"Varredura "+inspected+"/"+batch.size()+" radares · "+last.status,null);
 }
 static List<Pair> rotation(List<Pair> pairs,String cursor,int limit){
  List<Pair> sorted=new ArrayList<>(pairs);sorted.sort(Comparator.comparing(Pair::key));
  List<Pair> result=new ArrayList<>();if(sorted.isEmpty()||limit<=0)return result;
  Pair first=choose(sorted,cursor);int start=sorted.indexOf(first);
  for(int i=0;i<Math.min(limit,sorted.size());i++)result.add(sorted.get((start+i)%sorted.size()));
  return result;
 }
 private Scan scanPair(Pair pair,long deadline){
  try{
   String bbox=String.format(Locale.ROOT,"%.5f,%.5f,%.5f,%.5f",pair.bounds[0],pair.bounds[1],pair.bounds[2],pair.bounds[3]);
   String url=STAC+"?collections="+COLLECTION+"&bbox="+bbox+"&datetime="+URLEncoder.encode(Instant.ofEpochMilli(pair.previousAt)+"/"+Instant.ofEpochMilli(pair.at),"UTF-8")+"&limit=100";
   String[] links=assets(readText(url,2*1024*1024,deadline),pair);
   RadarCappi a=RadarCappi.decode(reader.read(links[0],12*1024*1024,deadline)),b=RadarCappi.decode(reader.read(links[1],12*1024*1024,deadline));
   if(closed||Thread.currentThread().isInterrupted())throw new IOException("Cancelado");
   BrazilGeoStates states=BrazilGeoStates.load(context);if(states==null)throw new IOException("Contorno estadual indisponível");
   for(StormTrack t:StormTrack.match(a,b,pair.previousAt,pair.at,System.currentTimeMillis())){
    BrazilGeoStates.State state=states.fromCoordinates(t.lon,t.lat);if(state==null)continue;
    double half=Math.max(1.5,Math.max(Math.abs(t.lon-t.previousLon),Math.abs(t.lat-t.previousLat))+1);
    InfraredPlan.Scope scope=new InfraredPlan.Scope(state.uf,t.lon-half,t.lat-half*1.1,t.lon+half,t.lat+half*1.1);
    try(WeatherSatelliteClient geo=new WeatherSatelliteClient(context)){
     Bitmap image=RadarMapRender.render(geo,scope,b::sample);
     try{Canvas c=new Canvas(image);WeatherBroadcastCartography.states(context,c,scope);drawTrack(c,scope,t);
      if(closed||!t.fresh(System.currentTimeMillis())){image.recycle();return new Scan(pair.key(),"Observação vencida",null);}
      return new Scan(pair.key(),"Núcleo intenso observado · "+state.uf,WeatherSatelliteClient.Frame.storm(image,t,scope,pair.owner,pair.radar,state.name));
     }catch(Exception|OutOfMemoryError e){image.recycle();throw e;}
    }
   }
   return new Scan(pair.key(),"Par analisado · nenhum núcleo elegível neste radar (cobertura parcial)",null);
  }catch(Exception error){return new Scan(pair.key(),"Par indisponível ou incompatível · "+pair.radar,null);}
 }
 static void drawTrack(Canvas c,InfraredPlan.Scope scope,StormTrack t){
  Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);float x=scope.x(t.lon),y=scope.y(t.lat),a=scope.x(t.previousLon),b=scope.y(t.previousLat);p.setColor(0xffffd778);p.setStrokeWidth(8);p.setStyle(Paint.Style.STROKE);c.drawCircle(x,y,20,p);
  if(Double.isFinite(t.bearing)){c.drawLine(a,b,x,y,p);double angle=Math.atan2(y-b,x-a);Path arrow=new Path();arrow.moveTo(x,y);arrow.lineTo(x-30*(float)Math.cos(angle-.5),y-30*(float)Math.sin(angle-.5));arrow.moveTo(x,y);arrow.lineTo(x-30*(float)Math.cos(angle+.5),y-30*(float)Math.sin(angle+.5));c.drawPath(arrow,p);}
  p.setStyle(Paint.Style.FILL);p.setTextSize(36);p.setTypeface(Typeface.DEFAULT_BOLD);p.setShadowLayer(4,0,0,Color.BLACK);String text=t.movement();c.drawText(text,Math.max(8,Math.min(x+26,InfraredPlan.WIDTH-p.measureText(text)-8)),Math.max(40,y-28),p);
 }
 public void close(){closed=true;reader.close();}
 private static final class Network implements Reader{
  private volatile boolean closed;private volatile HttpURLConnection active;
  public byte[] read(String address,int limit,long deadline)throws Exception{
   URI u=URI.create(address);if(closed||Thread.currentThread().isInterrupted()||!"https".equals(u.getScheme())||u.getPort()!=-1||u.getUserInfo()!=null||u.getFragment()!=null||!(address.equals(CATALOG)||"data.inpe.br".equals(u.getHost())&&(u.getPath().equals("/bdc/stac/v1/search")||u.getQuery()==null&&u.getRawPath().matches("/bdc/data/br-weather-radar-cappi/[A-Za-z0-9_-]{1,64}/[A-Za-z0-9_-]{1,64}/cappi/cappi3km_nc/[0-9]{4}/[0-9]{2}/cappi3km_[0-9]{12}[.]nc"))))throw new IOException("Fonte inválida");
   long remaining=deadline-SystemClock.elapsedRealtime();if(remaining<=0)throw new IOException("Tempo esgotado");
   HttpURLConnection c=(HttpURLConnection)u.toURL().openConnection();active=c;c.setInstanceFollowRedirects(false);c.setConnectTimeout((int)Math.min(5000,remaining));c.setReadTimeout((int)Math.min(address.equals(CATALOG)?65000:8000,remaining));c.setRequestProperty("User-Agent","ArgosOrbisTV/"+BuildConfig.VERSION_NAME);
   try{if(closed||c.getResponseCode()!=200||c.getContentLengthLong()>limit)throw new IOException("Fonte indisponível");ByteArrayOutputStream out=new ByteArrayOutputStream();try(InputStream in=c.getInputStream()){byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){if(closed||Thread.currentThread().isInterrupted()||SystemClock.elapsedRealtime()>deadline||out.size()+n>limit)throw new IOException("Limite de leitura");out.write(buf,0,n);}}return out.toByteArray();}finally{active=null;c.disconnect();}
  }
  public void close(){closed=true;HttpURLConnection c=active;if(c!=null)c.disconnect();}
 }
}
