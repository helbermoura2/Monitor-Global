package top.monitorglobal.tv;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*; import java.io.ByteArrayOutputStream;
/** Provisório SeisBench: nunca oficial. Só TV, rotulado, fila serial/L. */
public final class SeisBenchProvisional {
 public static final String ROTULO="PROVISÓRIO — aguardando fonte oficial";
 public static final String URL="https://black-sky-9ba0.terrestre.workers.dev/api/provisorios.json";
 private SeisBenchProvisional(){}
 public static List<Alert> fetch() throws Exception {
  HttpURLConnection c=(HttpURLConnection)new URL(URL).openConnection();
  c.setConnectTimeout(8000);c.setReadTimeout(8000);
  c.setRequestProperty("Cache-Control","no-cache");
  if(c.getResponseCode()!=200)return Collections.emptyList();
  try(InputStream in=c.getInputStream()){
   return parse(new String(readAll(in),StandardCharsets.UTF_8));
  }
 }
 private static byte[] readAll(InputStream in) throws Exception { ByteArrayOutputStream o=new ByteArrayOutputStream(); byte[] b=new byte[8192]; int n; while((n=in.read(b))!=-1) o.write(b,0,n); return o.toByteArray(); } public static List<Alert> parse(String json) throws Exception {
  JSONObject root=new JSONObject(json);
  if(!root.optBoolean("enabled",false)||!root.optBoolean("publicavel",false)
   ||root.has("exibir_tv")&&!root.optBoolean("exibir_tv",false))
   return Collections.emptyList();
  JSONArray arr=root.optJSONArray("deteccoes");
  if(arr==null)return Collections.emptyList();
  List<Alert> out=new ArrayList<>();
  for(int i=0;i<arr.length();i++){
   JSONObject d=arr.optJSONObject(i);if(d==null)continue;
   if(!"provisional".equals(d.optString("status"))
    ||!ROTULO.equals(d.optString("rotulo"))
    ||d.optInt("estacoes",0)<4)continue;
   String id=d.optString("id");if(id.isEmpty())continue;
   double lat=d.optDouble("lat",Double.NaN),lon=d.optDouble("lon",Double.NaN);
   if(!Double.isFinite(lat)||!Double.isFinite(lon))continue;
   long origin=0;try{origin=Instant.parse(d.optString("origemUtc")).toEpochMilli();}catch(Exception ignored){}
   double mag=d.has("magnitude")&&!d.isNull("magnitude")?d.optDouble("magnitude",Double.NaN):Double.NaN;
   String detail=ROTULO+" · Detecção SeisBench/RSBR"
    +(Double.isFinite(mag)?String.format(Locale.forLanguageTag("pt-BR")," · magnitude estimada M%.1f",mag):" · magnitude ainda não estimada")
    +String.format(Locale.forLanguageTag("pt-BR")," · %.3f, %.3f · incerteza %.0f km · %d estações",
      lat,lon,d.optDouble("incertezaKm",0),d.optInt("estacoes",0));
   Alert a=new Alert("seisbench:"+id,"earthquake","provisional",ROTULO,detail,"provisional",
    System.currentTimeMillis(),origin>0?origin:System.currentTimeMillis(),true);
   a.countryCode="BR";a.catalog="seisbench-provisorio";a.source="SeisBench · RSBR";
   a.magnitude=mag;a.originTime=a.eventTime;a.originLatitude=lat;a.originLongitude=lon;
   out.add(a);
  }
  return out;
 }
}
