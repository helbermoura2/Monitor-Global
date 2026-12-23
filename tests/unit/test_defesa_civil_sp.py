import io
import runpy
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

from shapely.geometry import box

MODULE = runpy.run_path(Path(__file__).resolve().parents[2] / "tools/update-defesa-civil-sp.py")
EPOCH = MODULE["epoch"]
NOW = EPOCH("2026-11-22T19:00:00-03:00")
CITY = box(-46.8, -24.0, -46.4, -23.4)
INSIDE = "<polygon>-23.5,-46.6 -23.6,-46.6 -23.6,-46.5 -23.5,-46.6</polygon>"
OUTSIDE = "<polygon>-23.5,-47 -23.6,-47 -23.6,-47.1 -23.5,-47</polygon>"


def entry(identifier, area=INSIDE, severity="Severe", status="Actual", kind="Alert",
          expires="2026-11-22T20:00:00-03:00", references="", area_desc="SÃO PAULO/SP",
          instruction=""):
    return f"""
      <entry><content><alert xmlns="urn:oasis:names:tc:emergency:cap:1.2">
      <identifier>{identifier}</identifier><sender>CENAD-SEDEC</sender>
      <sent>2026-11-22T18:45:00-03:00</sent><scope>Public</scope>
      <status>{status}</status><msgType>{kind}</msgType><references>{references}</references>
      <info><language>pt-BR</language><severity>{severity}</severity><expires>{expires}</expires>
      <senderName>Defesa Civil Estadual De São Paulo</senderName><headline>Mensagem de teste</headline>
      <instruction>{instruction}</instruction>
      <area><areaDesc>{area_desc}</areaDesc>{area}</area></info></alert></content></entry>
    """


def parse(*entries):
    xml = '<feed xmlns="http://www.w3.org/2005/Atom"><updated>2026-11-22T21:58:00Z</updated>' + "".join(entries) + "</feed>"
    return MODULE["parse"](io.BytesIO(xml.encode()), CITY, NOW)


