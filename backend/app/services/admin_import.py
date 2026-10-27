"""Đọc CSV/XLSX có giới hạn; preview không lưu dữ liệu."""
import csv
import io
import zipfile
from xml.etree import ElementTree as ET

from pydantic import ValidationError

from app.core.errors import AppError
from app.core.text import normalize_text
from app.schemas.admin import FoodWrite

MAX_BYTES = 2 * 1024 * 1024
MAX_ROWS = 1000
NS = {"m": "http://schemas.openxmlformats.org/spreadsheetml/2006/main"}


def _xlsx(raw: bytes) -> list[dict]:
    with zipfile.ZipFile(io.BytesIO(raw)) as archive:
        members = archive.infolist()
        if len(members) > 100 or sum(m.file_size for m in members) > 10 * MAX_BYTES:
            raise ValueError("Workbook quá lớn khi giải nén")
        if any("externalLinks/" in m.filename or "vbaProject" in m.filename for m in members):
            raise ValueError("Không nhận macro hoặc liên kết ngoài")
        strings = []
        if "xl/sharedStrings.xml" in archive.namelist():
            root = ET.fromstring(archive.read("xl/sharedStrings.xml"))
            strings = ["".join(t.text or "" for t in s.findall(".//m:t", NS)) for s in root]
        root = ET.fromstring(archive.read("xl/worksheets/sheet1.xml"))
        rows = []
        for row in root.findall("m:sheetData/m:row", NS):
            values = []
            for cell in row.findall("m:c", NS):
                if cell.find("m:f", NS) is not None:
                    raise ValueError("XLSX chứa công thức; hãy dán giá trị trước khi nhập")
                ref = cell.get("r", "")
                col = 0
                for char in ref:
                    if char.isdigit():
                        break
                    if not "A" <= char <= "Z":
                        raise ValueError("Địa chỉ ô không hợp lệ")
                    col = col * 26 + ord(char) - ord("A") + 1
                if not 1 <= col <= 40:
                    raise ValueError("Tối đa 40 cột")
                while len(values) < col:
                    values.append("")
                text = cell.findtext("m:v", default="", namespaces=NS)
                if cell.get("t") == "s":
                    text = strings[int(text)]
                elif cell.get("t") == "inlineStr":
                    text = "".join(t.text or "" for t in cell.findall(".//m:t", NS))
                elif cell.get("t") == "b":
                    text = "true" if text == "1" else "false"
                values[col - 1] = text
            rows.append(values)
            if len(rows) > MAX_ROWS + 1:
                raise ValueError("Tối đa 1000 dòng")
        if not rows:
            raise ValueError("Workbook trống")
        headers = rows.pop(0)
        _headers(headers)
        if any(len(row) > len(headers) for row in rows):
            raise ValueError("Dòng thừa cột")
        return [dict(zip(headers, row + [""] * (len(headers) - len(row)))) for row in rows]


def _headers(headers):
    if not headers or len(headers) > 40 or len(set(headers)) != len(headers):
        raise ValueError("Tiêu đề trống, trùng hoặc quá 40 cột")


def read_rows(raw: bytes, filename: str) -> list[dict]:
    if len(raw) > MAX_BYTES:
        raise AppError(413, "IMPORT_TOO_LARGE", "File tối đa 2 MiB")
    try:
        if filename.lower().endswith(".xlsx"):
            rows = _xlsx(raw)
        elif filename.lower().endswith(".csv"):
            reader = csv.DictReader(io.StringIO(raw.decode("utf-8-sig"), newline=""))
            _headers(reader.fieldnames)
            rows = []
            for row in reader:
                if None in row:
                    raise ValueError("Dòng thừa cột")
                rows.append(row)
                if len(rows) > MAX_ROWS:
                    raise ValueError("Tối đa 1000 dòng")
        else:
            raise ValueError("Chỉ nhận CSV UTF-8 hoặc XLSX")
        if not 1 <= len(rows) <= MAX_ROWS:
            raise ValueError("Cần 1–1000 dòng dữ liệu")
        return rows
    except (ValueError, UnicodeError, csv.Error, zipfile.BadZipFile, ET.ParseError, KeyError, IndexError):
        raise AppError(422, "INVALID_IMPORT", "File không hợp lệ: CSV UTF-8 hoặc XLSX giá trị, tối đa 1000 dòng/40 cột")


def validate(rows: list[dict], ratio: float, absolute: float):
    results, valid = [], []
    codes, names = set(), set()
    for line, raw in enumerate(rows, 2):
        row = {k: v for k, v in raw.items() if v not in (None, "")}
        for key in ("aliases", "ingredient_tags"):
            if key in row:
                row[key] = str(row[key]).split("|")
        try:
            food = FoodWrite.model_validate(row)
            name = normalize_text(food.name_vi)
            if food.code in codes or name in names:
                raise ValueError("Trùng code hoặc tên không dấu trong file")
            codes.add(food.code)
            names.add(name)
            expected = 4 * food.protein_100g + 4 * food.carb_100g + 9 * food.fat_100g
            warnings = []
            if abs(food.kcal_100g - expected) > max(absolute, ratio * food.kcal_100g):
                warnings.append("Kcal lệch so với 4P+4C+9F; kiểm tra nguồn")
            valid.append(food.model_dump(mode="json"))
            results.append({"line": line, "code": food.code, "errors": [], "warnings": warnings})
        except ValidationError as exc:
            results.append({"line": line, "errors": [".".join(map(str, e["loc"])) + ": " + e["msg"]
                                                      for e in exc.errors()], "warnings": []})
        except ValueError as exc:
            results.append({"line": line, "errors": [str(exc)], "warnings": []})
    return results, valid


def safe_cell(value) -> str:
    text = "" if value is None else str(value)
    # Excel có thể bỏ qua khoảng trắng trước dấu công thức.
    return "'" + text if text.lstrip(" \t\r\n\ufeff").startswith(("=", "+", "-", "@")) else text


def export_csv(rows: list[dict]) -> str:
    columns = list(FoodWrite.model_fields)
    output = io.StringIO(newline="")
    writer = csv.writer(output, lineterminator="\r\n")
    writer.writerow(columns)
    for row in rows:
        writer.writerow([safe_cell("|".join(row[c]) if isinstance(row.get(c), list) else row.get(c))
                         for c in columns])
    return "\ufeff" + output.getvalue()
