/** Keep only enrollment sections present in the final timetable workbook. */
import fs from "node:fs/promises";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { FileBlob, SpreadsheetFile, Workbook } from "@oai/artifact-tool";

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const data = path.join(root, "data");
const build = path.join(root, "build", "enrollment_filter");
const schedulePath = path.join(data, "26-2_최종_시간표_수정본.xlsx");
const enrollmentPath = path.join(data, "26-2_수강인원현황.xlsx");
await fs.mkdir(build, { recursive: true });

const scheduleBook = await SpreadsheetFile.importXlsx(await FileBlob.load(schedulePath));
const enrollmentBook = await SpreadsheetFile.importXlsx(await FileBlob.load(enrollmentPath));
const timetable = scheduleBook.worksheets.getItemAt(0).getUsedRange(true).values;
const sheet = enrollmentBook.worksheets.getItem("수강인원현황");
const rows = sheet.getUsedRange(true).values;
const collectionErrors = enrollmentBook.worksheets.getItem("수집오류");
const errorRows = collectionErrors.getUsedRange(true).values;
const errorHeader = errorRows[0];
const expectedScheduleHeader = ["학년", "이수", "교과목번호", "분반", "교과목명", "학점", "시간", "담당교수명", "강의실", "단과대학(학과)", "비고", "제한인원"];
const expectedEnrollmentHeader = ["교과목코드", "분반", "교과목명", "학점", "교수명", "제한인원", "완료", "계", "조회개설학과"];
if (JSON.stringify(timetable[0]) !== JSON.stringify(expectedScheduleHeader)
    || JSON.stringify(rows[0]) !== JSON.stringify(expectedEnrollmentHeader)
    || JSON.stringify(errorHeader) !== JSON.stringify(["개설학과", "교과목코드", "오류"])) {
  throw new Error("입력 엑셀의 시트·열 구조가 예상과 다릅니다.");
}
const key = (code, section) => `${String(code ?? "").trim().padStart(6, "0")}/${String(section ?? "").trim().padStart(2, "0")}`;
const scheduleKeys = new Set(timetable.slice(1).map(row => key(row[2], row[3])));
if (scheduleKeys.size !== timetable.length - 1) throw new Error("최종 시간표에 중복 분반이 있습니다.");
const kept = rows.slice(1).filter(row => scheduleKeys.has(key(row[0], row[1])));
const removed = rows.slice(1).filter(row => !scheduleKeys.has(key(row[0], row[1])));
const keptKeys = new Set(kept.map(row => key(row[0], row[1])));
if (keptKeys.size !== kept.length || keptKeys.size !== scheduleKeys.size) {
  throw new Error("최종 시간표와 수강인원현황의 분반이 일대일로 대응하지 않습니다.");
}
const total = values => values.reduce((sum, row) => sum + Number(row[6] || 0), 0);
console.log(JSON.stringify({
  finalScheduleSections: scheduleKeys.size, before: rows.length - 1,
  kept: kept.length, removed: removed.length,
  completedBefore: total(rows.slice(1)), completedKept: total(kept),
  completedRemoved: total(removed),
}));

const before = await enrollmentBook.render({ sheetName: "수강인원현황", range: "A1:I8", scale: 1.3, format: "png" });
await fs.writeFile(path.join(build, "before.png"), new Uint8Array(await before.arrayBuffer()));
// The source has no formulas, tables, filters, or custom cell styles. Rebuild
// the same two plain sheets so removed records do not remain as blank rows.
const outputBook = Workbook.create();
const outputSheet = outputBook.worksheets.add("수강인원현황");
outputSheet.getRangeByIndexes(0, 0, kept.length + 1, 9).values = [rows[0], ...kept];
const outputErrors = outputBook.worksheets.add("수집오류");
outputErrors.getRangeByIndexes(0, 0, errorRows.length, 3).values = errorRows;
outputBook.recalculate();
const after = await outputBook.render({ sheetName: "수강인원현황", range: "A1:I8", scale: 1.3, format: "png" });
await fs.writeFile(path.join(build, "after.png"), new Uint8Array(await after.arrayBuffer()));
const checked = await outputBook.inspect({ kind: "table", sheetId: "수강인원현황", range: "A1:I5", include: "values,formulas", tableMaxRows: 5, tableMaxCols: 9, maxChars: 1300 });
console.log(checked.ndjson);
const exported = await SpreadsheetFile.exportXlsx(outputBook);
const temporaryPath = path.join(build, "enrollment_filtered.xlsx");
await exported.save(temporaryPath);
await fs.copyFile(temporaryPath, enrollmentPath);
await fs.rm(`${temporaryPath}.inspect.ndjson`, { force: true });
console.log("data/26-2_수강인원현황.xlsx saved");
process.exitCode = 0;