class DefesaCivilCapitalTest(unittest.TestCase):
    def test_public_actual_active_severe_or_extreme_and_capital_only(self):
        updated, alerts = parse(entry("valid"), entry("valid-extreme", severity="Extreme"),
                                entry("outside", OUTSIDE), entry("generic-area", ""),
                                entry("drill", status="Exercise"), entry("moderate", severity="Moderate"),
                                entry("expired", expires="2026-11-22T19:00:00-03:00"))
        self.assertEqual(updated, EPOCH("2026-11-22T21:58:00Z"))
        self.assertEqual([alert["id"] for alert in alerts], ["valid", "valid-extreme"])
        self.assertEqual(alerts[0]["message"], "Mensagem de teste")

    def test_national_preserves_cap_levels_and_official_area_without_expanding_tv(self):
        xml = '<feed xmlns="http://www.w3.org/2005/Atom"><updated>2026-11-22T21:58:00Z</updated>' \
            + entry("sp-severe", severity="Severe") \
            + entry("other-region", area=OUTSIDE, severity="Extreme") \
            + entry("no-area", area="", area_desc="", severity="Extreme") \
            + entry("exercise", status="Exercise", severity="Extreme") \
            + entry("moderate", severity="Moderate") + "</feed>"
        updated, local, national = MODULE["parse"](io.BytesIO(xml.encode()), CITY, NOW, include_national=True)
        self.assertEqual([a["id"] for a in local], ["sp-severe"])
        self.assertEqual({a["id"]: a["severity"] for a in national},
                         {"sp-severe": "Severe", "other-region": "Extreme"})
        self.assertEqual({a["id"]: a["area"] for a in national},
                         {"sp-severe": "SÃO PAULO/SP",
                          "other-region": "Sedes na área CAP: Vargem Grande Paulista/SP"})
        self.assertEqual(updated, EPOCH("2026-11-22T21:58:00Z"))

    def test_state_area_identifies_seats_inside_official_polygon(self):
        polygon = "<polygon>-24.99,-53.48 -24.99,-53.42 -24.93,-53.42 -24.93,-53.48 -24.99,-53.48</polygon>"
        header = '<feed xmlns="http://www.w3.org/2005/Atom"><updated>2026-11-22T21:58:00Z</updated>'
        xml = header + entry("state", area=polygon, area_desc="PARANÁ/PR") \
            + entry("explicit", area=polygon, area_desc="Cascavel/PR") \
            + entry("no-location", area="", area_desc="PARANÁ/PR") + "</feed>"
        _, _, national = MODULE["parse"](io.BytesIO(xml.encode()), CITY, NOW, include_national=True)
        areas = {notice["id"]: notice["area"] for notice in national}
        self.assertEqual(areas, {"state": "Sedes na área CAP: Cascavel/PR",
                                 "explicit": "Cascavel/PR", "no-location": "PARANÁ/PR"})

    def test_state_wide_catalogue_supports_cap_circles_in_all_ufs(self):
        ufs = set("AC AL AP AM BA CE DF ES GO MA MT MS MG PA PB PR PE PI RJ RN RS RO RR SC SP SE TO".split())
        _, seats, _ = MODULE["area_catalogue"]()
        self.assertEqual(set(seats), ufs)
        for uf in sorted(ufs):
            name, lon, lat = seats[uf][0]
            with self.subTest(uf=uf):
                area = ET.fromstring(f'<area xmlns="urn:oasis:names:tc:emergency:cap:1.2">'
                                     f'<circle>{lat},{lon} 0.01</circle></area>')
                self.assertEqual(MODULE["national_area"](area, uf), f"Sedes na área CAP: {name}/{uf}")

    def test_municipalities_from_geocodes_and_instruction_published(self):
        # Lateral do L: lista completa (area corta com +N) + instruction.
        geocodes = "".join(
            f"<geocode><valueName>IBGE</valueName><value>{code}</value></geocode>"
            for code in ("3502754", "3508405", "3523909", "3550308"))
        xml = '<feed xmlns="http://www.w3.org/2005/Atom"><updated>2026-11-22T21:58:00Z</updated>' \
            + entry("geo", area=INSIDE + geocodes, severity="Extreme",
                    instruction="Evite áreas alagadas.  Abrigue-se!") \
            + entry("seats", area=OUTSIDE, severity="Extreme") + "</feed>"
        _, local, national = MODULE["parse"](io.BytesIO(xml.encode()), CITY, NOW, include_national=True)
        by_id = {a["id"]: a for a in national}
        self.assertEqual(by_id["geo"]["municipalities"],
                         ["Araçariguama", "Cabreúva", "Itu", "São Paulo"])
        self.assertEqual(by_id["geo"]["safetyInstructions"],
                         "Evite áreas alagadas. Abrigue-se!")
        # Sem geocode: sedes do poligono; sem instruction: ausencia.
        self.assertEqual(by_id["seats"]["municipalities"],
                         ["Vargem Grande Paulista"])
        self.assertEqual(by_id["seats"]["safetyInstructions"], "")
        self.assertEqual(local[0]["municipalities"],
                         by_id["geo"]["municipalities"])

    def test_national_cancellation_removes_expired_referenced_notice(self):
        xml = '<feed xmlns="http://www.w3.org/2005/Atom"><updated>2026-11-22T21:58:00Z</updated>' \
            + entry("original", severity="Extreme", area=OUTSIDE) \
            + entry("cancel", kind="Cancel",
                    references="CENAD-SEDEC,original,2026-11-22T18:45:00-03:00") \
            + "</feed>"
        _, _, national = MODULE["parse"](io.BytesIO(xml.encode()), CITY, NOW, include_national=True)
        self.assertEqual(national, [])

    def test_cancellation_retracts_predecessor_even_if_cancel_precedes_original(self):
        _, alerts = parse(entry("cancel", kind="Cancel", references="CENAD-SEDEC,original,2026-11-22T18:45:00-03:00"),
                          entry("original"))
        self.assertEqual(alerts, [])


