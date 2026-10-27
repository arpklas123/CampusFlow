/** Build the CampusFlow workbook from the verified 8,826-student CSV source. */
import fs from "node:fs/promises";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { Workbook, SpreadsheetFile } from "@oai/artifact-tool";

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const input = path.join(root, "build", "synthetic_workbook");
const specs = [
  ["요약", "summary.csv"],
  ["학생", "students.csv"],
  ["수강배정", "assignments.csv"],
];

let workbook;
for (const [sheetName, fileName] of specs) {
  const csv = await fs.readFile(path.join(input, fileName), "utf8");
  if (!workbook) workbook = await Workbook.fromCSV(csv, { sheetName });
  else await workbook.fromCSV(csv, { sheetName });
}

for (const [sheetName] of specs) {
  const sheet = workbook.worksheets.getItem(sheetName);
  const used = sheet.getUsedRange(true);
  const header = used.getRow(0);
  header.format = {
    fill: "#1F4E78",
    font: { name: "Arial", bold: true, color: "#FFFFFF", size: 10 },
    verticalAlignment: "center",
  };
  header.format.rowHeight = 27;
  sheet.showGridLines = false;
  if (sheetName !== "요약") sheet.freezePanes.freezeRows(1);
}

const summary = workbook.worksheets.getItem("요약");
const summaryRows = summary.getUsedRange(true).rowCount;
summary.getRange(`A1:A${summaryRows}`).format.columnWidth = 38;
summary.getRange(`B1:B${summaryRows}`).format.columnWidth = 18;
const summaryValues = summary.getRange(`B2:B${summaryRows}`).values.map(([value]) => [Number(value)]);
summary.getRange(`B2:B${summaryRows}`).values = summaryValues;
summary.getRange(`B2:B${summaryRows}`).setNumberFormat("#,##0");

const students = workbook.worksheets.getItem("학생");
const studentRows = students.getUsedRange(true).rowCount;
students.getRange(`A1:A${studentRows}`).format.columnWidth = 19;
students.getRange(`B1:B${studentRows}`).format.columnWidth = 29;
students.getRange(`E1:E${studentRows}`).format.columnWidth = 38;
students.getRange(`H1:M${studentRows}`).format.columnWidth = 18;
for (const column of ["C", "F", "G", "M"]) {
  const address = `${column}2:${column}${studentRows}`;
  const values = students.getRange(address).values.map(([value]) => [Number(value)]);
  students.getRange(address).values = values;
}
students.getRange(`M2:M${studentRows}`).setNumberFormat("0.00");

const assignments = workbook.worksheets.getItem("수강배정");
const assignmentRows = assignments.getUsedRange(true).rowCount;
assignments.getRange(`A1:A${assignmentRows}`).format.columnWidth = 19;
assignments.getRange(`B1:B${assignmentRows}`).format.columnWidth = 29;
assignments.getRange(`E1:E${assignmentRows}`).format.columnWidth = 38;
assignments.getRange(`H1:H${assignmentRows}`).format.columnWidth = 36;
assignments.getRange(`K1:L${assignmentRows}`).format.columnWidth = 27;

workbook.recalculate();
for (const [sheetName, range] of [["요약", `A1:B${summaryRows}`], ["학생", "A1:M6"], ["수강배정", "A1:N6"]]) {
  const checked = await workbook.inspect({
    kind: "table", sheetId: sheetName, range, include: "values,formulas",
    tableMaxRows: 15, tableMaxCols: 14, maxChars: 2400,
  });
  console.log(checked.ndjson);
}
const errors = await workbook.inspect({
  kind: "match", searchTerm: "#REF!|#DIV/0!|#VALUE!|#NAME\\?|#N/A",
  options: { useRegex: true, maxResults: 20 }, summary: "formula errors",
});
console.log(errors.ndjson);
const result = await SpreadsheetFile.exportXlsx(workbook);
const output = path.join(root, "data", "synthetic_student_timetables.xlsx");
await result.save(output);
await fs.rm(`${output}.inspect.ndjson`, { force: true });
console.log("data/synthetic_student_timetables.xlsx saved");
