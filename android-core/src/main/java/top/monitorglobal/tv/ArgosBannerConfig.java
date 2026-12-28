package top.monitorglobal.tv;

import android.content.Context;

/**
 * Every host decision the official Argos strip needs, injected by parameter.
 * The core never reads host preferences: Argos TV builds this from its own
 * Prefs (see TvBannerHost in the TV app) and Mosaico TV builds it from its
 * own settings. Defaults mirror the Argos TV defaults: full effects, the
 * original #38bdf8 accent, strip at the bottom, no map area.
 */
public final class ArgosBannerConfig {
 /** Entrance/effects intensity, same grammar as the Argos TV setting. */
 public enum EffectsMode { FULL, SOFT, OFF }

 /** Optional frame-timing hook (Argos TV diagnostics). Null disables it. */
 public interface FrameListener {
  void frame(long startedNanos,long durationNanos,boolean animated);
  void resetFrameClock();
 }

 /** Creates the host map drawer; see {@link ArgosBannerMapHost}. */
 public interface MapHostFactory {
  ArgosBannerMapHost create(Context context,Runnable invalidate);
 }

 public static final int DEFAULT_ACCENT_COLOR=0xff38bdf8;
 /** Map frame right edge in virtual units: the strip's right edge (925),
  * as the Argos TV overlay has always anchored it. A host drawing the map
  * in a side column (Mosaico L) passes that column's right edge instead. */
 public static final float DEFAULT_MAP_RIGHT_EDGE=BannerMapPlacement.DEFAULT_RIGHT_EDGE;
 /** Strip right edge in virtual units: 925, as the Argos TV overlay
  * has always drawn it. A host whose side column/inset ends further
  * right (Mosaico L: 948) passes that same edge here so the ready
  * strip stretches to meet the column -- right block translated,
  * nothing redrawn. Clamped to [925,960]. */
 public static final float DEFAULT_STRIP_RIGHT_EDGE=StripGeometry.DEFAULT_RIGHT;

 private final EffectsMode effectsMode;
 private final int accentColor;
 private final boolean mapBelow;
 private final int mapSpace;
 private final MapHostFactory mapHostFactory;
 private final float mapRightEdge;
 private final float mapLeftEdge;
 private final String footerTickerDetails;
 private final float stripRightEdge;
 private final boolean globalM6IntroEnabled;
 private final boolean cinemaModeEnabled;
 private final boolean brazilAlert;
 private final boolean brazilBackupModel;
 private final boolean weatherMapEnabled;
 private final boolean rainAmbient;
 private final boolean marketOpeningHold;
 private final boolean forecastSideColumn;
 private final FrameListener frameListener;

 private ArgosBannerConfig(Builder b){
  effectsMode=b.effectsMode==null?EffectsMode.FULL:b.effectsMode;
  accentColor=b.accentColor;
  mapBelow=b.mapBelow;
  mapSpace=Math.max(0,b.mapSpace);
  mapHostFactory=b.mapHostFactory;
  mapRightEdge=BannerMapPlacement.sanitizeRightEdge(b.mapRightEdge);
  mapLeftEdge=BannerMapPlacement.sanitizeLeftEdge(b.mapLeftEdge,mapRightEdge);
  footerTickerDetails=b.footerTickerDetails==null?"":b.footerTickerDetails;
  stripRightEdge=StripGeometry.sanitize(b.stripRightEdge);
  globalM6IntroEnabled=b.globalM6IntroEnabled;
  cinemaModeEnabled=b.cinemaModeEnabled;
  brazilAlert=b.brazilAlert;
  brazilBackupModel=b.brazilBackupModel;
  weatherMapEnabled=b.weatherMapEnabled;
  rainAmbient=b.rainAmbient;
  marketOpeningHold=b.marketOpeningHold;
  forecastSideColumn=b.forecastSideColumn;
  frameListener=b.frameListener;
 }

