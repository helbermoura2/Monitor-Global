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

 private final EffectsMode effectsMode;
 private final int accentColor;
 private final boolean mapBelow;
 private final int mapSpace;
 private final MapHostFactory mapHostFactory;
 private final boolean globalM6IntroEnabled;
 private final boolean cinemaModeEnabled;
 private final boolean brazilAlert;
 private final boolean weatherMapEnabled;
 private final FrameListener frameListener;

 private ArgosBannerConfig(Builder b){
  effectsMode=b.effectsMode==null?EffectsMode.FULL:b.effectsMode;
  accentColor=b.accentColor;
  mapBelow=b.mapBelow;
  mapSpace=Math.max(0,b.mapSpace);
  mapHostFactory=b.mapHostFactory;
  globalM6IntroEnabled=b.globalM6IntroEnabled;
  cinemaModeEnabled=b.cinemaModeEnabled;
  brazilAlert=b.brazilAlert;
  weatherMapEnabled=b.weatherMapEnabled;
  frameListener=b.frameListener;
 }

 public EffectsMode effectsMode(){return effectsMode;}
 public int accentColor(){return accentColor;}
 /** True when the strip sits at the top and the map area below it. */
 public boolean mapBelow(){return mapBelow;}
 /** Virtual units (dp in Argos TV) reserved for the map; 0 = strip only. */
 public int mapSpace(){return mapSpace;}
 public MapHostFactory mapHostFactory(){return mapHostFactory;}
 public boolean globalM6IntroEnabled(){return globalM6IntroEnabled;}
 public boolean cinemaModeEnabled(){return cinemaModeEnabled;}
 public boolean brazilAlert(){return brazilAlert;}
 /** Weather/rain strips reserve the satellite map inset (Argos TV
  *  "weatherSatellite" preference). Default true, as in Argos TV. */
 public boolean weatherMapEnabled(){return weatherMapEnabled;}
 public FrameListener frameListener(){return frameListener;}

 /** Strip-only defaults: no map area, full effects, original accent. */
 public static ArgosBannerConfig defaults(){
  return new Builder().build();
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
  private boolean globalM6IntroEnabled=true;
  private boolean cinemaModeEnabled;
  private boolean brazilAlert;
  private boolean weatherMapEnabled=true;
  private FrameListener frameListener;

  public Builder effectsMode(EffectsMode mode){effectsMode=mode;return this;}
  public Builder accentColor(int color){accentColor=color;return this;}
  public Builder mapBelow(boolean below){mapBelow=below;return this;}
  public Builder mapSpace(int space){mapSpace=space;return this;}
  public Builder mapHostFactory(MapHostFactory factory){mapHostFactory=factory;return this;}
  public Builder globalM6IntroEnabled(boolean enabled){globalM6IntroEnabled=enabled;return this;}
  public Builder cinemaModeEnabled(boolean enabled){cinemaModeEnabled=enabled;return this;}
  public Builder brazilAlert(boolean brazil){brazilAlert=brazil;return this;}
  public Builder weatherMapEnabled(boolean enabled){weatherMapEnabled=enabled;return this;}
  public Builder frameListener(FrameListener listener){frameListener=listener;return this;}
  public ArgosBannerConfig build(){return new ArgosBannerConfig(this);}
 }
}
