# CampusFlow 파이프라인

아래의 프로젝트 루트는 `apps/campusflow`다. 파이프라인 소스는 `pipeline/`에 있지만 기본 입력 `data/generated`를 함께 쓰므로 Java 앱 루트에서 컴파일·검증한다. 기존 PostgreSQL 적재 기능을 유지하는 재배치이며 MySQL 전환이나 비전 수신 기능 추가는 포함하지 않는다.

기존 CampusFlow Git 저장소 안의 **Java 데이터 파이프라인**이다. JDK 21 표준 라이브러리만 사용하며 Maven·Gradle·Python 패키지는 필요 없다. CSV 검증과 PostgreSQL 전체 교체 적재는 `pipeline/src/campusflow/pipeline/`에 있고, 시뮬레이터 코드는 `src/`에 따로 있다.

프로젝트 루트의 PowerShell에서 컴파일·검증한다.

```powershell
javac -encoding UTF-8 -d out @(Get-ChildItem -Recurse pipeline/src,pipeline/test -Filter *.java | ForEach-Object { $_.FullName })
java -cp out campusflow.pipeline.CsvIngestTest
java -cp out campusflow.pipeline.CsvIngest --check
```

기본 입력은 `data/generated/` CSV 6종이다. 다른 입력은 `--data 폴더`로 지정한다. CSV 파서는 UTF-8 BOM, 인용된 쉼표·따옴표·줄바꿈을 처리하고 파일명·행 번호를 오류에 표시한다. DB 연결 전에 헤더, 숫자와 시각, 중복, 참조, 강의실 수, 수업 겹침을 검증한다.

PostgreSQL이 준비되면 libpq 환경 변수(`PGHOST`, `PGPORT`, `PGDATABASE`, `PGUSER`, `PGPASSWORD`)로 접속 대상을 지정하고 적재한다. 이 PC의 `psql` 경로 예시는 다음과 같다.

```powershell
java -cp out campusflow.pipeline.CsvIngest --psql 'C:\Program Files\PostgreSQL\17\bin\psql.exe'
```

스키마는 `pipeline/csv_ingest/schema_postgres.sql`이다. 여섯 테이블의 기존 행을 한 트랜잭션에서 교체한다. `links.csv`와 `timetable.csv`에는 원천 ID가 없어 CSV 행 번호를 키로 사용하며, 행 순서가 바뀌면 키도 바뀐다.

2026-10-11 별도 로컬 PostgreSQL 17 테스트 DB에서 첫 적재, 재적재, 시간표 삽입 실패 시
전체 롤백을 확인했다. 현재 2026-2 최종 시간표에서 `--check`가 확인한 행 수는
장소 78, 경로 노드 115, 강의실 295, 간선 127, 학생 8,826, 시간표 52,007이다.
이 새 데이터의 PostgreSQL 적재는 별도로 확인해야 한다. `.env` 파일은 자동으로 읽지 않는다.

PR #59의 JUNCTION·ENTRANCE 노드를 검증·적재 대상으로 허용한다. 기존 DB의 장소 종류 제약도 적재 트랜잭션 안에서 갱신한다. 이번 확인은 CSV 검증과 SQL 생성까지이며 실제 DB 적재는 실행하지 않았다.