 public EffectsMode effectsMode(){return effectsMode;}
 public int accentColor(){return accentColor;}
 /** True when the strip sits at the top and the map area below it. */
 public boolean mapBelow(){return mapBelow;}
 /** Virtual units (dp in Argos TV) reserved for the map; 0 = strip only. */
 public int mapSpace(){return mapSpace;}
 public MapHostFactory mapHostFactory(){return mapHostFactory;}
 /** Virtual right edge the map frame anchors to; see DEFAULT_MAP_RIGHT_EDGE. */
 public float mapRightEdge(){return mapRightEdge;}
 /** Virtual left edge of the map frame; 0 (default) keeps the
  * historical portrait frame anchored only by its right edge
  * (200x250, Argos TV unchanged). A host whose side column is
  * the map itself (Mosaico L, Helber 2026-12-19: details go to
  * the strip footer ticker, only validity above the map) passes
  * the column's left edge too: the frame then stretches from
  * mapLeftEdge to mapRightEdge and mapSpace-4 tall, drawn in
  * those exact virtual units, no anisotropic distortion. */
 public float mapLeftEdge(){return mapLeftEdge;}
 /** Host detail text appended to the strip's EXISTING scrolling
  * footer ticker (separator " • "), on every route
  * (TvBroadcastInfoView, NewsBannerView, BrazilNationalBannerView).
  * Body, tabs, logo, clock and site of the ready strip are never
  * touched. Default "" = ticker identical to today. */
 public String footerTickerDetails(){return footerTickerDetails;}
 /** Appends host details to a route ticker; empty details (the
  * default) return the ticker byte-identical. */
 static String appendTickerDetails(String ticker,String details){
  if(details==null||details.isEmpty())return ticker;
  if(ticker==null||ticker.isEmpty())return details;
  return ticker+" • "+details;
 }
 /** Virtual right edge the strip itself ends at; see DEFAULT_STRIP_RIGHT_EDGE. */
 public float stripRightEdge(){return stripRightEdge;}
 StripGeometry stripGeometry(){return StripGeometry.of(stripRightEdge);}
 public boolean globalM6IntroEnabled(){return globalM6IntroEnabled;}
 public boolean cinemaModeEnabled(){return cinemaModeEnabled;}
 public boolean brazilAlert(){return brazilAlert;}
 /** Brazil strip backup map model (Argos TV "brazilBannerModel"
  * preference). Default false = the approved model. */
 public boolean brazilBackupModel(){return brazilBackupModel;}
 /** Weather/rain strips reserve the satellite map inset (Argos TV
  *  "weatherSatellite" preference). Default true, as in Argos TV. */
 public boolean weatherMapEnabled(){return weatherMapEnabled;}
 /** Ambient rain behind the strip content (depth particles contained
  * in the 960x126 strip, behind tabs/text/logo). The host enables it
  * ONLY on the rain route (Argos TV fallback / Mosaico L rain event);
  * the core still draws it solely on the rain strip and never with
  * effects OFF. Default false: every other category is unchanged. */
 public boolean rainAmbient(){return rainAmbient;}
 /** Hold the centered market opening scene (the real BannerOpening
  * "COTAÇÕES" entrance) for the whole slot instead of seaming into
  * the strip body. Opt-in for the marketHeadline route only (Mosaico
  * L, where the values live in the side column): the opening stays
  * visible until the slot ends, there is no content seam and the
  * exit never flashes the body. The core applies it solely to the
  * marketHeadline strip; every other category/route is unchanged,
  * and effects OFF still shows the static body. Default false. */
 public boolean marketOpeningHold(){return marketOpeningHold;}
 /** Host side column already shows the forecast hour-by-hour big
  * (Mosaico L, Helber 2026-12-27/28): the central strip then must
  * NOT repeat the hourly cells -- it shows peak, now and next days
  * on the black OLED plate. Explicit host fact, never inferred
  * from strip geometry: forecast has no map inset, so the bridge
  * never passed stripRightEdge and geo.dx stayed 0 in the L,
  * duplicating cells central+side (foto beta181 2026-12-28).
  * Default false: Argos TV overlay keeps the hourly cells. */
 public boolean forecastSideColumn(){return forecastSideColumn;}
 public FrameListener frameListener(){return frameListener;}

 /** Copy with every field preserved, for a host deriving a per-route
  * variant (e.g. rainAmbient(true) only for the rain strip). */
 public Builder toBuilder(){
  return new Builder()
   .effectsMode(effectsMode).accentColor(accentColor).mapBelow(mapBelow)
   .mapSpace(mapSpace).mapHostFactory(mapHostFactory)
   .mapRightEdge(mapRightEdge).mapLeftEdge(mapLeftEdge)
   .footerTickerDetails(footerTickerDetails)
   .stripRightEdge(stripRightEdge)
   .globalM6IntroEnabled(globalM6IntroEnabled)
   .cinemaModeEnabled(cinemaModeEnabled).brazilAlert(brazilAlert)
   .brazilBackupModel(brazilBackupModel)
   .weatherMapEnabled(weatherMapEnabled).rainAmbient(rainAmbient)
   .marketOpeningHold(marketOpeningHold)
   .forecastSideColumn(forecastSideColumn)
   .frameListener(frameListener);
 }

