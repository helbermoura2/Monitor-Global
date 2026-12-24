package top.monitorglobal.tv;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Estados de criticidade do CGE São Paulo estruturados (tarja
 * premium 1.0.253): observação/atenção/alerta/alerta máximo de
 * alagamentos e deslizamentos por zona/marginal/subprefeitura,
 * mais atenção para altas temperaturas. O fio leva cgeJson (como
 * forecastJson); sem JSON válido, o detalhe agrupado antigo
 * ("ALERTA: área · desde 16h57") é relido — host/remetente antigo
 * nunca cai em tarja genérica nem perde área. Ausência é ausência:
 * sem validade inventada (o CGE não publica expiração do estado;
 * o slot de exibição nunca vira "válido até").
 */
final class CgeStates {
 static final String SOURCE="CGE · Prefeitura de São Paulo";
 static final String[] LEVELS=
  {"emergencia","alerta_maximo","alerta","atencao","observacao"};

 static final class State {
  final String kind,area,level,since;
  State(String kind,String area,String level,String since){
   this.kind=kind;this.area=area;this.level=level;this.since=since;
  }
  String line(){
   return area+("temperatura".equals(kind)?" (altas temperaturas)"
    :"temperatura_baixa".equals(kind)?" (baixas temperaturas)"
    :"umidade".equals(kind)?" (baixa umidade do ar)":"")
    +(since.isEmpty()?"":" · desde "+since);
  }
 }

 final String title;
 final List<State> states;
 final long consultedAt;
 CgeStates(String title,List<State> states,long consultedAt){
  this.states=Collections.unmodifiableList(new ArrayList<>(states));
  this.title=title==null||title.trim().isEmpty()?titleOf(this.states):title.trim();
  this.consultedAt=consultedAt;
 }

 static int rank(String level){
  for(int i=0;i<LEVELS.length;i++)if(LEVELS[i].equals(level))return i;
  return LEVELS.length;
 }
 static String levelLabel(String level){
  switch(level==null?"":level){
   case "emergencia":return "EMERGÊNCIA";
   case "alerta_maximo":return "ALERTA MÁXIMO";
   case "alerta":return "ALERTA";
   case "atencao":return "ATENÇÃO";
   default:return "OBSERVAÇÃO";
  }
 }
 static String kindLabel(String kind){
  switch(kind==null?"":kind){
   case "deslizamento":return "deslizamentos";
   case "temperatura":return "altas temperaturas";
   case "temperatura_baixa":return "baixas temperaturas";
   case "umidade":return "baixa umidade do ar";
   default:return "alagamentos";
  }
 }
 /** Maior estado vigente (menor rank); observação se nenhum. */
 State worst(){
  State best=null;
  for(State s:states)
   if(best==null||rank(s.level)<rank(best.level))best=s;
  return best;
 }
 String worstLevel(){
  State w=worst();return w==null?"observacao":w.level;
 }
 /** Aba da tarja: o estado, abraçando o texto (nunca só "CGE"). */
 String headline(){return "CGE · "+levelLabel(worstLevel());}
 static String titleOf(List<State> states){
  State best=null;
  for(State s:states)
   if(best==null||rank(s.level)<rank(best.level))best=s;
  if(best==null||"observacao".equals(best.level))
   return "CGE · São Paulo volta à observação";
  return "CGE · "+levelLabel(best.level)+" para "
   +kindLabel(best.kind)+" em São Paulo";
 }
 /** Áreas de um nível, na ordem recebida. */
 List<State> byLevel(String level){
  List<State> out=new ArrayList<>();
  for(State s:states)if(level.equals(s.level))out.add(s);
  return out;
 }
 boolean anyAboveObservation(){
  for(State s:states)if(!"observacao".equals(s.level))return true;
  return false;
 }
 /** Lateral DETALHES / infoDetail: áreas agrupadas por estado,
  *  com desde quando, fonte no rodapé. Nunca "...": quem desenha
  *  quebra/rola devagar com pausas. */
 String detailText(){
  StringBuilder out=new StringBuilder();
  for(String level:LEVELS){
   List<State> group=byLevel(level);
   if(group.isEmpty())continue;
   if(out.length()>0)out.append('\n');
   out.append(levelLabel(level)).append(": ");
   for(int i=0;i<group.size();i++){
    if(i>0)out.append(" · ");
    out.append(group.get(i).line());
   }
  }
  if(out.length()==0)
   out.append("Sem estado acima de observação no boletim vigente.");
  out.append("\nFonte: ").append(SOURCE);
  return out.toString();
 }
 /** Ticker rolante inteiro: título + áreas por estado + fonte. */
 String ticker(){
  return SOURCE+" · "+title+" · "
   +detailText().replace('\n',' ').replace("Fonte: "+SOURCE,"")
     .trim();
 }

