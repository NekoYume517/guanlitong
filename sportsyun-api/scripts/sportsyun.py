"""学生体测系统的纯 HTTP 客户端及表格到 JSON 转换。"""
from __future__ import annotations

from http.cookiejar import CookieJar
import re
from urllib.parse import quote, urlencode, urljoin
from urllib.request import HTTPCookieProcessor, Request, build_opener
from bs4 import BeautifulSoup

BASE_URL = "http://sdgl.sportsyun.cn/"
ENDPOINTS = {"current": "student/queryHealthInfo.jsp", "history": "student/Historyhealth.jsp", "prescription": "sportPrescriptionServlet", "standards": "SportWeb/essential_info/health_standard/exerPFB.jsp"}


def table_rows(html):
    """lxml 修复旧 JSP 的未闭合标签；只读每行的直接子单元格。"""
    soup = BeautifulSoup(html, "lxml")
    return [[re.sub(r"\s+", " ", cell.get_text(" ", strip=True)).strip() for cell in tr.find_all(["td", "th"], recursive=False)] for tr in soup.find_all("tr")]


def find_row(table, prefix):
    return next((row for row in table if row[:len(prefix)] == prefix), None)


def parse_current(html):
    table = table_rows(html)
    header = find_row(table, ["项目名称", "测试成绩", "分数", "结论"])
    if header is None:
        raise ValueError("当前体测页面缺少预期表头")
    items, total = [], {}
    for row in table[table.index(header) + 1:]:
        if len(row) < 4 or row[0] == "项目名称":
            continue
        if row[0] == "身高测量" and len(row) >= 8:
            total = dict(zip(("bonus", "deduction", "total_score", "grade"), (v or None for v in row[4:8])))
        items.append({"name": row[0], "raw_score": row[1] or None, "score": row[2] or None, "level": row[3] or None})
    return {"source": ENDPOINTS["current"], "total": total, "items": items}


def parse_history(html):
    table = table_rows(html)
    header = find_row(table, ["序号", "学号", "姓名"])
    if header is None:
        raise ValueError("历年体测页面缺少预期表头")
    keys = ("index", "student_id", "name", "gender", "academic_year", "total_score", "grade")
    return {"source": ENDPOINTS["history"], "records": [dict(zip(keys, row[:7])) for row in table[table.index(header) + 1:] if len(row) >= 7 and row[0].isdigit()]}


def parse_prescription(html):
    table = table_rows(html)
    header = find_row(table, ["评价指标", "身高/体重"])
    if header is None:
        raise ValueError("运动处方页面缺少预期表头")
    metrics = {}
    for row in table[table.index(header) + 1:]:
        if row and row[0] in ("测试成绩", "得分", "评价等级"):
            metrics[row[0]] = [{"name": n, "value": v} for n, v in zip(header[1:], row[1:])]
    return {"source": ENDPOINTS["prescription"], "metrics": metrics, "assessment": [row[0] for row in table if len(row) == 1 and "锻炼" in row[0]]}


def parse_standards(html):
    table = table_rows(html)
    titles = {"表一：学生体质测试评分标准（大学男生）": "male", "表二：学生体质测试评分标准（大学女生）": "female", "表三：体重指数(BMI)单项评分表": "bmi", "表四：学生体质测试加分项目评分表": "bonus"}
    result = {"source": ENDPOINTS["standards"], "tables": {}}
    for title, key in titles.items():
        title_row = find_row(table, [title])
        if title_row is None:
            raise ValueError(f"评分标准缺少 {title}")
        start = table.index(title_row)
        end = next((i for i in range(start + 1, len(table)) if table[i] and table[i][0] in titles), len(table))
        section = table[start + 1:end]
        if key in ("male", "female"):
            header = find_row(section, ["分值\\项目", "肺活量 （12年级）", "肺活量 （34年级）"])
            if header is None:
                raise ValueError(f"{title} 缺少预期表头")
            header = [v for v in header if v]
            score_header, metrics = header[0], header[1:]
            entries, level = [], None
            for row in section[section.index(header) + 1:]:
                if row[0].startswith("各项指标"):
                    break
                if not re.fullmatch(r"\d+", row[0]):
                    level = re.sub(r"\s+", "", row.pop(0))
                if len(row) != len(header) or not row[0].isdigit():
                    raise ValueError(f"{title} 数据行错位：{row}")
                entries.append({"level": level, "score": row[0], "requirements": dict(zip(metrics, row[1:]))})
            text = next((v for row in section for v in row if v.startswith("各项指标的权重比例")), "")
            weights = dict(re.findall(r"([^：\s]+)：(\d+)%", text.split("：", 1)[1])) if text else {}
            result["tables"][key] = {"metrics": metrics, "entries": entries, "weights": weights}
        elif key == "bmi":
            categories = find_row(section, ["对象", "低体重", "正常", "超重", "肥胖"])
            if categories is None:
                raise ValueError("BMI 表缺少预期表头")
            points = section[section.index(categories) + 1]
            result["tables"][key] = {"categories": [{"category": c, "score": p} for c, p in zip(categories[1:], points[1:])], "groups": [{"group": r[0], "ranges": dict(zip(categories[1:], r[1:]))} for r in section if r[0] in ("大学男生", "大学女生")], "formula": "体重（kg）÷身高^2（m）"}
        else:
            result["tables"][key] = {"entries": [{"score": r[0], "requirements": dict(zip(("引体向上", "仰卧起坐", "1000米跑", "800米跑"), r[1:]))} for r in section if len(r) == 5 and r[0].isdigit()]}
    return result


class SportsyunClient:
    def __init__(self, base_url=BASE_URL, timeout=25):
        self.base_url = base_url.rstrip("/") + "/"
        self.timeout = timeout
        self.jar = CookieJar()
        self.http = build_opener(HTTPCookieProcessor(self.jar))

    def request(self, path, data=None):
        url = quote(urljoin(self.base_url, path), safe=":/?&=+%")
        body = urlencode(data).encode("ascii") if data is not None else None
        with self.http.open(Request(url, data=body, headers={"Referer": self.base_url}), timeout=self.timeout) as response:
            raw = response.read(2 * 1024 * 1024 + 1)
        if len(raw) > 2 * 1024 * 1024:
            raise ValueError("响应超过 2 MiB")
        try:
            return raw.decode("utf-8-sig")
        except UnicodeDecodeError:
            return raw.decode("gb18030")

    def login(self, username, password):
        index = self.request("index.jsp")
        match = re.search(r'name="loginflag"\s+value="([^"]*)"', index)
        if not match or match.group(1) != "0":
            raise NotImplementedError("站点启用了 RSA 登录分支，需按当前页面实现加密")
        response = self.request("servlet/adminservlet", {"operType": "911", "loginflag": "0", "loginType": "0", "userName": username, "passwd": password})
        if not re.search(r"<frame[^>]+student/common/head\.jsp", response, re.I):
            raise RuntimeError("登录未返回学生框架，请检查账号或登录分支")

    def get(self, name):
        parsers = {"current": parse_current, "history": parse_history, "prescription": parse_prescription, "standards": parse_standards}
        if name not in parsers:
            raise ValueError(f"未知数据类型：{name}")
        return parsers[name](self.request(ENDPOINTS[name]))


def anonymize(value):
    if isinstance(value, dict):
        return {k: None if k in ("student_id", "gender", "class_id", "identity_number") or (k == "name" and "student_id" in value) else anonymize(v) for k, v in value.items()}
    if isinstance(value, list):
        return [anonymize(v) for v in value]
    return value
