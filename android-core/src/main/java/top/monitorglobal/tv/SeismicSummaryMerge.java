package top.monitorglobal.tv;

/**
 * Optional seismic context (exposed-population estimate and nearby
 * reference cities). Three honest states per summary: real data,
 * "em consulta" (background lookup still running) and
 * "indisponível" (providers answered, no real data). A revision or
 * a failed retry must never downgrade a real summary back to
 * pending/missing: merging is field by field and real always wins.
 * Named SeismicSummaryMerge (not SeismicContext) because the mobile
 * app already has a package-private SeismicContext for its
 * "Entenda este sismo" sections in the same package; two classes
 * with the same fully-qualified name break the mobile dex merge.
 */
public final class SeismicSummaryMerge {
 private SeismicSummaryMerge(){}

 public static boolean real(String summary){
  return summary!=null&&!summary.isEmpty()
   &&!summary.endsWith("indisponível")&&!summary.endsWith("indisponíveis")
   &&!summary.endsWith("em consulta");
 }
 /** Fill pending/missing fields of {@code incoming} from the last
  *  real summaries of the same event; returns true if it changed. */
 public static boolean mergeInto(Alert incoming,String lastPopulation,String lastNearby){
  boolean changed=false;
  if(!real(incoming.populationSummary)&&real(lastPopulation)){
   incoming.populationSummary=lastPopulation;changed=true;
  }
  if(!real(incoming.nearbySummary)&&real(lastNearby)){
   incoming.nearbySummary=lastNearby;changed=true;
  }
  return changed;
 }
 /** Copy summaries from a silent context update into a displayed or
  *  queued alert of the same event; never downgrades real data. */
 public static boolean applyUpdate(Alert target,Alert update){
  if(target==null||update==null||!target.id.equals(update.id))return false;
  boolean changed=false;
  if(real(update.populationSummary)
   &&!update.populationSummary.equals(target.populationSummary)){
   target.populationSummary=update.populationSummary;changed=true;
  }else if(!real(target.populationSummary)
   &&update.populationSummary!=null&&!update.populationSummary.isEmpty()
   &&!update.populationSummary.equals(target.populationSummary)){
   target.populationSummary=update.populationSummary;changed=true;
  }
  if(real(update.nearbySummary)
   &&!update.nearbySummary.equals(target.nearbySummary)){
   target.nearbySummary=update.nearbySummary;changed=true;
  }else if(!real(target.nearbySummary)
   &&update.nearbySummary!=null&&!update.nearbySummary.isEmpty()
   &&!update.nearbySummary.equals(target.nearbySummary)){
   target.nearbySummary=update.nearbySummary;changed=true;
  }
  if(changed){
   target.contextVersion=update.contextVersion;
   target.contextState=update.contextState;
  }
  return changed;
 }
}
