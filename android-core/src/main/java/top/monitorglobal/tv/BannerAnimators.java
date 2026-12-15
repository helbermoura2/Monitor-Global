package top.monitorglobal.tv;

import android.animation.ValueAnimator;
import android.os.Build;

/** ValueAnimator.areAnimatorsEnabled() exists only from API 26. The core
 * minSdk is 24 (Mosaico TV), so older devices assume animators enabled,
 * which matches the platform default before that setting was exposed. */
final class BannerAnimators {
 private BannerAnimators(){}
 static boolean enabled(){
  return Build.VERSION.SDK_INT<26||ValueAnimator.areAnimatorsEnabled();
 }
}
