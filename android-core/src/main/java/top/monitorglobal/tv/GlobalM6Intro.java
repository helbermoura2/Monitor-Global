package top.monitorglobal.tv;

/** Eligibility and approved video-2 timing. BannerOpening owns the single scene.
 * No rendering over NewsBannerView: the host switches from opening to data.
 */
final class GlobalM6Intro {
 static final long TITLE_START_MS=700,HOLD_END_MS=2600,END_MS=3350;
 private GlobalM6Intro(){}
 /** Host decisions arrive as parameters: the core never reads host prefs.
  * cinemaModeEnabled/introEnabled/brazilAlert mirror the TV host exactly. */
 static boolean eligible(Alert a,boolean demo,boolean replay,
                         boolean summary,boolean regional,
                         boolean cinemaModeEnabled,boolean introEnabled,boolean brazilAlert){
  return !cinemaModeEnabled&&!summary&&!regional&&!replay
   &&a!=null&&"earthquake".equals(a.kind)&&!a.compact
   &&Double.isFinite(a.magnitude)&&a.magnitude>=6
   &&(a.revision==null||a.revision.isEmpty())
   &&a.companion==null
   &&!brazilAlert
   &&introEnabled;
 }

 static boolean visible(long elapsed,boolean animated){return animated&&elapsed>=0&&elapsed<END_MS;}
}
