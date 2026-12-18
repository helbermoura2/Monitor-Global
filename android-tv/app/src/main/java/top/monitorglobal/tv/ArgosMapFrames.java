package top.monitorglobal.tv;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/** Converts the app satellite/radar frame into the pure core model the
 *  promoted broadcast strip consumes. Bitmap ownership stays with the
 *  original frame (its close() recycles); the core never recycles.
 *  Conversion is cached by identity: suppliers are polled on every draw
 *  and the strip keys its fade/sequence timing on frame identity, so the
 *  same app frame must yield the same core frame. */
final class ArgosMapFrames {
 private ArgosMapFrames(){}

 private static final Map<WeatherSatelliteClient.Frame,ArgosMapFrame> CACHE=
  Collections.synchronizedMap(new WeakHashMap<>());

 static ArgosMapFrame from(WeatherSatelliteClient.Frame frame){
  if(frame==null)return null;
  ArgosMapFrame cached=CACHE.get(frame);
  if(cached!=null)return cached;
  String motionText=frame.motion==null?null
   :frame.motion.description()+" · "+frame.motion.coherence();
  ArgosMapFrame out=new ArgosMapFrame(frame.image,frame.legend,frame.at,frame.scope,
   ArgosMapFrame.Source.valueOf(frame.source.name()),frame.radarCredit,
   frame.partialRadarCoverage,motionText,
   frame.motion==null?0:frame.motion.newerAt,
   frame.motion==null?0:frame.motion.olderAt);
  out.satelliteBase=frame.satelliteBase;
  out.satelliteAt=frame.satelliteAt;
  if(frame.storm!=null){
   out.stormPeakDbz=frame.storm.peak;
   out.stormPreviousAt=frame.storm.previousAt;
   out.stormMovementText=frame.storm.projection!=null
    ?frame.storm.projection.bannerText():frame.storm.movement();
   out.stormHailSignal=frame.hasHailSignal();
   out.stormPlace=frame.stormPlace;
  }
  CACHE.put(frame,out);
  out.alternate=from(frame.alternate);
  return out;
 }
}
