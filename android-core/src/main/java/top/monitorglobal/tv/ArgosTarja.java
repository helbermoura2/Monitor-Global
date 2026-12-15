package top.monitorglobal.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.view.View;
import android.widget.FrameLayout;
import java.util.List;

/**
 * Public facade of the official Argos Orbis lower-third ("tarja") promoted
 * to the shared android-core: virtual canvas 960x126, two red gradient tabs
 * (#ed1231 to #850008), black OLED body, dark-red clock plate, ticker and
 * the official golden eye-radar logo (asset shipped in this library).
 *
 * Per-event entrances are the approved 1.0.214 ones, unchanged: the effect
 * lives only inside the strip, centered in it; ALERTA EXTREMO is much
 * stronger than ALERTA SEVERO; Breaking News keeps its own opening.
 * Timing grammar (FULL): sweep 0-700ms, title 700-1060ms, hold to 2600ms,
 * seam 2600-3350ms; SOFT 750ms; OFF none. The host drives the wipe with
 * {@link Handle#setReveal(float)} over {@link Handle#entranceMs()}.
 *
 * What is here now: the seismic/tsunami/regional/summary strip content and
 * the entrance host for every category. What is NOT here yet: the civil /
 * rain / weather / market content view and the rich map drawing, which stay
 * in the Argos TV app for the next phase; {@link #entrance} already plays
 * the official civil severe/extreme entrance over host content.
 */
public final class ArgosTarja {
 public static final float VIRTUAL_WIDTH=960f;
 public static final float STRIP_HEIGHT=126f;

 /** Event categories with their official entrance variant. */
 public enum Category {
  BREAKING_NEWS, BRAZIL_EARTHQUAKE, REGIONAL_EARTHQUAKE, TSUNAMI,
  CIVIL_SEVERE, CIVIL_EXTREME, RAIN, WEATHER, MARKET, SUMMARY,
  SATELLITE, VOICE
 }

 private ArgosTarja(){}

 static TvEffectsController.EffectsCategory effectsCategory(Category category){
  switch(category){
   case BRAZIL_EARTHQUAKE:return TvEffectsController.EffectsCategory.BRAZIL;
   case REGIONAL_EARTHQUAKE:return TvEffectsController.EffectsCategory.REGIONAL;
   case TSUNAMI:return TvEffectsController.EffectsCategory.TSUNAMI;
   case CIVIL_SEVERE:case CIVIL_EXTREME:return TvEffectsController.EffectsCategory.CIVIL;
   case RAIN:return TvEffectsController.EffectsCategory.RAIN;
   case WEATHER:return TvEffectsController.EffectsCategory.WEATHER;
   case MARKET:return TvEffectsController.EffectsCategory.MARKET;
   case SUMMARY:return TvEffectsController.EffectsCategory.SUMMARY;
   case SATELLITE:return TvEffectsController.EffectsCategory.SATELLITE;
   case VOICE:return TvEffectsController.EffectsCategory.VOICE;
   default:return TvEffectsController.EffectsCategory.GLOBAL_M6;
  }
 }

 /** Default opening headline per category; civil splits severe/extreme. */
 public static String headline(Category category){
  switch(category){
   case CIVIL_SEVERE:return "ALERTA SEVERO";
   case CIVIL_EXTREME:return "ALERTA EXTREMO";
   default:return BannerOpening.title(effectsCategory(category));
  }
 }

 /** Seismic/tsunami strip (Breaking News M6+ included) with its entrance. */
 public static Handle seismic(Context context,Alert alert,boolean demo,boolean replay,
                              long durationMs,ArgosBannerConfig config){
  ArgosBannerConfig cfg=config==null?ArgosBannerConfig.defaults(context):config;
  NewsBannerView row=new NewsBannerView(context,alert,demo,replay,cfg);
  return wrap(context,row,row.effects,durationMs,cfg,false);
 }

 /** Regional M5.x strip with its entrance. */
 public static Handle regional(Context context,Alert alert,boolean demo,boolean replay,
                               long durationMs,ArgosBannerConfig config){
  ArgosBannerConfig cfg=config==null?ArgosBannerConfig.defaults(context):config;
  NewsBannerView row=new NewsBannerView(context,alert,demo,replay,true,cfg);
  return wrap(context,row,row.effects,durationMs,cfg,false);
 }

 /** Daily seismic summary strip with its entrance. */
 public static Handle summary(Context context,List<Alert> alerts,String day,boolean replay,
                              boolean complete,long durationMs,ArgosBannerConfig config){
  ArgosBannerConfig cfg=config==null?ArgosBannerConfig.defaults(context):config;
  NewsBannerView row=new NewsBannerView(context,alerts,day,replay,complete,cfg);
  return wrap(context,row,row.effects,durationMs,cfg,true);
 }

