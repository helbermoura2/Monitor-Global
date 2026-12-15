package top.monitorglobal.tv;

/** Converts the app satellite/radar frame into the pure core model the
 *  promoted broadcast strip consumes. Bitmap ownership stays with the
 *  original frame (its close() recycles); the core never recycles. */
final class ArgosMapFrames {
 private ArgosMapFrames(){}

 static ArgosMapFrame from(WeatherSatelliteClient.Frame frame){
  if(frame==null)return null;
  String motionText=frame.motion==null?null
   :frame.motion.description()+" · "+frame.motion.coherence();
  ArgosMapFrame out=new ArgosMapFrame(frame.image,frame.legend,frame.at,frame.scope,
   ArgosMapFrame.Source.valueOf(frame.source.name()),frame.radarCredit,
   frame.partialRadarCoverage,motionText,
   frame.motion==null?0:frame.motion.newerAt,
   frame.motion==null?0:frame.motion.olderAt);
  if(frame.storm!=null){
   out.stormPeakDbz=frame.storm.peak;
   out.stormPreviousAt=frame.storm.previousAt;
   out.stormMovementText=frame.storm.projection!=null
    ?frame.storm.projection.bannerText():frame.storm.movement();
   out.stormHailSignal=frame.hasHailSignal();
   out.stormPlace=frame.stormPlace;
  }
  out.alternate=from(frame.alternate);
  return out;
 }
}