class InmetAvisosTest(unittest.TestCase):
    """INMET severo/extremo, qualquer fenômeno e UF, entra na fila."""

    def payload(self):
        return {
            "hoje": [
                {"id_aviso": 4242, "descricao": "Onda de Calor",
                 "severidade": "Grande Perigo", "estados": "Bahia, Piauí, Tocantins",
                 "municipios": "Salvador - BA, Teresina - PI, Palmas - TO",
                 "inicio": "2026-11-22 18:00:00", "fim": "2026-11-22 22:00:00",
                 "riscos": ["Risco à saúde por exposição prolongada ao calor."],
                 "instrucoes": ["Hidrate-se e evite exposição ao sol."]},
                {"id_aviso": 4243, "descricao": "Chuvas Intensas",
                 "severidade": "Perigo", "estados": "Amazonas",
                 "municipios": "Manaus - AM",
                 "inicio": "2026-11-22 16:00:00", "fim": "2026-11-22 20:00:00",
                 "riscos": [], "instrucoes": []},
                {"id_aviso": 4247, "descricao": "Onda de Calor",
                 "severidade": "Grande Perigo", "estados": "Bahia",
                 "municipios": "Salvador - BA",
                 "inicio": "2026-11-22 08:00:00", "fim": "2026-11-22 20:00:00",
                 "riscos": [], "instrucoes": []},
                {"id_aviso": 4244, "descricao": "Onda de Calor",
                 "severidade": "Perigo Potencial", "estados": "Goiás",
                 "municipios": "Goiânia - GO",
                 "inicio": "2026-11-22 08:00:00", "fim": "2026-11-25 08:00:00",
                 "riscos": [], "instrucoes": []},
                {"id_aviso": 4245, "descricao": "Vendaval",
                 "severidade": "Grande Perigo", "estados": "Paraná",
                 "municipios": "Curitiba - PR", "encerrado": True,
                 "inicio": "2026-11-22 08:00:00", "fim": "2026-11-23 08:00:00",
                 "riscos": [], "instrucoes": []},
                {"id_aviso": 4246, "descricao": "Estiagem",
                 "severidade": "Perigo", "estados": "Ceará",
                 "municipios": "Fortaleza - CE",
                 "inicio": "2026-11-01 08:00:00", "fim": "2026-11-20 08:00:00",
                 "riscos": [], "instrucoes": []},
            ],
            "futuro": [
                {"id_aviso": 4242, "descricao": "Onda de Calor",
                 "severidade": "Grande Perigo", "estados": "Bahia, Piauí, Tocantins",
                 "municipios": "Salvador - BA",
                 "inicio": "2026-11-22 18:00:00", "fim": "2026-11-22 22:00:00",
                 "riscos": [], "instrucoes": []},
            ],
        }

    def test_heat_wave_grande_perigo_any_uf_enters_within_tv_limits(self):
        alerts = MODULE["parse_inmet"](self.payload(), NOW)
        by_id = {a["id"]: a for a in alerts}
        # Potencial, encerrado, expirado e janela >6h (4247, 12h) fora; duplicado deduplica.
        self.assertEqual(set(by_id), {"inmet-4242", "inmet-4243"})
        heat = by_id["inmet-4242"]
        self.assertEqual(heat["issuer"], "INMET")
        self.assertEqual(heat["severity"], "Extreme")
        self.assertEqual(by_id["inmet-4243"]["severity"], "Severe")
        # Janela curta de 4h dentro do teto de 6h (naive = Brasília -03:00).
        self.assertEqual(heat["sent"], EPOCH("2026-11-22T18:00:00-03:00"))
        self.assertEqual(heat["expires"], EPOCH("2026-11-22T22:00:00-03:00"))
        self.assertLessEqual(heat["sent"], NOW)
        self.assertLess(NOW, heat["expires"])
        self.assertEqual(heat["area"], "Bahia, Piauí, Tocantins")
        self.assertEqual(heat["municipalities"], ["Salvador", "Teresina", "Palmas"])
        self.assertIn("Onda de Calor", heat["message"])
        for alert in alerts:
            self.assertLessEqual(len(alert["id"]), 80)
            self.assertLessEqual(len(alert["area"]), 350)
            self.assertLessEqual(len(alert["message"]), 500)

    def test_severity_mapping(self):
        severity = MODULE["inmet_severity"]
        self.assertEqual(severity("Grande Perigo"), "Extreme")
        self.assertEqual(severity("Perigo"), "Severe")
        self.assertIsNone(severity("Perigo Potencial"))
        self.assertIsNone(severity(""))
