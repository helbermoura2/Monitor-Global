"""Guard the approved Argos Orbis TV visual identity without touching the old update package IDs."""
from pathlib import Path
import unittest
import re

ROOT=Path(__file__).resolve().parents[3]
SRC=ROOT/"android-tv/app/src/main/java/top/monitorglobal/tv"
CORE=ROOT/"android-core/src/main/java/top/monitorglobal/tv"

class ArgosOrbisIdentity(unittest.TestCase):
 def test_tv_header_uses_official_brand_and_destinations(self):
  main=(SRC/"MainActivity.java").read_text(encoding="utf-8")
  self.assertIn('display("ARGOS ORBIS"',main)
  self.assertIn('argosorbis.com.br  •  t.me/argosorbis',main)
  self.assertIn('new RadarLogoView(this)',main)
  self.assertNotIn('MONITOR GLOBAL TV',main)
  self.assertIn('setTitle("Vincular Argos Orbis à Alexa")',main)
 def test_all_lower_thirds_show_one_consistent_official_footer(self):
  for file in ("NewsBannerView.java","TvBroadcastInfoView.java"):
   path=SRC/file
   if not path.exists():path=CORE/file
   s=path.read_text(encoding="utf-8")
   self.assertIn("OledNewsChrome.brandFooter(",s)
   self.assertNotIn('"monitorglobal.top":"@monitor_global"',s)
   self.assertIn("BroadcastVisuals.radar(",s)
  oled=(CORE/"OledNewsChrome.java").read_text(encoding="utf-8")
  self.assertIn('"argosorbis.com.br":"@argosorbis"',oled)
  self.assertIn("FOOTER_FADE_MS=400L",oled)
  self.assertIn("footerOpacity(long elapsed,boolean animated)",oled)
  radar=(CORE/"BroadcastVisuals.java").read_text(encoding="utf-8")
  # Marca oficial na geometria da tarja (borda parametrizada,
  # Helber 2026-12-19); mesma arte, so a borda muda.
  self.assertIn("OledNewsChrome.brand(c,paint,elapsed,animated,g)",radar)
  self.assertIn("RadarLogoView.drawArtwork(c,logo,sweep,open,false)",(CORE/"OledNewsChrome.java").read_text(encoding="utf-8"))
  self.assertIn("BRAND_RIGHT_INSET=35f",radar)
  self.assertIn("c.rotate(sweep,64,64)",(CORE/"RadarLogoView.java").read_text(encoding="utf-8"))
 def test_launcher_brand_preserves_official_eye_and_release_compatibility(self):
  banner=(ROOT/"android-tv/app/src/main/res/drawable/tv_banner.xml").read_text(encoding="utf-8")
  self.assertIn("ARGOS / ORBIS",banner)
  self.assertNotIn("MONITOR GLOBAL",banner)
  gradle=(ROOT/"android-tv/app/build.gradle").read_text(encoding="utf-8")
  version=re.search(r"versionCode\s+(\d+)",gradle)
  self.assertIsNotNone(version)
  self.assertGreaterEqual(int(version.group(1)),10106)
  self.assertIn("applicationId 'top.monitorglobal.tv.preview'",gradle)
  self.assertIn("app_name', 'Argos Orbis TV'",gradle)
  self.assertIn("ΠΑΝΟΠΤΗΣ",(CORE/"RadarLogoView.java").read_text(encoding="utf-8"))
if __name__=="__main__":unittest.main()
