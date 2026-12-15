package top.monitorglobal.tv;

/** Internal contract between BannerRevealLayout (opening/wipe host) and the
 * strip content views. Implemented by the seismic strip in the core and by
 * the Brazil/broadcast strips that still live in the Argos TV app. */
interface BannerScene {
 int mapSpace();
 void mapReveal(float progress);
 default float bodyHeight(){return 126f;}
 default boolean seismicMapOnly(){return false;}
 /** Non-null headline/status replace the category defaults in the opening. */
 default String openingHeadline(){return null;}
 default String openingStatus(){return null;}
 default void iconOpeningDelay(long delayMs){}
}
