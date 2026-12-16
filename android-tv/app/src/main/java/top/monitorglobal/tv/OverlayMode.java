package top.monitorglobal.tv;

import android.content.Context;

/**
 * Fase 2 Argos no Mosaico: tarjas do overlay do Argos TV ligadas/desligadas
 * (botao no Argos do celular, escopo 'overlay' do relay, ou switch local).
 * Desligado = "so dentro do Mosaico": evento redirecionado exibe no Mosaico
 * sem overlay; sem confirmacao do Mosaico, so o critico de verdade
 * (tsunami warning/threat, Defesa Civil SEVERO/EXTREMO CAP e cell
 * broadcast, Breaking News M6+) ainda
 * cai para o overlay, para nunca perder alerta critico. O resto e suprimido.
 */
final class OverlayMode {
 static final String PREF="overlayEnabled", REMOTE="overlayRemote",
  SYNC="overlayRemoteSync", APPLIED="overlayRemoteApplied",
  APPLIED_VERSION="overlayRemoteAppliedVersion";
 private OverlayMode(){}
 static boolean enabled(Context context){return Prefs.get(context).getBoolean(PREF,true);}
 /** Overlay pode desenhar: ligado, ou evento critico sem Mosaico confirmando. */
 static boolean allowsOverlay(Context context,boolean critical){
  return enabled(context)||critical;
 }
 /**
  * Quando o som do alerta toca. Ligado ou critico: na hora, sem esperar
  * ack (critico nunca espera). Desligado e nao critico: so quando a
  * exibicao e confirmada (ack do Mosaico ou overlay assumindo); se a
  * tarja for suprimida, silencio.
  */
 enum Sound{NOW,ON_DISPLAY}
 static Sound sound(boolean enabled,boolean critical){
  return enabled||critical?Sound.NOW:Sound.ON_DISPLAY;
 }
 static Sound sound(Context context,boolean critical){
  return sound(enabled(context),critical);
 }
}
