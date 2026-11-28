"""无网络、无真实凭据的解析与脱敏回归测试。"""
import importlib.util
import json
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parent.parent
spec = importlib.util.spec_from_file_location("sportsyun", ROOT / "scripts" / "sportsyun.py")
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)


class ParserTests(unittest.TestCase):
    def read(self, name):
        return (ROOT / "fixtures" / f"{name}.html").read_text(encoding="utf-8")

    def test_current_by_metric_name(self):
        result = module.parse_current(self.read("current"))
        items = {item["name"]: item for item in result["items"]}
        self.assertEqual(result["total"], {"bonus": "0", "deduction": None, "total_score": "71.4", "grade": "及格"})
        self.assertEqual(len(items), 10)
        self.assertEqual(items["1000米跑"]["raw_score"], "4.03")
        self.assertEqual(items["1000米跑"]["score"], "14.0")
        self.assertEqual(items["左眼视力"]["score"], "---")

    def test_history_and_prescription(self):
        history = module.parse_history(self.read("history"))
        self.assertEqual(len(history["records"]), 1)
        self.assertEqual(history["records"][0]["total_score"], "67.9")
        prescription = module.parse_prescription(self.read("prescription"))
        self.assertEqual(prescription["metrics"]["得分"][1], {"name": "肺活量", "value": "11.4"})
        self.assertEqual(len(prescription["assessment"]), 1)

    def test_scoring_tables(self):
        tables = module.parse_standards(self.read("standards"))["tables"]
        self.assertEqual(len(tables["male"]["entries"]), 20)
        self.assertEqual(len(tables["female"]["entries"]), 20)
        self.assertEqual(tables["male"]["weights"]["肺活量"], "15")
        self.assertEqual(tables["male"]["weights"]["体重指重（BMI）"], "15")
        self.assertEqual(tables["male"]["entries"][0]["score"], "100")
        self.assertEqual(tables["male"]["entries"][0]["requirements"]["肺活量 （12年级）"], "5040")
        self.assertEqual(tables["male"]["entries"][-1]["score"], "10")
        self.assertEqual(tables["male"]["entries"][0]["requirements"]["千米跑 （12年级）"], "3.17")
        self.assertEqual(tables["male"]["entries"][0]["requirements"]["引体向上 （34年级）"], "20")
        self.assertEqual(tables["bmi"]["groups"][0]["ranges"]["正常"], "17.9-23.9")
        self.assertEqual(tables["bonus"]["entries"][0]["requirements"]["1000米跑"], "-35”")

    def test_export_keeps_metric_names(self):
        result = module.anonymize(json.loads((ROOT / "data" / "latest.json").read_text(encoding="utf-8")))
        self.assertEqual(result["current"]["items"][0]["name"], "身高测量")
        self.assertIsNone(result["history"]["records"][0]["student_id"])
        self.assertIsNone(result["history"]["records"][0]["name"])
        self.assertIsNone(result["history"]["records"][0]["gender"])
        self.assertIsNotNone(result["current"]["total"]["total_score"])

    def test_default_export_is_masked(self):
        data = json.loads((ROOT / "data" / "latest.json").read_text(encoding="utf-8"))
        self.assertIsNotNone(data["current"]["items"][0]["name"])
        self.assertIsNone(data["history"]["records"][0]["student_id"])
        self.assertIsNone(data["history"]["records"][0]["name"])
        self.assertIsNone(data["history"]["records"][0]["gender"])


if __name__ == "__main__":
    unittest.main()
