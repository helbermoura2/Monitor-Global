package top.monitorglobal.tv;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Pure analysis for the rain alarm (Liberdade on TV, local place on mobile).
 *
 * The input is a regular echo grid centred on the selected place.  Cell
 * coordinates are kilometres east/north of that place and values are radar
 * reflectivity in dBZ (MISSING when no usable echo was decoded).  Nothing in
 * here invents rain: no echo, unreliable motion and no trajectory towards
 * the place are all represented explicitly.
 */
public final class RainAlarmModel {
 public static final int MISSING=-999;
 public static final int WET_DBZ=15;
 public static final double SEARCH_RADIUS_KM=60;
 public static final double AREA_RADIUS_KM=50;
 public static final double MOTION_RADIUS_KM=80;
 public static final double RAIN_NOW_RADIUS_KM=8;
 private RainAlarmModel(){}

 public static final class Grid {
  public final int width,height;
  public final double cellKm,originXKm,originYKm;
  public final int[] dbz;
  public Grid(int width,int height,double cellKm,double originXKm,double originYKm,int[] dbz){
   if(width<=0||height<=0||width>160||height>160||!(cellKm>0)||cellKm>10||
      !Double.isFinite(originXKm)||!Double.isFinite(originYKm)||dbz==null||dbz.length!=width*height)
    throw new IllegalArgumentException("Grade de radar inválida");
   this.width=width;this.height=height;this.cellKm=cellKm;
   this.originXKm=originXKm;this.originYKm=originYKm;this.dbz=dbz.clone();
  }
  double x(int column){return originXKm+column*cellKm;}
  double y(int row){return originYKm-row*cellKm;}
  boolean wet(int index){return dbz[index]!=MISSING&&dbz[index]>=WET_DBZ;}
 }

 public static final class Motion {
  public final double vxKmh,vyKmh,speedKmh,headingDeg,confidence;
  public Motion(double vx,double vy,double confidence){
   vxKmh=vx;vyKmh=vy;speedKmh=Math.hypot(vx,vy);
   headingDeg=(Math.toDegrees(Math.atan2(vx,vy))+360)%360;
   this.confidence=confidence;
  }
 }

 public static final class Result {
  public final boolean echoFound,rainNow,partial;
  public final double nearestKm,nearestXKm,nearestYKm,areaFraction,peakRateMmH;
  public final int intensityScore,areaScore,peakDbz,wetCells,areaCells;
  public final Motion motion;
  public final Double etaMinutes;
  public Result(boolean echo,double nearest,double nx,double ny,double area,int wet,int cells,
         int peakDbz,double peakRate,Motion motion,Double eta,boolean partial){
   echoFound=echo;nearestKm=nearest;nearestXKm=nx;nearestYKm=ny;
   areaFraction=area;wetCells=wet;areaCells=cells;this.peakDbz=peakDbz;
   peakRateMmH=peakRate;this.motion=motion;etaMinutes=eta;this.partial=partial;
   rainNow=echo&&nearest<=RAIN_NOW_RADIUS_KM;
   intensityScore=echo?intensityScore(peakRate):0;
   areaScore=echo?areaScore(area):0;
  }
  public boolean approaching(){
   return echoFound&&(rainNow||(etaMinutes!=null&&etaMinutes<=120&&nearestKm<=SEARCH_RADIUS_KM));
  }
  public boolean qualifiesForAlarm(){
   return echoFound&&(rainNow||(etaMinutes!=null&&etaMinutes<=60)||
      (nearestKm<=25&&etaMinutes!=null&&etaMinutes<=120));
  }
 }

 public static Result analyze(Grid latest,Grid older,double intervalMinutes,boolean partial){
  if(latest==null)throw new IllegalArgumentException("Quadro atual ausente");
  double nearest=Double.POSITIVE_INFINITY,nx=0,ny=0;
  int wet=0,areaCells=0,areaWet=0;
  List<Integer> nearbyDbz=new ArrayList<>();
  for(int row=0;row<latest.height;row++)for(int col=0;col<latest.width;col++){
   int index=row*latest.width+col;
   double x=latest.x(col),y=latest.y(row),distance=Math.hypot(x,y);
   if(distance<=AREA_RADIUS_KM){
    areaCells++;
    if(latest.wet(index))areaWet++;
   }
   if(distance>SEARCH_RADIUS_KM||!latest.wet(index))continue;
   wet++;
   nearbyDbz.add(latest.dbz[index]);
   // The decoded cell has finite size.  Reporting its centre as an exact
   // edge would be false precision, so use the nearest plausible edge.
   double edge=Math.max(0,distance-latest.cellKm*0.71);
   if(edge<nearest){nearest=edge;nx=x;ny=y;}
  }
  if(wet==0){
   return new Result(false,Double.NaN,0,0,0,0,areaCells,MISSING,0,null,null,partial);
  }
  Collections.sort(nearbyDbz);
  // A high percentile describes the stronger part of the nearby echo without
  // letting one hot pixel define the whole alarm.
  int peakDbz=nearbyDbz.get(Math.min(nearbyDbz.size()-1,
      Math.max(0,(int)Math.ceil(nearbyDbz.size()*0.90)-1)));
  double peakRate=rateMmH(peakDbz);
  Motion motion=older==null?null:estimateMotion(older,latest,intervalMinutes);
  Double eta=null;
  if(nearest<=RAIN_NOW_RADIUS_KM)eta=0.0;
  else if(motion!=null)eta=arrivalMinutes(latest,motion);
  double area=areaCells==0?0:(double)areaWet/areaCells;
  return new Result(true,nearest,nx,ny,area,wet,areaCells,peakDbz,peakRate,motion,eta,partial);
 }