 /**
  * Official entrance for any category over host content sized to the strip
  * (126 virtual units tall, plus config.mapSpace() when a map area is
  * reserved). This is how a host plays e.g. the ALERTA EXTREMO entrance
  * today while the civil content view is still being promoted.
  * A null content view plays the entrance over an empty strip.
  */
 public static Handle entrance(Context context,Category category,String headline,String status,
                               View content,long durationMs,boolean replay,boolean demo,
                               ArgosBannerConfig config){
  ArgosBannerConfig cfg=config==null?ArgosBannerConfig.defaults(context):config;
  TvEffectsController policy=new TvEffectsController(effectsCategory(category),replay,demo,
   TvEffectsController.fromConfig(cfg.effectsMode()),cfg.frameListener());
  View row=content!=null?content:new View(context);
  BannerRevealLayout host=new BannerRevealLayout(context,cfg);
  host.addView(row,new FrameLayout.LayoutParams(-1,-1));
  host.reveal(policy.animated()?0:1);
  String title=headline==null||headline.isEmpty()?headline(category):headline;
  String badge=status==null||status.isEmpty()?(demo?"TESTE FICTÍCIO":replay?"REPLAY":"AO VIVO"):status;
  host.configure(policy,durationMs,title,badge);
  return new Handle(host,null,policy,cfg,false);
 }

 private static Handle wrap(Context context,NewsBannerView row,TvEffectsController policy,
                            long durationMs,ArgosBannerConfig cfg,boolean summary){
  BannerRevealLayout host=new BannerRevealLayout(context,cfg);
  host.addView(row,new FrameLayout.LayoutParams(-1,-1));
  host.reveal(policy.animated()?0:1);
  host.configure(policy,durationMs);
  return new Handle(host,row,policy,cfg,summary);
 }

 /** Official seismic slot duration for the host queue, in milliseconds. */
 public static long seismicDurationMs(Alert alert,int seconds){
  return BannerTimeline.durationMillis(alert,seconds);
 }

 /** Loads the official golden logo artwork shipped in this library. */
 public static void prepareLogo(Context context){OfficialArgosLogo.prepare(context);}
 public static boolean logoAvailable(){return OfficialArgosLogo.available();}

 /**
  * Draws the OFFICIAL animated Argos Orbis brand — the same
  * {@link OfficialArgosLogo} the overlay strip draws: stationary frame
  * and four symbols, eye blinking every 11 s, radar pointer sweeping
  * in 7.2 s — at its official place on the strip (right end,
  * x=830..925, y=31..93 of the 960x126 virtual canvas).
  *
  * For hosts whose strip content is still their own (civil/rain/storm
  * entrance over host content): scale the canvas to virtual strip
  * coordinates, call this, and keep invalidating the content view
  * (~30 fps is plenty for the sweep/blink) while it is shown. Never
  * redraw an invented approximation of the mark.
  *
  * @param elapsedMs presentation elapsed time driving blink/sweep
  * @param animate false freezes the eye open and the pointer
  * @param alpha 0..255, for hosts fading the strip in/out
  * @return false when the official artwork is unavailable (call
  *         {@link #prepareLogo(Context)} first); nothing is drawn
  */
 public static boolean drawOfficialBrand(Canvas canvas,long elapsedMs,
                                         boolean animate,int alpha){
  if(canvas==null||!OfficialArgosLogo.available())return false;
  OfficialArgosLogo.draw(canvas,elapsedMs,animate,
   Math.max(0,Math.min(255,alpha)));
  return true;
 }

 /** One presented strip: add {@link #view()}, then start it on first frame. */
 public static final class Handle {
  private final BannerRevealLayout host;
  private final NewsBannerView row;
  private final TvEffectsController policy;
  private final ArgosBannerConfig config;
  private final boolean summary;

  private Handle(BannerRevealLayout host,NewsBannerView row,TvEffectsController policy,
                 ArgosBannerConfig config,boolean summary){
   this.host=host;this.row=row;this.policy=policy;this.config=config;this.summary=summary;
  }

  public View view(){return host;}
  /** Virtual height to size the host window: strip plus reserved map area. */
  public float totalVirtualHeight(){return STRIP_HEIGHT+config.mapSpace();}
  public int mapSpace(){return config.mapSpace();}
  public boolean mapBelow(){return config.mapBelow();}
  public boolean animated(){return policy.animated();}
  /** Wipe-in duration the host should animate setReveal(0..1) over. */
  public long entranceMs(){return policy.entranceMs();}
  /** How long the opening holds before the content seam starts. */
  public long openingLeadMs(){return host.openingLead();}

  /**
   * Anchors drawing to the first visible frame, exactly as Argos TV does:
   * the opening starts at {@code whenUptimeMs}; summary content starts
   * after the opening lead, seismic content at the same instant.
   */
  public void startPresentation(long whenUptimeMs,boolean animated){
   host.startPresentation(whenUptimeMs);
   if(row!=null)row.startPresentation(whenUptimeMs+(summary?host.openingLead():0),animated);
  }

  /** Wipe progress: 0 hidden, 1 fully revealed. */
  public void setReveal(float progress){host.reveal(progress);}
  /** Marks the exit wipe (map retracts first). Pair with setReveal(1..0). */
  public void setExiting(){host.exiting();}
  public void stop(){policy.stop();}

  /** Seismic map-only tail, as in Argos TV; no-op without a map host. */
  public void configureSeismicTail(long stripMs,long tailMs){
   if(row!=null)row.configureSeismic(stripMs,tailMs);
  }
  public boolean enterSeismicMapOnly(){return row!=null&&row.enterSeismicMapOnly();}
 }
}
