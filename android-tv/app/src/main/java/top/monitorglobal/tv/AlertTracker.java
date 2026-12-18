package top.monitorglobal.tv;
import java.util.*;
/** Baseline and deduplication are independent for each healthy source. No disappearance means cancellation. */
public final class AlertTracker {
 public static final class Seen {public Alert bulletin;public String version,provider="";public long at;public boolean tracked;public double magnitude=Double.NaN,noticeMagnitude=Double.NaN;public String contextVersion="",populationSummary="",nearbySummary="";public Seen(String v,long a,boolean t){version=v;at=a;tracked=t;}}
 public final LinkedHashMap<String,Seen> seen=new LinkedHashMap<>();
 /** Silent context refreshes from the last accept(): same event,
  *  same version, better summaries. Never a new notification: no
  *  sound, no re-entry, only the page/queue/replay text updates. */
 public final List<Alert> contextUpdates=new ArrayList<>();public boolean earthquakeReady,tsunamiReady,targetsReady;public final Set<String> readyCatalogs=new HashSet<>();
 public List<Alert> accept(List<Alert> alerts,boolean earthquakeOk,boolean tsunamiOk,long now){
  return accept(alerts,earthquakeOk,tsunamiOk,now,Collections.emptyMap());
 }
 public List<Alert> accept(List<Alert> alerts,boolean earthquakeOk,boolean tsunamiOk,long now,Map<String,Boolean> catalogs){
  return accept(alerts,earthquakeOk,tsunamiOk,now,catalogs,false);
 }
 public List<Alert> accept(List<Alert> alerts,boolean earthquakeOk,boolean tsunamiOk,long now,Map<String,Boolean> catalogs,boolean targetsEnabled){
  List<Alert> notifications=new ArrayList<>();contextUpdates.clear();
  for(Alert a:alerts){boolean quake=a.kind.equals("earthquake");if(!quake&&!a.kind.equals("tsunami"))continue;if(quake&&!earthquakeOk||!quake&&!tsunamiOk)continue;
   String catalog=a.catalog.isEmpty()?a.provider:a.catalog;
   if(quake&&!catalogs.isEmpty()&&!Boolean.TRUE.equals(catalogs.get(catalog)))continue;
   boolean ready=quake?catalogs.isEmpty()?earthquakeReady:readyCatalogs.contains(catalog):tsunamiReady;Seen old=seen.get(a.id);
   if(old==null&&!a.aliases.isEmpty()){List<Seen> matches=new ArrayList<>();for(String id:a.aliases){Seen match=seen.get(id);if(match!=null&&!matches.contains(match))matches.add(match);}if(matches.size()==1)old=matches.get(0);}if(old==null&&!quake){List<Map.Entry<String,Seen>> matches=new ArrayList<>();for(Map.Entry<String,Seen> e:seen.entrySet())if(Alert.sameBulletin(e.getValue().bulletin,a))matches.add(e);if(matches.size()==1){old=matches.get(0).getValue();seen.remove(matches.get(0).getKey());}}
   boolean fresh=a.issuedAt<=now+300000&&now-a.issuedAt<=30*60000;
   // Context cache by event id: a revision born "em consulta" (or a
   // failed retry) keeps the last real summaries of this event.
   String servedPopulation=old==null?"":old.populationSummary,servedNearby=old==null?"":old.nearbySummary;
   if(quake&&old!=null)SeismicSummaryMerge.mergeInto(a,old.populationSummary,old.nearbySummary);
   boolean contextImproved=quake&&old!=null
    &&(!a.populationSummary.equals(servedPopulation)||!a.nearbySummary.equals(servedNearby))
    &&(SeismicSummaryMerge.real(a.populationSummary)||SeismicSummaryMerge.real(a.nearbySummary)
     ||!a.contextVersion.isEmpty()&&!a.contextVersion.equals(old.contextVersion));
   boolean changed=old==null||!(old.version.equals(a.version)||!quake&&!a.legacyVersion.isEmpty()&&old.version.equals(a.legacyVersion))||!quake&&a.eligible&&!old.tracked,tracked=a.eligible||old!=null&&old.tracked;
   double notice=old==null?Double.NaN:Double.isFinite(old.noticeMagnitude)?old.noticeMagnitude:old.magnitude;
   String beforeProvider=old==null?"":old.provider.isEmpty()&&a.id.contains(":")?a.id.substring(0,a.id.indexOf(':')):old.provider;
   boolean sourceChanged=quake&&old!=null&&!beforeProvider.isEmpty()&&!a.provider.isEmpty()&&!beforeProvider.equals(a.provider);
   boolean important=sourceChanged||!quake||old==null||old.magnitude==a.magnitude||importantChange(notice,a.magnitude);
   boolean targeted=targetsEnabled&&targetsReady&&quake&&!a.targetArea.isEmpty()&&Double.isFinite(a.magnitude)&&a.magnitude>=5&&a.magnitude<6&&Double.isFinite(a.depth)&&a.depth>=0&&a.depth<=70;
   boolean primary=tracked;boolean notify=ready&&changed&&fresh&&(primary||targeted)&&important;
   if(notify){Alert out=quake&&old!=null?a.revised(notice):a;if(sourceChanged){out.previousMagnitude=Double.NaN;out.revision=String.format(Locale.forLanguageTag("pt-BR"),"Nova estimativa · %s M%.1f · antes %s M%.1f",a.provider,a.magnitude,beforeProvider,notice);}out.compact=!primary&&targeted;notifications.add(out);}
   if(contextImproved&&!notify)contextUpdates.add(a);
   Seen next=new Seen(a.version,now,tracked);
   next.contextVersion=a.contextVersion;
   next.populationSummary=SeismicSummaryMerge.real(a.populationSummary)?a.populationSummary:servedPopulation;
   next.nearbySummary=SeismicSummaryMerge.real(a.nearbySummary)?a.nearbySummary:servedNearby;
   // What was last served for this id (real or honest pending/
   // missing), so the next improvement is detected exactly once.
   if(!SeismicSummaryMerge.real(next.populationSummary))next.populationSummary=a.populationSummary;
   if(!SeismicSummaryMerge.real(next.nearbySummary))next.nearbySummary=a.nearbySummary;if(!quake)next.bulletin=a.bulletinIdentity();next.provider=a.provider;next.magnitude=a.magnitude;next.noticeMagnitude=old==null||notify||sourceChanged?a.magnitude:notice;seen.put(a.id,next);
  }
  for(Map.Entry<String,Boolean> entry:catalogs.entrySet())if(Boolean.TRUE.equals(entry.getValue()))readyCatalogs.add(entry.getKey());
  if(earthquakeOk){earthquakeReady=true;targetsReady=true;}if(tsunamiOk)tsunamiReady=true;
  seen.entrySet().removeIf(e->now-e.getValue().at>72*3600000L);while(seen.size()>256)seen.remove(seen.keySet().iterator().next());return notifications;
 }
 private static boolean importantChange(double before,double after){return !Double.isFinite(before)||!Double.isFinite(after)||Math.abs(after-before)>=.3-1e-8||(before>=6)!=(after>=6)||(before>=7)!=(after>=7)||after>=6&&Math.round(after*10)!=Math.round(before*10);}
}