 /** JSON pro fio do Mosaico (cgeJson, teto 4000 como forecast). */
 static String json(CgeStates cge)throws JSONException{
  JSONObject out=new JSONObject();
  out.put("title",cge.title);
  out.put("source",SOURCE);
  if(cge.consultedAt>0)out.put("consultedAt",cge.consultedAt);
  JSONArray states=new JSONArray();
  for(State s:cge.states){
   JSONObject o=new JSONObject();
   o.put("kind",s.kind);o.put("area",s.area);
   o.put("level",s.level);
   if(!s.since.isEmpty())o.put("since",s.since);
   states.put(o);
  }
  out.put("states",states);
  return out.toString();
 }
 /** Parse saneado: nível/fenômeno fora da whitelist cai fora,
  *  tetos de área/quantidade; inválido = null (nunca inventa). */
 static CgeStates fromJson(String raw){
  try{
   if(raw==null||raw.length()>4000)return null;
   JSONObject d=new JSONObject(raw);
   JSONArray arr=d.optJSONArray("states");
   if(arr==null)return null;
   List<State> states=new ArrayList<>();
   for(int i=0;i<arr.length()&&states.size()<40;i++){
    JSONObject o=arr.optJSONObject(i);
    if(o==null)continue;
    State s=sanitize(o.optString("kind"),o.optString("area"),
     o.optString("level"),o.optString("since"));
    if(s!=null)states.add(s);
   }
   if(states.isEmpty())return null;
   return new CgeStates(d.optString("title",""),states,
    d.optLong("consultedAt",0));
  }catch(JSONException e){return null;}
 }
 private static State sanitize(String kind,String area,
                               String level,String since){
  String k="deslizamento".equals(kind)||"temperatura".equals(kind)
   ||"temperatura_baixa".equals(kind)||"umidade".equals(kind)
   ?kind:"alagamento".equals(kind)?kind:null;
  if(k==null||rank(level)>=LEVELS.length)return null;
  String a=clean(area,80);
  if(a.length()<2)return null;
  return new State(k,a,level,clean(since,32));
 }
 private static String clean(String value,int max){
  if(value==null)return "";
  String cleaned=value.replaceAll("\\p{Cntrl}"," ").trim();
  return cleaned.length()<=max?cleaned
   :cleaned.substring(0,max).trim();
 }

 /**
  * Remetente antigo (sem cgeJson): relê o detalhe agrupado que o
  * próprio Argos já mandava ("ALERTA: Penha · desde 16h57 ·
  * Zona Leste" / "ATENÇÃO: São Paulo (cidade toda) (altas
  * temperaturas) · desde 08h10"). Fenômeno só é afirmado quando o
  * texto o nomeia (calor) ou o título o nomeia (alagamentos/
  * deslizamentos); sem isso, alagamento é o padrão do boletim.
  */
 static CgeStates fromDetail(String title,String detail){
  List<State> states=new ArrayList<>();
  String titleKind=title!=null&&title.contains("deslizamento")
   ?"deslizamento":title!=null&&title.contains("baixas temperaturas")
   ?"temperatura_baixa":title!=null&&title.contains("umidade")
   ?"umidade":title!=null&&title.contains("temperatura")
   ?"temperatura":"alagamento";
  if(detail!=null)for(String rawLine:detail.split("\n")){
   String line=rawLine.trim();
   String level=null;
   for(String candidate:LEVELS){
    String label=levelLabel(candidate)+":";
    if(line.startsWith(label)){
     level=candidate;line=line.substring(label.length()).trim();break;
    }
   }
   if(level==null)continue;
   for(String part:line.split(" · ")){
    String piece=part.trim();
    if(piece.isEmpty()||piece.startsWith("desde "))continue;
    String since="";
    // "área · desde 16h57" já foi separado pelo " · ": o desde
    // é o pedaço seguinte, tratado abaixo via marcador.
    states.add(new State(piece.contains("(altas temperaturas)")
      ?"temperatura":piece.contains("(baixas temperaturas)")
      ?"temperatura_baixa":piece.contains("(baixa umidade do ar)")
      ?"umidade":titleKind,
     piece.replace(" (altas temperaturas)","")
      .replace(" (baixas temperaturas)","")
      .replace(" (baixa umidade do ar)",""),level,since));
   }
   // Reanexa cada "desde ..." à área imediatamente anterior.
   String[] parts=line.split(" · ");
   int index=states.size();
   for(int i=parts.length-1;i>=0;i--){
    String piece=parts[i].trim();
    if(piece.startsWith("desde ")){
     // acha a área anterior a este pedaço na ordem de entrada
     int areasBefore=0;
     for(int j=0;j<i;j++)
      if(!parts[j].trim().startsWith("desde ")
         &&!parts[j].trim().isEmpty())areasBefore++;
     int at=index-(countAreas(parts)-areasBefore)-1;
     if(at>=0&&at<states.size()){
      State s=states.get(at);
      states.set(at,new State(s.kind,s.area,s.level,
       clean(piece.substring("desde ".length()),32)));
     }
    }
   }
  }
  if(states.isEmpty())return null;
  // Saneia (área curta demais cai fora) sem perder a ordem.
  List<State> cleanStates=new ArrayList<>();
  for(State s:states){
   State ok=sanitize(s.kind,s.area,s.level,s.since);
   if(ok!=null)cleanStates.add(ok);
  }
  return cleanStates.isEmpty()?null
   :new CgeStates(title,cleanStates,0);
 }
 private static int countAreas(String[] parts){
  int count=0;
  for(String part:parts){
   String piece=part.trim();
   if(!piece.isEmpty()&&!piece.startsWith("desde "))count++;
  }
  return count;
 }
 /** JSON estruturado primeiro; detalhe antigo como reserva. */
 static CgeStates parse(String title,String detail,String cgeJson){
  CgeStates parsed=fromJson(cgeJson);
  if(parsed!=null)return parsed;
  CgeStates legacy=fromDetail(title,detail);
  if(legacy!=null)return legacy;
  // Sem estrutura nenhuma: observação honesta com o título real,
  // nunca estado inventado acima disso.
  return new CgeStates(title,Collections.singletonList(
   new State("alagamento","São Paulo","observacao","")),0);
 }
}