 /**
  * Motion by cross-correlation of echo masks, the same conservative idea as
  * Radar AI.  Ambiguous or weak overlap returns null instead of a direction.
  */
 public static Motion estimateMotion(Grid older,Grid latest,double intervalMinutes){
  if(older==null||latest==null||older.width!=latest.width||older.height!=latest.height||
     Math.abs(older.cellKm-latest.cellKm)>0.001||
     Math.abs(older.originXKm-latest.originXKm)>0.001||
     Math.abs(older.originYKm-latest.originYKm)>0.001||
     !(intervalMinutes>=10)||intervalMinutes>45)return null;
  int w=latest.width,h=latest.height;
  boolean[] a=new boolean[w*h],b=new boolean[w*h];
  int countA=0,countB=0;
  for(int row=0;row<h;row++)for(int col=0;col<w;col++){
   int index=row*w+col;
   double distance=Math.hypot(latest.x(col),latest.y(row));
   if(distance>MOTION_RADIUS_KM)continue;
   a[index]=older.wet(index);b[index]=latest.wet(index);
   if(a[index])countA++;
   if(b[index])countB++;
  }
  if(countA<20||countB<20)return null;
  int maxShift=Math.min(18,Math.max(4,(int)Math.round(36/latest.cellKm)));
  int bestDx=0,bestDy=0,bestScore=-1,secondScore=-1;
  for(int dy=-maxShift;dy<=maxShift;dy++)for(int dx=-maxShift;dx<=maxShift;dx++){
   int score=0;
   for(int row=0;row<h;row++){
    int row2=row+dy;
    if(row2<0||row2>=h)continue;
    for(int col=0;col<w;col++){
     if(!a[row*w+col])continue;
     int col2=col+dx;
     if(col2>=0&&col2<w&&b[row2*w+col2])score++;
    }
   }
   if(score>bestScore){secondScore=bestScore;bestScore=score;bestDx=dx;bestDy=dy;}
   else if(score>secondScore)secondScore=score;
  }
  double confidence=(double)bestScore/Math.min(countA,countB);
  // A nearly tied shift is not a reliable direction.
  if(confidence<0.35||secondScore>=bestScore*0.98)return null;
  double hours=intervalMinutes/60.0;
  double vx=bestDx*latest.cellKm/hours;
  double vy=-bestDy*latest.cellKm/hours;
  double speed=Math.hypot(vx,vy);
  if(speed<5||speed>120)return null;
  return new Motion(vx,vy,confidence);
 }

 private static Double arrivalMinutes(Grid grid,Motion motion){
  double speed2=motion.speedKmh*motion.speedKmh;
  if(!(speed2>0))return null;
  Double best=null;
  for(int row=0;row<grid.height;row++)for(int col=0;col<grid.width;col++){
   int index=row*grid.width+col;
   if(!grid.wet(index))continue;
   double x=grid.x(col),y=grid.y(row);
   if(Math.hypot(x,y)>SEARCH_RADIUS_KM)continue;
   double hours=-(x*motion.vxKmh+y*motion.vyKmh)/speed2;
   if(hours<=0.03||hours>2)continue;
   double miss=Math.hypot(x+motion.vxKmh*hours,y+motion.vyKmh*hours);
   if(miss<=RAIN_NOW_RADIUS_KM&&(best==null||hours<best))best=hours;
  }
  return best==null?null:best*60;
 }

 public static double rateMmH(int dbz){
  if(dbz==MISSING)return 0;
  // Standard Marshall-Palmer Z-R conversion, labelled approximate in the UI.
  return Math.pow(Math.pow(10,dbz/10.0)/200.0,0.625);
 }

