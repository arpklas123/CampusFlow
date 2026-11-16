# apps 구조 재배치 안내

관련: [이슈 #88](https://github.com/arpklas123/CampusFlow/issues/88). 기준 데이터/동작은 develop `2e4eabd`이며 경로·문서·실행 진입점을 정리한다. 모델·임계값·입력 CSV의 의미와 내용을 바꾸지 않는다.

## 경로 대응

| 이전 | 현재 | 소유/주의 |
|---|---|---|
| `src/` | `apps/campusflow/src/` | Java 패키지/알고리즘 유지 |
| `data/` | `apps/campusflow/data/` | 원천·수기·생성 CSV·엑셀 내용 유지 |
| `tools/` | `apps/campusflow/tools/` | 파일 위치에서 계산하는 앱 루트 유지 |
| `MapApi/` | `apps/campusflow/tools/mapapi/` | 데이터/캐시는 Java 앱, `.env`는 저장소 루트 |
| `pipeline/` | `apps/campusflow/pipeline/` | 앱 루트에서 실행, PostgreSQL 적재 기능 유지 |
| `requirements-simulation.txt` | `apps/campusflow/requirements-simulation.txt` | 데이터 생성 선택 의존성 |
| `vision/` | `apps/vision/` | Python 독립 앱, 기본 경로는 파일 위치 기준 |
| 기존 루트 README/Java 도메인 지침 | `apps/campusflow/README.md`, `AGENTS.md`, `CLAUDE.md` | 루트에는 두 앱의 공통 안내를 제공 |
| Java 모델/데이터/조사/보고서/아카이브 문서 | `apps/campusflow/docs/` | 기존 내부 계층과 과거 기록 보존 |
| `docs/data/SOURCES.md` | 같은 위치 유지 | 두 앱이 함께 쓰는 출처 원본 |
| `docs/quality/DEFECTS.md` | 같은 위치 유지 | 공통 결함/검증 이력 |
| 루트 run/run-tests 스크립트 | 루트 진입점 + Java 앱 안의 실제 스크립트 | 기존 명령 유지, 컴파일 오류 종료 상태 전달 |

## 실행 위치

루트 `run-tests.bat` 또는 `bash run-tests.sh`는 Java 앱으로 진입한다. 직접 Java 명령은 앱 루트에서 실행한다.

```powershell
Set-Location apps/campusflow
javac -encoding UTF-8 -d out @(Get-ChildItem -Recurse src -Filter *.java | ForEach-Object { $_.FullName })
java -cp out campusflow.test.TestRunner
java -cp out campusflow.Verify
java -cp out campusflow.Export
python tools/build_mockup.py
```

Java 기본 `data/generated`와 모든 시나리오 CSV, Export의 `build/simdata.json`, 생성 화면의 `docs/mockup.html`은 이 앱 기준이다. `tools/extract.py`의 기본 입출력도 앱 안에서 계산된다. 이번 재배치에서 원천 CSV나 엑셀을 재생성하지 않는다.

비전은 저장소 루트에서 `python apps/vision/run.py ...` 또는 앱 안에서 `python run.py ...`로 실행한다. 상대 입력/출력 인자를 직접 지정할 때는 호출한 작업 디렉터리 기준이다. 인자를 생략한 기본 모델·출력은 앱 기준이다.

## 기존 로컬 파일과 환경

Git은 기존 개발자의 `.venv`, 새 가중치, 녹화, output/local/samples를 이동하지 않는다. 기존 위치의 자료는 그대로 보존하고 새 위치에 필요한 것만 선택적으로 준비한다. 이전 `vision/`의 로컬 자료도 계속 Git 제외하여 이행 중 실수로 커밋하지 않게 한다.

- 가상환경은 `apps/vision/.venv`에 새로 만들고 requirements를 재설치한다. 경로를 기억하는 기존 venv를 그대로 옮기는 방식에 의존하지 않는다.
- 공식 모델은 새 위치에서 다운로드/검증하거나 기존 파일을 사용자가 선택적으로 복사한 뒤 고정 해시를 검사한다.
- 기존 녹화와 결과는 원본을 보존한다. 절대 경로가 든 manifest/실행 메모는 실제 위치를 확인하고 기록한다. 과거 로그의 `vision/output/...`는 당시 위치다.
- 루트 `.env`의 비밀값은 출력/복사/커밋하지 않는다. 지도 도구만 파일 위치로 저장소 루트 `.env`를 찾도록 경로를 갱신했다.

## 검증 범위

파일 이동 전후 Java Export 전체 JSON과 데이터/바이너리 원본의 동일성을 확인한다. Java 전체 테스트·Verify, 비전 전체 회귀·합성 장면, CSV 파이프라인과 데이터 도구 경로를 검사한다. 외부 DB·지도 API·C920/Pi 실물은 이 작업에서 연결/시험하지 않는다. 결과는 공통 결함 이력에 남긴다.

Java 앱은 Python 없이, 비전은 JDK 없이 자체 실행할 수 있는 구조를 유지한다. 공통 빌드 시스템이나 서비스 빈 폴더, DB 수신 구현을 추가하지 않았다.
