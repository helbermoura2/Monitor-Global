import importlib.util,json,pathlib,tempfile,unittest,shutil,os
ROOT=pathlib.Path(__file__).resolve().parents[3]
spec=importlib.util.spec_from_file_location('distribution',ROOT/'android-tv/tools/check-distribution.py');module=importlib.util.module_from_spec(spec);spec.loader.exec_module(module)
class DistributionGuards(unittest.TestCase):
 def setUp(self):
  self.tmp=tempfile.TemporaryDirectory();self.root=pathlib.Path(self.tmp.name);self.old=module.ROOT;module.ROOT=self.root
  for name in ['android-tv/signing/identity.json','android-tv/signing/release-certificate.der','android-tv/distribution/stable.json']:
   path=self.root/name;path.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(ROOT/name,path)
  self.config=json.loads((self.root/'android-tv/distribution/stable.json').read_text());version=self.config['release']['versionName'];name=f'downloads/monitor-global-tv-{version}.apk';p=self.root/name;p.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(ROOT/name,p);self.apk=p
 def tearDown(self):module.ROOT=self.old;self.tmp.cleanup()
 def write(self):(self.root/'android-tv/distribution/stable.json').write_text(json.dumps(self.config))
 def test_argos_orbis_project_name_preserves_installed_tv_identity(self):
  settings=(ROOT/'android-tv/settings.gradle').read_text()
  gradle=(ROOT/'android-tv/app/build.gradle').read_text()
  identity=json.loads((ROOT/'android-tv/signing/identity.json').read_text())
  self.assertIn("rootProject.name = 'ArgosOrbisTV'",settings)
  self.assertIn("applicationId 'top.monitorglobal.tv.preview'",gradle)
  self.assertIn("namespace 'top.monitorglobal.tv'",gradle)
  self.assertEqual(identity['packageName'],'top.monitorglobal.tv.preview')
  self.assertEqual(self.config['packageName'],identity['packageName'])
  self.assertEqual(self.config['certificateSha256'],identity['certificateSha256'])
 def test_shared_core_is_consumed_by_both_android_apps(self):
  core=ROOT/'android-core'
  tv_settings=(ROOT/'android-tv/settings.gradle').read_text()
  mobile_settings=(ROOT/'android-mobile/settings.gradle').read_text()
  tv_build=(ROOT/'android-tv/app/build.gradle').read_text()
  mobile_build=(ROOT/'android-mobile/app/build.gradle').read_text()
  self.assertIn("namespace 'br.com.argosorbis.core'",(core/'build.gradle').read_text())
  self.assertIn("id 'com.android.library' version '8.7.3' apply false",(ROOT/'android-tv/build.gradle').read_text())
  self.assertIn("id 'com.android.library' version '8.7.3' apply false",(ROOT/'android-mobile/build.gradle').read_text())
  self.assertIn("rootProject.name = 'ArgosOrbisMobile'",mobile_settings)
  # Official logo artwork ships once, as android-core library assets.
  self.assertTrue((core/'src/main/assets/argos-official-logo-base.b64').is_file())
  self.assertTrue((core/'src/main/assets/argos-official-logo.b64').is_file())
  self.assertFalse((ROOT/'android-tv/app/src/main/assets/argos-official-logo.b64').exists())
  # Brazil state outlines ship once, as an android-core library asset.
  self.assertTrue((core/'src/main/assets/maps/br-states-broadcast.json').is_file())
  self.assertFalse((ROOT/'android-tv/app/src/main/assets/maps/br-states-broadcast.json').exists())
  self.assertNotIn("argos-official-logo",mobile_build)
  self.assertIn("project(':core').projectDir = file('../android-core')",tv_settings)
  self.assertIn("project(':core').projectDir = file('../android-core')",mobile_settings)
  self.assertIn("implementation project(':core')",tv_build)
  self.assertIn("implementation project(':core')",mobile_build)
  self.assertNotIn('preparePhoneModels',mobile_build)
  for name in ['Alert','AlertCodec','AlertPairing','MapFrame','BrDates','CountryFlag','RainForecast','WeatherForecast','WeatherBriefing','WeatherBriefingClient','DailyWeatherBrief','DefesaCivilSp','RadarLogoView','OfficialArgosLogo','BroadcastVisuals','OledNewsChrome','NewsBannerView','BannerOpening','BannerRevealLayout','TvEffectsController','BannerTimeline','GlobalM6Intro','HeadlineMotion','SeismicFooter','SeismicInsetModel','DailySeismicTotals','ArgosTarja','ArgosBannerConfig','ArgosBannerMapHost','BrazilNationalBannerView','BrazilGeoStates']:
   self.assertTrue((core/'src/main/java/top/monitorglobal/tv'/f'{name}.java').is_file(),name)
   self.assertFalse((ROOT/'android-tv/app/src/main/java/top/monitorglobal/tv'/f'{name}.java').exists(),name)
 def test_rejects_foreign_host(self):
  self.config['release']['url']='https://evil.example/fake.apk';self.write()
  with self.assertRaises(AssertionError):module.check('/no-build-tools-needed')
 def test_rejects_tampered_apk(self):
  self.apk.write_bytes(self.apk.read_bytes()+b'corruption')
  with self.assertRaises(AssertionError):module.check('/no-build-tools-needed')
 def test_rejects_other_signing_identity(self):
  self.config['certificateSha256']='0'*64;self.write()
  with self.assertRaises(AssertionError):module.check('/no-build-tools-needed')
 def test_release_workflow_is_owner_main_and_dispatch_only(self):
  text=(ROOT/'.github/workflows/android-tv-release.yml').read_text()
  for guard in ["github.repository == 'helbermoura2/Monitor-Global'","github.ref == 'refs/heads/main'","github.actor == 'helbermoura2'",'environment: android-tv-release','workflow_dispatch:','inputs.mode == \'publish\'']:
   self.assertIn(guard,text)
  self.assertNotIn('pull_request:',text);self.assertNotIn('pull_request_target:',text);self.assertIn('Remove transient signing input',text)
 def test_no_private_material_in_signing_directory(self):
  self.assertEqual({p.name for p in (ROOT/'android-tv/signing').iterdir()},{'identity.json','lineage.bin','release-certificate.der'})
if __name__=='__main__':unittest.main()
