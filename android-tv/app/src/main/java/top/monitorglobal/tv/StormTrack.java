package top.monitorglobal.tv;
import java.util.*;

/** Conservative object tracking of actual reflectivity; no extrapolation or official warning; high reflectivity is only a hail-possibility indicator. */
final class StormTrack {
 static final int MIN_PIXELS=9,MAX_OBJECTS=80;
 static final long MAX_AGE=45*60000L,MIN_INTERVAL=3*60000L,MAX_INTERVAL=20*60000L;
 static final double MAX_SPEED=150,THRESHOLD=40,NOTICE_PEAK=50;
 final double previousLon,previousLat,lon,lat,peak,previousPeak,speed,bearing,area,previousArea;final long at,previousAt;
 StormProjection projection;
 StormTrack(Cell a,Cell b,long previousAt,long at){
  previousLon=a.lon;previousLat=a.lat;lon=b.lon;lat=b.lat;peak=b.peak;previousPeak=a.peak;area=b.area;previousArea=a.area;this.at=at;this.previousAt=previousAt;
  double d=distance(a.lat,a.lon,b.lat,b.lon);speed=d*3600000/(at-previousAt);
  double p=Math.toRadians(a.lat),q=Math.toRadians(b.lat),l=Math.toRadians(b.lon-a.lon);
  bearing=d<.5?Double.NaN:(Math.toDegrees(Math.atan2(Math.sin(l)*Math.cos(q),Math.cos(p)*Math.sin(q)-Math.sin(p)*Math.cos(q)*Math.cos(l)))+360)%360;
 }
 boolean hailPossible(){return peak>=60&&previousPeak>=60;}
 String direction(){return Double.isFinite(bearing)?new String[]{"N","NE","L","SE","S","SO","O","NO"}[(int)Math.round(bearing/45)%8]:"indefinida";}
 String movement(){return Double.isFinite(bearing)?String.format(Locale.ROOT,"%.0f km/h · %s",speed,direction()):"Movimento não resolvido";}
 boolean fresh(long now){return at<=now&&now-at<=MAX_AGE&&previousAt>0&&at-previousAt>=MIN_INTERVAL&&at-previousAt<=MAX_INTERVAL;}
 static boolean usable(float v){return Float.isFinite(v)&&v>=-30&&v<=100;}
 static double distance(double a,double b,double c,double d){
  double p=Math.toRadians(a),q=Math.toRadians(c),dy=q-p,dx=Math.toRadians(d-b);
  return 12742*Math.asin(Math.sqrt(Math.min(1,Math.pow(Math.sin(dy/2),2)+Math.cos(p)*Math.cos(q)*Math.pow(Math.sin(dx/2),2))));
 }
 static final class Cell {double lat,lon,area,radius,peak;boolean edge;}
 private static List<Cell> cells(RadarCappi g){
  int w=g.lon.length,h=g.lat.length,n=w*h;boolean[] visited=new boolean[n];int[] queue=new int[n];List<Cell> out=new ArrayList<>();
  for(int i=0;i<n;i++){
   if(Thread.currentThread().isInterrupted())return null;
   if(visited[i]||!usable(g.at(i/w,i%w))||g.at(i/w,i%w)<THRESHOLD)continue;
   int head=0,tail=1,minX=w,minY=h,maxX=0,maxY=0;double sumX=0,sumY=0,peak=0;boolean edge=false;queue[0]=i;visited[i]=true;
   while(head<tail){int k=queue[head++],y=k/w,x=k%w;sumX+=g.lon[x];sumY+=g.lat[y];peak=Math.max(peak,g.at(y,x));minX=Math.min(minX,x);maxX=Math.max(maxX,x);minY=Math.min(minY,y);maxY=Math.max(maxY,y);
    for(int dir=0;dir<4;dir++){int nx=x+(dir==0?-1:dir==1?1:0),ny=y+(dir==2?-1:dir==3?1:0);
     if(nx<0||ny<0||nx>=w||ny>=h){edge=true;continue;}float v=g.at(ny,nx);if(!usable(v)){edge=true;continue;}int next=ny*w+nx;if(v>=THRESHOLD&&!visited[next]){visited[next]=true;queue[tail++]=next;}
    }
   }
   if(tail<MIN_PIXELS)continue;
   Cell c=new Cell();c.lon=sumX/tail;c.lat=sumY/tail;c.peak=peak;c.edge=edge;
   double dx=distance(c.lat,g.lon[0],c.lat,g.lon[1]),dy=distance(g.lat[0],c.lon,g.lat[1],c.lon);
   c.area=tail*dx*dy;c.radius=Math.hypot((maxX-minX+1)*dx,(maxY-minY+1)*dy)/2;out.add(c);if(out.size()>MAX_OBJECTS)return null;
  }return out;
 }
 private static boolean regular(double[] a){if(a.length<2)return false;double step=(a[a.length-1]-a[0])/(a.length-1);if(!Double.isFinite(step)||Math.abs(step)<1e-6||Math.abs(step)>.1)return false;for(int i=1;i<a.length;i++)if(Math.abs(a[i]-a[i-1]-step)>Math.abs(step)*.02)return false;return true;}
 static List<StormTrack> match(RadarCappi old,RadarCappi next,long a,long b,long now){
  return match(old,next,a,b,now,NOTICE_PEAK);
 }
 static List<StormTrack> match(RadarCappi old,RadarCappi next,long a,long b,long now,double minPeak){
  if(old==null||next==null||a<=0||b>now||now-b>MAX_AGE||b-a<MIN_INTERVAL||b-a>MAX_INTERVAL||!Arrays.equals(old.lat,next.lat)||!Arrays.equals(old.lon,next.lon)||!regular(old.lat)||!regular(old.lon))return Collections.emptyList();
  List<Cell> left=cells(old),right=cells(next);if(left==null||right==null)return Collections.emptyList();double max=MAX_SPEED*(b-a)/3600000d;
  int[] forward=new int[left.size()],reverse=new int[right.size()],target=new int[left.size()];
  for(int i=0;i<left.size();i++)for(int j=0;j<right.size();j++){Cell x=left.get(i),y=right.get(j);if(distance(x.lat,x.lon,y.lat,y.lon)<=max+x.radius+y.radius){forward[i]++;reverse[j]++;target[i]=j;}}
  List<StormTrack> result=new ArrayList<>();
  for(int i=0;i<left.size();i++){if(forward[i]!=1)continue;int j=target[i];Cell x=left.get(i),y=right.get(j);if(reverse[j]!=1||x.edge||y.edge||y.area/x.area<.5||y.area/x.area>2||y.peak<minPeak||distance(x.lat,x.lon,y.lat,y.lon)>max)continue;StormTrack t=new StormTrack(x,y,a,b);if(t.fresh(now))result.add(t);}
  result.sort((x,y)->Double.compare(y.peak,x.peak));return result;
 }
}
