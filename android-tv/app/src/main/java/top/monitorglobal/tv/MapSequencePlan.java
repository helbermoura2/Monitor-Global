package top.monitorglobal.tv;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
/**
 * Mapa animado estilo Moji (item 3, variante B) -- logica pura do
 * produtor: pareamento GOES x eco x raios, frescor honesto e
 * alocacao dos no maximo 6 frames do protocolo.
 *
 * Regras que nao afrouxam:
 * - O frame MAIS NOVO da sequencia tem no maximo 35 min (gate
 *   LIGHTNING_MAX_AGE / plano Moji). Frames antigos sao historia
 *   rotulada com o relogio real deles, nunca "agora".
 * - Com eco presente no evento, nenhum frame anima so a base:
 *   timestamp sem eco pareado (tolerancia de 6 min, eco usado uma
 *   vez, ordem monotonica) cai fora da sequencia.
 * - Raios GLM: evolucao real 3x5 min quando o JSON traz windows5
 *   valido; senao janela unica de 15 min rotulada (celulas
 *   pulsantes no host), sem fingir evolucao.
 * - Fases B dentro do teto de 6: composto cronologico GOES+eco+
 *   pins e o corpo; com evolucao de raios, os 3 ultimos slots sao
 *   a fase raios (base mais nova reaproveitada, celulas por janela
 *   de 5 min). Gerar 3 fases x 6 timestamps estouraria a fila <=6
 *   ou cortaria a evolucao para 2 tempos -- nao viavel sem
 *   triplicar frames; documentado no README da frente.
 */
final class MapSequencePlan {
 static final int MAX_FRAMES=6;
 static final int WIDTH=512;
 static final long FRESH_GATE_MS=35*60000L;
 static final long ECHO_TOLERANCE_MS=6*60000L;
 static final int MAX_CELLS=200;
 private MapSequencePlan(){}

 /**
  * Seed da sequencia tardia: scope/echoExpected capturados do
  * frame real da rota (civil, storm, satelite, chuva, temperatura)
  * antes de qualquer cleanup fechar o frame. Nenhum bitmap viaja
  * na seed. Sem frame real (demo/replay/phone) nao ha seed.
  */
 static final class Seed {
  final InfraredPlan.Scope scope;
  final boolean echoExpected;
  private Seed(InfraredPlan.Scope scope,boolean echoExpected){
   this.scope=scope;this.echoExpected=echoExpected;
  }
  static Seed of(InfraredPlan.Scope scope,boolean echoExpected){
   return scope==null?null:new Seed(scope,echoExpected);
  }
 }

 /** Uma vez por evento: seed presente e evento ainda nao disparado. */
 static boolean seedStarts(String eventId,Seed seed,
                           String startedEventId){
  return eventId!=null&&seed!=null
   &&!eventId.equals(startedEventId);
 }

 /** Um tempo pareado: base GOES + eco opcional do mesmo instante. */
 static final class Slot {
  final long satelliteAt;
  /** 0 = sem eco (sequencia so satelite, rotulada como tal). */
  final long echoAt;
  Slot(long satelliteAt,long echoAt){
   this.satelliteAt=satelliteAt;this.echoAt=echoAt;
  }
  long at(){return echoAt>0?echoAt:satelliteAt;}
  boolean composite(){return echoAt>0;}
 }

 /** Janela de raios GLM ja validada (celulas lon/lat/contagem). */
 static final class LightningWindow {
  final long start,end;
  final List<double[]> cells; // {lon,lat,count}
  LightningWindow(long start,long end,List<double[]> cells){
   this.start=start;this.end=end;
   this.cells=cells==null?Collections.emptyList():cells;
  }
  boolean evolutionSlice(){
   return end-start>=3*60000L&&end-start<=7*60000L;
  }
  String label(){
   long minutes=Math.max(1,Math.round((end-start)/60000.0));
   return "raios · janela de "+minutes+" min até "+clock(end)+" BRT";
  }
 }

 static String clock(long at){
  return DateTimeFormatter.ofPattern("HH:mm",Locale.ROOT)
   .withZone(ZoneId.of("America/Sao_Paulo"))
   .format(Instant.ofEpochMilli(at));
 }

