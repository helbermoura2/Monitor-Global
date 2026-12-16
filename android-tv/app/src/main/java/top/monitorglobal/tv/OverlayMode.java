package top.monitorglobal.tv;

import android.content.Context;

/**
 * Fase 2 Argos no Mosaico: tarjas do overlay do Argos TV ligadas/desligadas
 * (botao no Argos do celular, escopo 'overlay' do relay, ou switch local).
 * Desligado = "so dentro do Mosaico": evento redirecionado exibe no Mosaico
 * sem overlay; sem confirmacao do Mosaico, so o critico de verdade
 * (tsunami warning/threat, Defesa Civil EXTREMO, Breaking News M6+) ainda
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
}
