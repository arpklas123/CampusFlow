# 모노레포 아키텍처

Java 시뮬레이터와 Python 비전을 `apps/` 아래의 독립 앱으로 관리한다. 각 앱은 자체 코드·데이터·설정·도구·문서·실행 환경을 소유한다.

```text
apps/campusflow/     시간표 CSV → Java 시뮬레이션 → GUI / Export
apps/vision/         카메라 / 합성 입력 → 3D 추적 → 출입 이벤트 / SQLite
docs/                전체 목차·출처 원본·공통 결함/검증 이력
```

- [시뮬레이터 상세 구조](../apps/campusflow/docs/architecture/ARCHITECTURE.md): gui → simulation → algorithm → model, io → model. JDK 표준 라이브러리만 사용한다.
- [비전 상세 구조](../apps/vision/docs/CODE_ARCHITECTURE.md): 프레임 정렬·사람/관절·좌우 대응·삼각측량·통과 판정·로컬 원장. Python 환경으로 독립 실행한다.
- [경로 대응과 실행 위치](RELOCATION.md): 기본 데이터 경로, 실행 스크립트, 지도 도구, 로컬 가상환경/가중치 이행 범위.

루트 실행 스크립트는 Java 앱의 작업 디렉터리를 맞추는 진입점이다. 비전의 기본 경로는 자체 파일 위치에서 계산한다. 앱 내부 구현을 서로 import하거나 운영 코드가 테스트에 의존하지 않는다.

결과 연계는 파일/API/DB 계약으로 다룬다. Java는 기본 CSV 실행과 프로젝트 MySQL 기본 입력의 선택적 읽기 전용 실행을 제공한다. 지도·시나리오는 프로젝트 CSV를 사용한다. 비전의 SQLite 원장과 Java의 기본 입력 DB는 별개이며, 비전 송신기·서버 수집과 Java의 비전 결과 자동 조회는 후속 범위다. 기존 PostgreSQL CSV 적재는 별도 보조 도구로 유지한다.

루트 [자료 출처](data/SOURCES.md)와 [품질 기록](quality/DEFECTS.md)은 하나의 원본이다. 앱별 README에서 이 공통 기록으로 연결한다. 과거 경로와 수치는 아카이브 작성 시점의 기록일 수 있다.
