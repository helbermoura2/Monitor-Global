package top.monitorglobal.tv;
import java.util.List;
import java.util.Locale;

/**
 * Honest storm-cell projection from the two-frame radar track.
 *
 * The track itself comes from StormTrack.match (unique pairing between two
 * radar frames, area ratio 0.5-2, speed cap). This class only extrapolates
 * that measured motion in a straight line and looks for a municipality in
 * the corridor ahead. It refuses to project when the motion is unresolved
 * or nearly stationary, and the ETA is an estimate rounded to 5 minutes:
 * radar cadence (minutes between frames), cell growth/decay and direction
 * changes mean the real arrival can differ. No official warning is implied.
 */
final class StormProjection {
 static final String[] CARDINAL_PT={"norte","nordeste","leste","sudeste","sul","sudoeste","oeste","noroeste"};
 static final double MIN_SPEED=5,MAX_SPEED=120,MIN_ALONG_KM=5,MAX_ALONG_KM=120,MAX_CROSS_KM=20;
 static final int MIN_ETA_MIN=5,MAX_ETA_MIN=180;

 static final class City {
  final String name,uf;final double lon,lat;
  City(String name,String uf,double lon,double lat){this.name=name;this.uf=uf;this.lon=lon;this.lat=lat;}
 }

 final boolean confident;
 final int cardinal;          // 0=N .. 7=NO, -1 when unresolved
 final double speedKmh;
 final int trend;             // 1 intensifying, -1 weakening, 0 stable/unknown
 final String cityName,cityUf;
 final double distanceKm;     // along-track distance to the city, NaN if none
 final int etaMinutes;        // rounded to 5 min, -1 if none

 private StormProjection(boolean confident,int cardinal,double speedKmh,int trend,
                         String cityName,String cityUf,double distanceKm,int etaMinutes){
  this.confident=confident;this.cardinal=cardinal;this.speedKmh=speedKmh;this.trend=trend;
  this.cityName=cityName;this.cityUf=cityUf;this.distanceKm=distanceKm;this.etaMinutes=etaMinutes;
 }

 static int trendOf(StormTrack t){
  if(t==null)return 0;
  double peakDelta=t.peak-t.previousPeak;
  double areaRatio=t.previousArea>0?t.area/t.previousArea:1;
  if(peakDelta>=5||areaRatio>=1.3)return 1;
  if(peakDelta<=-5||areaRatio<=0.7)return -1;
  return 0;
 }

 static StormProjection of(StormTrack t,List<City> cities){
  int trend=trendOf(t);
  if(t==null||!Double.isFinite(t.bearing)||!Double.isFinite(t.speed)
      ||t.speed<MIN_SPEED||t.speed>MAX_SPEED)
   return new StormProjection(false,-1,t==null?0:t.speed,trend,null,null,Double.NaN,-1);
  int cardinal=(int)Math.round(t.bearing/45)%8;
  City best=null;double bestAlong=Double.NaN,bestScore=Double.MAX_VALUE;
  if(cities!=null){
   double heading=Math.toRadians(t.bearing);
   double east=Math.sin(heading),north=Math.cos(heading);
   double kmPerDegLat=111.32,kmPerDegLon=111.32*Math.cos(Math.toRadians(t.lat));
   for(City city:cities){
    if(city==null||!Double.isFinite(city.lat)||!Double.isFinite(city.lon))continue;
    double dx=(city.lon-t.lon)*kmPerDegLon,dy=(city.lat-t.lat)*kmPerDegLat;
    double along=dx*east+dy*north;
    if(along<MIN_ALONG_KM||along>MAX_ALONG_KM)continue;
    double cross=Math.abs(dx*north-dy*east);
    if(cross>MAX_CROSS_KM)continue;
    double eta=along/t.speed*60;
    if(eta<MIN_ETA_MIN||eta>MAX_ETA_MIN)continue;
    // Prefer the earliest arrival, penalizing off-axis cities.
    double score=along+2*cross;
    if(score<bestScore){bestScore=score;best=city;bestAlong=along;}
   }
  }
  if(best==null)
   return new StormProjection(true,cardinal,t.speed,trend,null,null,Double.NaN,-1);
  int eta=(int)Math.max(5,Math.round(bestAlong/t.speed*60/5.0)*5);
  return new StormProjection(true,cardinal,t.speed,trend,best.name,best.uf,bestAlong,eta);
 }

 boolean hasCity(){return confident&&cityName!=null&&etaMinutes>0;}
 String cardinalPt(){return cardinal>=0?CARDINAL_PT[cardinal]:"indefinido";}
 String trendPt(){return trend>0?"intensificando":trend<0?"enfraquecendo":"estável";}

 /** Banner line, e.g. "rumo nordeste a 42 km/h · aproximação de Campinas em ~35 min · intensificando". */
 String bannerText(){
  if(!confident)return speedKmh<MIN_SPEED?"quase estacionário":"Movimento não resolvido";
  StringBuilder out=new StringBuilder();
  out.append("rumo ").append(cardinalPt()).append(" a ")
     .append(String.format(Locale.ROOT,"%.0f km/h",speedKmh));
  if(hasCity())out.append(" · aproximação de ").append(cityName)
     .append(" em ~").append(etaMinutes).append(" min");
  if(trend!=0)out.append(" · ").append(trendPt());
  return out.toString();
 }
}