 /** Strip-only defaults: no map area, full effects, original accent. */
 public static ArgosBannerConfig defaults(){
  return new Builder().build();
 }

 /** The official rich map (MapInset, promoted to this core in Fase 3):
  * epicenter/tsunami/satellite/ShakeMap, assets maps/land.json and
  * maps/demo-vanuatu.json merged from the library. Argos TV and Mosaico TV
  * both use this factory, so the map is identical in the overlay and in
  * the L side column. */
 public static MapHostFactory defaultMapHostFactory(){
  return (context,invalidate)->new MapInset(context,invalidate);
 }

 /** Defaults with the map area sized from the display, as Argos TV does.
  * Still draws no map until a MapHostFactory is supplied. */
 public static ArgosBannerConfig defaults(Context context){
  return new Builder().mapSpace(BannerMapPlacement.insetDp(context)).build();
 }

 public static final class Builder {
  private EffectsMode effectsMode=EffectsMode.FULL;
  private int accentColor=DEFAULT_ACCENT_COLOR;
  private boolean mapBelow;
  private int mapSpace;
  private MapHostFactory mapHostFactory;
  private float mapRightEdge=DEFAULT_MAP_RIGHT_EDGE;
  private float mapLeftEdge;
  private String footerTickerDetails="";
  private float stripRightEdge=DEFAULT_STRIP_RIGHT_EDGE;
  private boolean globalM6IntroEnabled=true;
  private boolean cinemaModeEnabled;
  private boolean brazilAlert;
  private boolean brazilBackupModel;
  private boolean weatherMapEnabled=true;
  private boolean rainAmbient;
  private boolean marketOpeningHold;
  private boolean forecastSideColumn;
  private FrameListener frameListener;

  public Builder effectsMode(EffectsMode mode){effectsMode=mode;return this;}
  public Builder accentColor(int color){accentColor=color;return this;}
  public Builder mapBelow(boolean below){mapBelow=below;return this;}
  public Builder mapSpace(int space){mapSpace=space;return this;}
  public Builder mapHostFactory(MapHostFactory factory){mapHostFactory=factory;return this;}
  /** Invalid/absent edge (NaN, <=0) falls back to DEFAULT_MAP_RIGHT_EDGE. */
  public Builder mapRightEdge(float rightEdge){mapRightEdge=rightEdge;return this;}
  /** Invalid/absent edge (NaN, <=0, >= mapRightEdge) sanitizes to
   * 0 = historical right-anchored portrait frame. */
  public Builder mapLeftEdge(float leftEdge){mapLeftEdge=leftEdge;return this;}
  /** Null becomes ""; see {@link ArgosBannerConfig#footerTickerDetails()}. */
  public Builder footerTickerDetails(String details){footerTickerDetails=details;return this;}
  /** Invalid/absent edge (NaN, <=0) falls back to DEFAULT_STRIP_RIGHT_EDGE. */
  public Builder stripRightEdge(float rightEdge){stripRightEdge=rightEdge;return this;}
  public Builder globalM6IntroEnabled(boolean enabled){globalM6IntroEnabled=enabled;return this;}
  public Builder cinemaModeEnabled(boolean enabled){cinemaModeEnabled=enabled;return this;}
  public Builder brazilAlert(boolean brazil){brazilAlert=brazil;return this;}
  public Builder brazilBackupModel(boolean backup){brazilBackupModel=backup;return this;}
  public Builder weatherMapEnabled(boolean enabled){weatherMapEnabled=enabled;return this;}
  /** See {@link ArgosBannerConfig#rainAmbient()}. */
  public Builder rainAmbient(boolean enabled){rainAmbient=enabled;return this;}
  /** See {@link ArgosBannerConfig#marketOpeningHold()}. */
  public Builder marketOpeningHold(boolean enabled){marketOpeningHold=enabled;return this;}
  /** See {@link ArgosBannerConfig#forecastSideColumn()}. */
  public Builder forecastSideColumn(boolean enabled){forecastSideColumn=enabled;return this;}
  public Builder frameListener(FrameListener listener){frameListener=listener;return this;}
  public ArgosBannerConfig build(){return new ArgosBannerConfig(this);}
 }
}
