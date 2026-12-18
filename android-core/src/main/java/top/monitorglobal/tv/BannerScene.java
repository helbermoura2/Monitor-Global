package top.monitorglobal.tv;

/** Internal contract between BannerRevealLayout (opening/wipe host) and the
 * strip content views, all in the core: seismic, Brazil and broadcast. */
interface BannerScene {
 int mapSpace();
 void mapReveal(float progress);
 default float bodyHeight(){return 126f;}
 default boolean seismicMapOnly(){return false;}
 /** Non-null headline/status replace the category defaults in the opening. */
 default String openingHeadline(){return null;}
 default String openingStatus(){return null;}
 default void iconOpeningDelay(long delayMs){}
 /** Settle do corpo no relogio da apresentacao inteira (fim da
  *  abertura; 0 sem abertura): contagem/stagger/brilho do corpo
  *  comecam aqui, nunca escondidos atras da abertura nem
  *  mexendo nela. Cenas cujo relogio comeca na apresentacao
  *  (sismo/Brasil) usam; as de relogio pos-abertura ignoram. */
 default void bodySettleMs(long settleMs){}
 /** Serie real de closes p/ grafico da abertura de COTAÇÕES;
  *  vazia = sem grafico (nunca sintetizada). */
 default double[] marketSeries(){return new double[0];}
}