 public static int intensityScore(double rateMmH){
  if(!(rateMmH>0))return 0;
  double score=1+9*Math.log10(Math.max(0.3,rateMmH)/0.3)/Math.log10(50/0.3);
  return Math.max(1,Math.min(10,(int)Math.round(score)));
 }

 public static int areaScore(double fraction){
  if(!(fraction>0))return 0;
  return Math.max(1,Math.min(10,(int)Math.ceil(fraction*10)));
 }

 public static String intensityLabel(int score){
  if(score<=0)return "sem eco";
  if(score<=3)return "fraca";
  if(score<=6)return "moderada";
  if(score<=8)return "forte";
  return "muito forte";
 }

 public static String cardinal(double headingDeg){
  String[] names={"norte","nordeste","leste","sudeste","sul","sudoeste","oeste","noroeste"};
  return names[(int)Math.round(((headingDeg%360)+360)%360/45)%8];
 }

 public static String bearingTo(double xKm,double yKm){
  return cardinal(Math.toDegrees(Math.atan2(xKm,yKm)));
 }

 /** Distances are deliberately rounded: radar pixels do not justify decimals. */
 public static String distanceText(double km){
  if(!Double.isFinite(km))return "—";
  if(km<5)return "a menos de 5 km";
  long rounded=Math.max(5,Math.round(km/5.0)*5);
  return "a cerca de "+rounded+" km";
 }

 public static String etaText(Double etaMinutes,long nowMs){
  if(etaMinutes==null)return "sem chegada estimada nas próximas 2 h";
  if(etaMinutes<=1)return "chuva sobre o local agora";
  long rounded=Math.max(5,Math.round(etaMinutes/5.0)*5);
  long at=nowMs+rounded*60000L;
  String clock=new java.text.SimpleDateFormat("HH:mm",Locale.forLanguageTag("pt-BR"))
      .format(new java.util.Date(at));
  return "chegada estimada em cerca de "+rounded+" min · por volta das "+clock;
 }

 public static String number(double value){
  return String.format(Locale.forLanguageTag("pt-BR"),"%.1f",value);
 }

 /** Resumo falavel/legivel do alarme para o lugar nomeado.
  *  So fatos do eco analisado: sem eco nao inventa chuva, sem
  *  movimento confiavel nao inventa deslocamento nem chegada. */
 public static String alarmSummary(Result alarm,String placeLabel){
  String place=placeLabel==null||placeLabel.trim().isEmpty()
   ?"o local":placeLabel.trim();
  if(alarm==null||!alarm.echoFound)
   return "Sem eco de chuva qualificado perto de "+place+" agora";
  StringBuilder text=new StringBuilder();
  if(alarm.rainNow)text.append("Chuva sobre ").append(place).append(" agora");
  else text.append("Chuva ").append(distanceText(alarm.nearestKm))
   .append(" de ").append(place).append(", a ")
   .append(bearingTo(alarm.nearestXKm,alarm.nearestYKm));
  text.append(", intensidade ").append(intensityLabel(alarm.intensityScore))
   .append(" ").append(alarm.intensityScore).append(" de dez")
   .append(", área ").append(alarm.areaScore).append(" de dez");
  if(alarm.motion!=null)
   text.append(", deslocamento para ").append(cardinal(alarm.motion.headingDeg))
    .append(" a cerca de ").append(Math.max(5,Math.round(alarm.motion.speedKmh/5.0)*5))
    .append(" quilômetros por hora");
  if(!alarm.rainNow&&alarm.etaMinutes!=null)
   text.append(", chegada estimada em cerca de ")
    .append(Math.max(5,Math.round(alarm.etaMinutes/5.0)*5)).append(" minutos");
  return text.toString();
 }

 /**
  * Notification policy.  A new episode notifies once; updates need a material
  * change and normally respect a 30-minute cooldown.  Rain starting over the
  * place is the one update allowed through the cooldown.
  */
 public static boolean shouldNotify(Result result,long nowMs,long episodeStartedAt,long lastNotifiedAt,
                             double lastDistanceKm,Double lastEtaMinutes,int lastIntensityScore,
                             boolean lastRainNow){
  if(result==null||!result.qualifiesForAlarm())return false;
  if(episodeStartedAt<=0||lastNotifiedAt<=0)return true;
  if(result.rainNow&&!lastRainNow)return true;
  if(nowMs-lastNotifiedAt<30*60000L)return false;
  if(result.intensityScore>=lastIntensityScore+2)return true;
  if(Double.isFinite(lastDistanceKm)&&lastDistanceKm-result.nearestKm>=15)return true;
  return result.etaMinutes!=null&&lastEtaMinutes!=null&&lastEtaMinutes-result.etaMinutes>=15;
 }
}
