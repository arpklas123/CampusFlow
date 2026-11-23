# CampusFlow 모노레포

캠퍼스 혼잡도를 추정하는 Java 시뮬레이터와 출입량을 측정하는 Python 비전을 독립 앱으로 관리한다.

| 프로젝트 | 역할 | 실행·문서 |
|---|---|---|
| [CampusFlow](apps/campusflow/README.md) | 시간표·합성 학생 데이터 기반 Java Swing 시뮬레이터 | JDK 21, CSV 입력, 앱 안의 데이터·생성 도구·적재 파이프라인 |
| [Vision](apps/vision/README.md) | C920 두 대의 관절 삼각측량·입퇴장 계수·문 후보 설정 | Python 별도 환경, 노캠 시험·녹화 재생·실험용 라이브 |

## 빠른 실행

Java GUI는 기존처럼 루트에서 `run.bat` 또는 `bash run.sh`로 실행한다. 이 진입점은 `apps/campusflow`로 작업 디렉터리를 맞춘다. 전체 Java 테스트는 `run-tests.bat` / `bash run-tests.sh`다. 각 앱 안에서도 해당 스크립트를 직접 실행할 수 있다.

비전은 루트에서 다음처럼 설치·검증한다. Linux는 Python 경로를 `apps/vision/.venv/bin/python`으로 바꾼다.

```powershell
python -m venv apps/vision/.venv
apps/vision/.venv/Scripts/python.exe -m pip install -r apps/vision/requirements.txt
apps/vision/.venv/Scripts/python.exe apps/vision/run.py test
apps/vision/.venv/Scripts/python.exe apps/vision/run.py simulate --all
```

가상환경·가중치·녹화·출력은 Git 제외다. 기존 로컬 자료를 옮기는 방법은 [구조 변경 안내](docs/RELOCATION.md)를 따른다. Java 실행에는 Python 설치가 필요 없고 비전 실행에는 JDK가 필요 없다. 데이터 생성용 Python 도구는 별도 선택 기능이다.

## 문서 체계와 읽는 순서

1. [공통 지침](AGENTS.md)과 [전체 아키텍처](docs/ARCHITECTURE.md)
2. 작업할 앱의 README·AGENTS.md·CLAUDE.md
3. [문서 목차](docs/README.md), [공통 자료 출처](docs/data/SOURCES.md), [결함·검증 이력](docs/quality/DEFECTS.md)

상세 모델·데이터·학교 보고서는 [CampusFlow 문서](apps/campusflow/docs/README.md), 비전 설계와 검증은 [Vision 문서](apps/vision/docs/CODE_ARCHITECTURE.md)에 있다. 과거 기록과 현재 구현 상태를 구분한다.

현재 비전의 원격 송신·DB 수신 API는 미구현이다. 사용자는 후속 DB를 MySQL 가정·미연결 상태로 지정했다. 기존 PostgreSQL용 CSV 적재 도구와 과거 접속 문서는 그 당시 범위의 기록이며 이번 구조 변경에서 DB를 전환하지 않는다. Java 앱은 CSV 입력을 유지한다.
