package top.monitorglobal.tv;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Read-only national Severe/Extreme catalogue: official CAP (IDAP)
 * merged with official INMET notices (any phenomenon, heat wave
 * included, any UF), distinct from Cell Broadcast and the São
 * Paulo municipal subset. One source failing never takes the
 * other down; only both failing is an error.
 */
final class DefesaCivilBr {
 static final String SOURCE="https://idapfile.mdr.gov.br/idap/api/rss/cap";
 static final String INMET_SOURCE="https://apiprevmet3.inmet.gov.br/avisos/ativos";
 static final String SNAPSHOT="https://raw.githubusercontent.com/helbermoura2/Monitor-Global/main/data/defesa-civil-br.json";
 private static final String INMET_SNAPSHOT="https://raw.githubusercontent.com/helbermoura2/Monitor-Global/main/data/inmet-avisos-br.json";
 static final class Notice {
  final String id,issuer,message,area,severity,safetyInstructions;
  final List<String> municipalities;
  final long sent,expires;
  Notice(String id,String issuer,String message,String area,String severity,long sent,long expires){
   this(id,issuer,message,area,severity,sent,expires,
    Collections.emptyList(),"");
  }
  Notice(String id,String issuer,String message,String area,String severity,long sent,long expires,
         List<String> municipalities,String safetyInstructions){
   this.id=id;this.issuer=issuer;this.message=message;this.area=area;this.severity=severity;
   this.sent=sent;this.expires=expires;
   this.municipalities=municipalities==null?Collections.emptyList()
    :Collections.unmodifiableList(new ArrayList<>(municipalities));
   this.safetyInstructions=safetyInstructions==null?"":safetyInstructions;
  }
  String level(){return "Extreme".equals(severity)?"EXTREMO":"SEVERO";}
 }
 final List<Notice> alerts;
 final int total;
 final boolean truncated;
 final long checkedAt,updatedAt;
 private DefesaCivilBr(List<Notice> rows,int total,boolean truncated,long checked,long updated){
  alerts=Collections.unmodifiableList(rows);this.total=total;this.truncated=truncated;
  checkedAt=checked;updatedAt=updated;
 }
 boolean fresh(long now){
  // CAP feed change date can be hours old while checkedAt verifies a fresh read.
  return updatedAt>0&&updatedAt<=checkedAt+60000&&checkedAt<=now+60000
   &&now-checkedAt<=15*60000L;
 }
 static DefesaCivilBr read() throws IOException,JSONException {
  DefesaCivilBr cap=null,inmet=null;
  IOException failure=null;
  try{cap=readSnapshot(SNAPSHOT,SOURCE);}catch(IOException|JSONException e){
   failure=e instanceof IOException?(IOException)e:new IOException(e.getMessage());}
  try{inmet=readSnapshot(INMET_SNAPSHOT,INMET_SOURCE);}catch(IOException|JSONException ignored){}
  if(cap==null&&inmet==null)throw failure!=null?failure:new IOException("Catálogo nacional indisponível");
  if(cap==null)return inmet;
  if(inmet==null)return cap;
  return merge(cap,inmet);
 }
 /** Merge two national snapshots, deduped by the existing civil
  * key shape (issuer|id|sent@expires); first occurrence wins. */
 static DefesaCivilBr merge(DefesaCivilBr first,DefesaCivilBr second){
  java.util.Map<String,Notice> rows=new java.util.LinkedHashMap<>();
  for(Notice n:first.alerts)rows.putIfAbsent(n.issuer+"|"+n.id+"|"+n.sent+"@"+n.expires,n);
  for(Notice n:second.alerts)rows.putIfAbsent(n.issuer+"|"+n.id+"|"+n.sent+"@"+n.expires,n);
  return new DefesaCivilBr(new ArrayList<>(rows.values()),
   Math.max(first.total,second.total),first.truncated||second.truncated,
   Math.min(first.checkedAt,second.checkedAt),
   Math.min(first.updatedAt,second.updatedAt));
 }
 private static DefesaCivilBr readSnapshot(String snapshot,String source) throws IOException,JSONException {
  HttpURLConnection conn=(HttpURLConnection)new URL(snapshot+"?minute="+System.currentTimeMillis()/60000).openConnection();
  conn.setConnectTimeout(4500);conn.setReadTimeout(7000);
  conn.setInstanceFollowRedirects(false);
  try{
   if(conn.getResponseCode()!=200)throw new IOException("Catálogo nacional indisponível");
   ByteArrayOutputStream bytes=new ByteArrayOutputStream();
   try(InputStream input=conn.getInputStream()){
    byte[] buf=new byte[8192];
    for(int size;(size=input.read(buf))!=-1;){
     if(bytes.size()+size>2500000)throw new IOException("Catálogo nacional muito grande");
     bytes.write(buf,0,size);
    }
   }
   return parse(new JSONObject(new String(bytes.toByteArray(),StandardCharsets.UTF_8)),System.currentTimeMillis(),source);
  }finally{conn.disconnect();}
 }
 static DefesaCivilBr parse(JSONObject root,long now) throws JSONException {
  return parse(root,now,SOURCE);
 }
 static DefesaCivilBr parse(JSONObject root,long now,String source) throws JSONException {
  if(root.getInt("version")!=1||!source.equals(root.getString("source"))
      ||!"BRASIL".equals(root.getString("scope")))throw new JSONException("Fonte nacional inválida");
  long checked=root.getLong("checkedAt"),updated=root.getLong("updatedAt");
  int total=root.getInt("total");
  JSONArray list=root.getJSONArray("alerts");
  if(total<0||total>100000||list.length()>1500||total<list.length())
   throw new JSONException("Catálogo nacional fora do limite");
  List<Notice> rows=new ArrayList<>();
  for(int i=0;i<list.length();i++){
   JSONObject a=list.getJSONObject(i);
   String id=a.getString("id"),issuer=a.getString("issuer"),message=a.getString("message"),
    area=a.getString("area"),severity=a.getString("severity");
   long sent=a.getLong("sent"),expires=a.getLong("expires");
   if(id.length()>80||id.isEmpty()||issuer.isEmpty()||issuer.length()>120
      ||area.isEmpty()||area.length()>350||message.isEmpty()||message.length()>500
      ||sent<=0||sent>now+60000||expires<=now
      ||!("Severe".equals(severity)||"Extreme".equals(severity)))continue;
   rows.add(new Notice(id,issuer,message,area,severity,sent,expires,
    DefesaCivilSp.municipalities(a),
    DefesaCivilSp.safetyInstructions(a)));
  }
  DefesaCivilBr result=new DefesaCivilBr(rows,total,root.optBoolean("truncated",false),checked,updated);
  if(!result.fresh(now))throw new JSONException("Catálogo nacional desatualizado");
  return result;
 }
}