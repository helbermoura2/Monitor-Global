package top.monitorglobal.tv;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Mapa animado estilo Moji (item 3, variante B): a linha do tempo pura
 * da sequencia de frames do inset. Sem Android aqui alem do modelo
 * ArgosMapFrame -- a matematica de crossfade/hold/loop e testavel em
 * JUnit puro, como o resto do core.
 *
 * Gramatica (plano mapa-animado-demo): frames cronologicos compostos
 * (cada um ja traz nuvem+eco+pins assados pelo produtor, com at e
 * satelliteAt proprios), crossfade real de ~250 ms entre vizinhos,
 * hold de 2 s no mais novo, loop de ~6 s (frames x 700 ms + hold).
 * FULL repete o loop enquanto na tela; SOFT faz uma passada e para
 * no mais novo; OFF (e reduced-motion, via bodyMode) fica parado no
 * mais novo. Sem Ken Burns e sem interpolar eco/raio: entre dois
 * frames so existe o crossfade das duas imagens reais.
 *
 * Variante B (fases): cada frame pode declarar uma fase protagonista
 * (ArgosMapFrame.Phase CLOUD/RAIN/LIGHTNING); a sequencia pode ser
 * cronologica composta (tudo NONE) ou agrupada por fase
 * (nuvem -> chuva -> raios) -- o core nao reordena fases, so ordena
 * por at dentro do que o produtor entregou e rotula a fase do frame
 * dominante com um chip discreto. A escolha e do produtor; o core
 * suporta as duas com a mesma timeline.
 *
 * Memoria (Fire Stick 2 GB): teto de 6 frames, aresta maxima de
 * 512 px por frame (a view reduz na entrada e recicla o original),
 * ~1 MiB por frame ARGB_8888 no pior caso. A posse dos bitmaps da
 * sequencia e transferida ao core: sequencia substituida/limpa tem
 * os bitmaps reciclados pela view (exceto os compartilhados com a
 * sequencia nova). O produtor nao deve reusar nem cachear esses
 * bitmaps -- decodifica copias dedicadas para a sequencia. O frame
 * unico (setMapFrame) mantem a posse antiga, do produtor.
 */
final class ArgosMapSequence {
 static final int MAX_FRAMES=6;
 static final int MAX_EDGE_PX=512;
 static final long FRAME_MS=700;
 static final long CROSSFADE_MS=250;
 static final long HOLD_MS=2000;

 private ArgosMapSequence(){}

 /** Duracao de um ciclo completo (uma passada) para n frames. */
 static long cycleMs(int frameCount){
  if(frameCount<=1)return 0;
  return frameCount*FRAME_MS+HOLD_MS;
 }

 /**
  * Saneia a entrega do produtor: descarta nulos/sem horario/com
  * imagem reciclada, ordena por at (fase desempata na ordem
  * nuvem->chuva->raios para o mesmo instante), remove duplicados
  * (mesmo at+mesma fase, vale o ultimo entregue) e mantem so os
  * MAX_FRAMES mais novos. Lista vazia = entrega recusada.
  */
 static List<ArgosMapFrame> sanitize(List<ArgosMapFrame> delivered){
  if(delivered==null||delivered.isEmpty())return Collections.emptyList();
  List<ArgosMapFrame> frames=new ArrayList<>();
  for(ArgosMapFrame frame:delivered){
   if(frame==null||frame.at<=0)continue;
   if(frame.image!=null&&frame.image.isRecycled())continue;
   frames.add(frame);
  }
  frames.sort((a,b)->{
   int byAt=Long.compare(a.at,b.at);
   return byAt!=0?byAt:Integer.compare(phaseOrder(a),phaseOrder(b));
  });
  List<ArgosMapFrame> deduped=new ArrayList<>();
  for(ArgosMapFrame frame:frames){
   int last=deduped.size()-1;
   if(last>=0&&deduped.get(last).at==frame.at
       &&deduped.get(last).phase==frame.phase)deduped.set(last,frame);
   else deduped.add(frame);
  }
  if(deduped.size()>MAX_FRAMES)
   deduped=new ArrayList<>(deduped.subList(deduped.size()-MAX_FRAMES,deduped.size()));
  return Collections.unmodifiableList(deduped);
 }

 private static int phaseOrder(ArgosMapFrame frame){
  if(frame.phase==null)return 0;
  switch(frame.phase){
   case CLOUD:return 1;
   case RAIN:return 2;
   case LIGHTNING:return 3;
   default:return 0;
  }
 }

 /** Mesma sequencia (mesmos horarios+fases): reentrega nao reinicia o loop. */
 static boolean sameSequence(List<ArgosMapFrame> a,List<ArgosMapFrame> b){
  if(a==null||b==null||a.size()!=b.size())return false;
  for(int i=0;i<a.size();i++)
   if(a.get(i).at!=b.get(i).at||a.get(i).phase!=b.get(i).phase)return false;
  return true;
 }

 /** Estado da timeline num instante: quem desenha, quem sai, com que alpha. */
 static final class State {
  /** Frame que entra/domina (indice na lista saneada). */
  final int index;
  /** Frame anterior sob o crossfade; -1 = nenhum (desenha so o index). */
  final int previousIndex;
  /** Alpha do frame que entra, 0..255; 255 = sem crossfade em curso. */
  final int incomingAlpha;
  /** Frame dominante para rotulos (horario do footer, chip de fase):
   *  o que entra quando ja passou da metade do crossfade. */
  final int dominantIndex;
  State(int index,int previousIndex,int incomingAlpha,int dominantIndex){
   this.index=index;this.previousIndex=previousIndex;
   this.incomingAlpha=incomingAlpha;this.dominantIndex=dominantIndex;
  }
 }

 /**
  * Estado em elapsedMs desde a aceitacao da sequencia.
  * OFF: parado no mais novo. SOFT: uma passada e para no mais novo.
  * FULL: loop continuo (a volta cruza do mais novo para o mais
  * antigo com o mesmo crossfade; os ticks do footer mostram a volta).
  * Frame unico: ele mesmo, alpha cheio, qualquer modo (host antigo
  * intacto).
  */
 static State stateAt(int frameCount,long elapsedMs,
                      TvEffectsController.EffectsMode mode){
  int newest=Math.max(0,frameCount-1);
  if(frameCount<=1||mode==null||mode==TvEffectsController.EffectsMode.OFF)
   return new State(newest,-1,255,newest);
  long cycle=cycleMs(frameCount);
  long t=Math.max(0,elapsedMs);
  if(mode==TvEffectsController.EffectsMode.SOFT&&t>=cycle)
   return new State(newest,-1,255,newest);
  if(mode==TvEffectsController.EffectsMode.FULL)t%=cycle;
  int index=(int)Math.min(newest,t/FRAME_MS);
  long slotElapsed=t-index*FRAME_MS;
  // O primeiro frame da passada SOFT entra direto (sem anterior);
  // no FULL ele cruza a partir do mais novo, fechando o loop.
  int previous=index>0?index-1
   :(mode==TvEffectsController.EffectsMode.FULL?newest:-1);
  if(previous<0||previous==index||slotElapsed>=CROSSFADE_MS)
   return new State(index,-1,255,index);
  float progress=slotElapsed/(float)CROSSFADE_MS;
  // Smoothstep: comeca e termina macio, sem acelerar o dado.
  float eased=progress*progress*(3f-2f*progress);
  int alpha=Math.round(255f*eased);
  int dominant=alpha>=128?index:previous;
  return new State(index,previous,alpha,dominant);
 }
}