 /**
  * Pareia timestamps GOES (crescente) com ecos (crescente). Com
  * echoExpected, slot sem eco dentro da tolerancia e descartado
  * (nunca animar so a base quando ha eco no evento). Sem eco
  * esperado, todos os tempos entram como satelite puro.
  */
 static List<Slot> pair(List<Long> satelliteTimes,List<Long> echoTimes,
                        boolean echoExpected){
  List<Slot> out=new ArrayList<>();
  if(satelliteTimes==null)return out;
  List<Long> echoes=echoTimes==null?new ArrayList<>()
   :new ArrayList<>(echoTimes);
  Collections.sort(echoes);
  boolean[] used=new boolean[echoes.size()];
  List<Long> times=new ArrayList<>(satelliteTimes);
  Collections.sort(times);
  long lastEcho=0;
  for(long at:times){
   if(at<=0)continue;
   int best=-1;long bestDiff=Long.MAX_VALUE;
   for(int i=0;i<echoes.size();i++){
    if(used[i]||echoes.get(i)<=lastEcho)continue;
    long diff=Math.abs(echoes.get(i)-at);
    if(diff<=ECHO_TOLERANCE_MS&&diff<bestDiff){best=i;bestDiff=diff;}
   }
   if(best>=0){
    used[best]=true;lastEcho=echoes.get(best);
    out.add(new Slot(at,echoes.get(best)));
   }else if(!echoExpected){
    out.add(new Slot(at,0));
   }
  }
  return out;
 }

 /**
  * Frescor: o slot mais novo dentro do gate de 35 min e nenhum
  * relogio no futuro. Historia antiga rotulada pode passar do
  * gate; o que nao pode e o "agora" da sequencia estar velho.
  */
 static boolean freshEnough(List<Slot> slots,long now){
  if(slots==null||slots.isEmpty()||now<=0)return false;
  Slot newest=slots.get(slots.size()-1);
  if(newest.at()>now||newest.satelliteAt>now)return false;
  return now-newest.at()<=FRESH_GATE_MS
   &&now-newest.satelliteAt<=FRESH_GATE_MS;
 }

 /** Janela de raios fresca: fim dentro do gate, nunca futuro. */
 static boolean lightningFresh(LightningWindow window,long now){
  return window!=null&&window.end<=now&&window.start<window.end
   &&now-window.end<=FRESH_GATE_MS;
 }

 /**
  * Alocacao dos slots compostos quando ha fase de raios: com
  * evolucao 3x5 sobram 3 slots compostos (mais antigo, meio e
  * mais novo -- evolucao legivel sem triplicar); com janela
  * unica de 15 min sobram 5; sem raios, ate 6.
  */
 static int compositeBudget(int lightningFrames){
  int budget=MAX_FRAMES-Math.max(0,Math.min(3,lightningFrames));
  return Math.max(1,budget);
 }

 /** Escolhe ate budget slots mantendo extremos e espacamento. */
 static List<Slot> thin(List<Slot> slots,int budget){
  if(slots==null||slots.isEmpty()||budget<=0)return new ArrayList<>();
  if(slots.size()<=budget)return new ArrayList<>(slots);
  List<Slot> out=new ArrayList<>();
  for(int i=0;i<budget;i++){
   int index=(int)Math.round((double)i*(slots.size()-1)/(budget-1));
   Slot slot=slots.get(index);
   if(out.isEmpty()||out.get(out.size()-1)!=slot)out.add(slot);
  }
  return out;
 }

 /**
  * Celulas dentro do escopo, mais fortes primeiro, teto de
  * desenho. Contagem e dado real da janela; nada interpolado.
  */
 static List<double[]> cellsInScope(LightningWindow window,
     double west,double south,double east,double north){
  List<double[]> out=new ArrayList<>();
  if(window==null)return out;
  for(double[] cell:window.cells){
   if(cell==null||cell.length<3)continue;
   double lon=cell[0],lat=cell[1],count=cell[2];
   if(!Double.isFinite(lon)||!Double.isFinite(lat)
     ||!Double.isFinite(count)||count<=0)continue;
   if(lon<west||lon>east||lat<south||lat>north)continue;
   out.add(cell);
  }
  out.sort(Comparator.comparingDouble((double[] c)->c[2]).reversed());
  return out.size()>MAX_CELLS
   ?new ArrayList<>(out.subList(0,MAX_CELLS)):out;
 }

 /**
  * Aceitacao de frame de sequencia: identidade e (sequenceId,
  * index), nao o relogio -- frame antigo da historia nao e
  * recusado por at menor que o ja exibido (last-good e do frame
  * unico/tardio, nao da sequencia). count fora de 2..6 ou index
  * fora da faixa = meta invalida, descarta so o frame.
  */
 static boolean sequenceMetaValid(String sequenceId,int frameIndex,
                                  int frameCount){
  return sequenceId!=null&&sequenceId.matches("[A-Za-z0-9_-]{1,64}")
   &&frameCount>=2&&frameCount<=MAX_FRAMES
   &&frameIndex>=0&&frameIndex<frameCount;
 }

 /** sequenceId estavel por evento+tempo mais novo (dedup no host). */
 static String sequenceId(String eventId,long newestAt){
  String base=(eventId==null?"":eventId).replaceAll("[^A-Za-z0-9_-]","_");
  if(base.length()>40)base=base.substring(base.length()-40);
  return (base.isEmpty()?"map":base)+"-"+newestAt;
 }
}
