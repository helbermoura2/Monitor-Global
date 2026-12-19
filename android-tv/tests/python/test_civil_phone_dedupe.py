"""Cell Broadcast do celular sem repetir na TV (Argos TV 1.0.240).

Defeito: a acessibilidade relê a notificação com o chrome volátil
("Google · 8 minutos atrás Recolher ...") e UUID novo a cada minuto;
o dedupe da TV era só por UUID e o EXTREMO repetia a cada ~1 min.

Guardas: fingerprint canônico do conteúdo substantivo no core,
texto exibido limpo do chrome, hash persistido marcado só na
exibição confirmada, chave da fila pelo fingerprint e versão exata.
"""
import pathlib
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[3]
JAVA = ROOT / "android-tv/app/src/main/java/top/monitorglobal/tv"
CORE = ROOT / "android-core/src/main/java/top/monitorglobal/tv"


def source(name):
    path = JAVA / name
    if not path.exists():
        path = CORE / name
    return path.read_text(encoding="utf-8")


class CivilPhoneDedupeTest(unittest.TestCase):
    def test_core_canonical_fingerprint_without_volatile_chrome(self):
        text = source("CellBroadcastText.java")
        self.assertIn("static String clean(String message)", text)
        self.assertIn("static String canonical(String message)", text)
        self.assertIn(
            "static String fingerprint(String severity,String message)", text)
        self.assertIn('MessageDigest.getInstance("SHA-256")', text)
        # Severidade entra na identidade: severo e extremo distintos.
        self.assertIn("severity.trim().toLowerCase(Locale.ROOT)", text)
        # Chrome volátil reconhecido nas bordas.
        for chrome in ("recolher", "expandir", "dispensar", "atrás",
                       r"agora\\s+mesmo", "google"):
            self.assertIn(chrome, text)

    def test_displayed_text_clean_and_locality_uses_it(self):
        relay = source("TvCivilPhoneRelay.java")
        self.assertIn("CellBroadcastText.clean(rawText)", relay)
        view = source("TvBroadcastInfoView.java")
        self.assertIn("CellBroadcastText.clean(notice.message)", view)
        locality = source("CellBroadcastLocality.java")
        self.assertIn("CellBroadcastText.clean(message)", locality)

    def test_queue_key_is_fingerprint_not_uuid(self):
        banner = source("Banner.java")
        self.assertIn('"civil:civil_phone:fp:"', banner)
        self.assertIn(
            "CellBroadcastText.fingerprint(notice.severity,notice.message)",
            banner)

    def test_hash_persisted_only_on_confirmed_display(self):
        monitor = source("MonitorService.java")
        # Já exibido não reentra na fila.
        self.assertIn("CivilPhoneShownFingerprints.contains(", monitor)
        self.assertIn("shownFingerprints,fingerprint", monitor)
        # Marcação dentro do onDisplayed, nunca no enqueue/consulta.
        displayed = monitor.index("Runnable onDisplayed=")
        remember = monitor.index("CivilPhoneShownFingerprints.remember(")
        enqueue = monitor.index("banner.showCivilPhone(e.notice")
        self.assertLess(displayed, remember)
        self.assertLess(remember, enqueue)
        # Simulação não marca fingerprint.
        self.assertIn("if(!e.test)displayed.putString(", monitor)
        shown = source("CivilPhoneShownFingerprints.java")
        self.assertIn('PREF_KEY="civilPhoneShownFingerprintsV1"', shown)
        self.assertIn("MAX_REMEMBERED=200", shown)

    def test_regression_replay_zero_to_eight_minutes(self):
        test = (ROOT / "android-tv/app/src/test/java/top/monitorglobal/tv"
                / "CivilPhoneDedupeTest.java").read_text(encoding="utf-8")
        self.assertIn("replayZeroToEightMinutesIsOneAlert", test)
        self.assertIn("firstCaptureAlreadyOldShowsOnceAndNeverLost", test)
        self.assertIn("distinctSevereExtremeAndTextEnter", test)

    def test_version_is_1_0_240(self):
        gradle = (ROOT / "android-tv/app/build.gradle").read_text(
            encoding="utf-8")
        self.assertIn("versionCode 10240", gradle)
        self.assertIn("versionName '1.0.240'", gradle)


if __name__ == "__main__":
    unittest.main()
