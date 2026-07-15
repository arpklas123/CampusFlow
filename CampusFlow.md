# CampusFlow

Java 기반 시간표 기반 캠퍼스 혼잡도 시뮬레이션 시스템입니다.

## 포함 기능

- CSV 파일 기반 데이터 입력
- 캠퍼스 건물/경로 그래프 구성
- 학생 시간표 기반 이동 시뮬레이션
- Dijkstra 최단 경로 탐색
- LOW / MEDIUM / HIGH 혼잡도 분석
- 병목 구간 탐지
- Java Swing GUI 시각화
- 시뮬레이션 결과 CSV 저장

## 실행 방법

터미널에서 프로젝트 폴더로 이동한 뒤 아래 명령어를 실행합니다.

```bash
javac -encoding UTF-8 -d out $(find src -name "*.java")
java -cp out campusflow.Main
```

Windows PowerShell에서는 아래 명령어를 사용할 수 있습니다.

```powershell
Get-ChildItem -Recurse src -Filter *.java | ForEach-Object { $_.FullName } > sources.txt
javac -encoding UTF-8 -d out @sources.txt
java -cp out campusflow.Main
```

## 데이터 파일

- `data/buildings.csv`: 건물명, 수용 인원, 화면 좌표
- `data/paths.csv`: 건물 간 경로, 거리, 수용 인원
- `data/students.csv`: 학생 정보, 시작 위치, 이동 속도
- `data/timetable.csv`: 학생별 시간표

## 결과 저장

GUI의 `결과 저장` 버튼을 누르면 `reports/result_HH-mm.csv` 파일이 생성됩니다.
