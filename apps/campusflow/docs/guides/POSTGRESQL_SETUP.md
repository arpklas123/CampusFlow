# CampusFlow 공용 DB 관리자용 구축·운영 가이드

Windows · PostgreSQL 18 · Tailscale · DBeaver 기준
작성일: 2026-11-03 · 관련 이슈: [#65](https://github.com/arpklas123/CampusFlow/issues/65)

대상: DB 서버 관리자. 팀원에게는 [팀원용 접속·정보 제출 안내](POSTGRESQL_TEAM_GUIDE.md)를 전달한다.

## 1. 목적과 현재 상태

학교 네트워크에 연결된 Windows PC에서 PostgreSQL을 운영하고, 개인 PC와 팀원 PC는 Tailscale을 통해 DBeaver로 접속한다.

```text
개인 PC / 팀원 PC                  서버 PC
DBeaver + Tailscale  ──────────>  Tailscale + PostgreSQL 18
                                 CampusFlow CSV 적재 도구 + JDK 21
```

2026-11-03 개인 PC의 DBeaver에서 `campusflow_team1` 계정으로 `campusflow` DB에 접속하고, 6개 테이블의 실제 건수를 조회했다. 다른 팀원 접속, 쓰기 권한 제한, 재부팅 후 접속은 아직 검증하지 않았다.

서버 Tailscale IPv4는 `100.85.85.95`, PostgreSQL 포트는 `5432`다. `<개인_PC_Tailscale_IP>`와 `<프로젝트_경로>`는 실제 환경에 맞춰 바꾼다. 실제 접속 주소는 팀 내부에서 공유하고, 비밀번호와 초대 링크는 저장소에 기록하지 않는다.

## 2. PC별 역할과 준비물

| 구분 | 서버 PC | 개인 PC / 팀원 PC |
|---|---|---|
| 필수 프로그램 | PostgreSQL 18, Tailscale, JDK 21 이상 | Tailscale, DBeaver |
| DBeaver | 관리자 작업에 사용 가능 | 서버 DB 접속·조회 |
| 프로젝트 파일 | 운영에 적용할 동일 커밋의 적재 도구와 CSV 필요 | DB 조회만 하면 필요 없음 |
| 데이터 적재 | 서버에서 실행 | 따로 적재하지 않음 |
| DB 주소 | 로컬 적재 시 `127.0.0.1` | 서버의 Tailscale IP |

학교 네트워크의 Tailscale 사용 허용 여부를 먼저 확인한다. PostgreSQL 설치 과정의 Stack Builder는 이 구성에 필요하지 않다.

### 서버 JDK 확인

서버 PowerShell에서 확인한다.

```powershell
java -version
javac -version
```

이번 환경에서는 Temurin JDK 21.0.13을 사용했다. Java 8만 실행되거나 `javac`를 찾지 못하면 JDK 21을 설치한다.

```powershell
winget install --id EclipseAdoptium.Temurin.21.JDK --exact
```

설치 후 PowerShell을 완전히 닫고 새로 열어 두 명령을 다시 확인한다. 계속 Java 8이 실행되면 다음으로 경로를 확인하고 JDK 21의 `bin`이 우선하도록 PATH를 정리한다.

```powershell
where.exe java
where.exe javac
```

## 3. Tailscale 연결

관리자가 사용하는 서버와 개인 PC는 같은 관리자 계정으로 로그인할 수 있다. 다른 팀원은 각자 계정으로 같은 네트워크(tailnet)에 초대한다. Tailscale 계정과 PostgreSQL 계정은 별개다.

각 PC에서 Tailscale 앱에 로그인하고, 초대받은 팀원은 서버가 등록된 네트워크를 선택한다. 기기 승인 기능을 사용하는 경우 관리자 승인을 완료한다.

각 PC의 PowerShell에서 자신의 IP와 기기 목록을 확인한다.

```powershell
tailscale ip -4
tailscale status
```

개인 PC에서 서버까지 확인한다.

```powershell
tailscale ping 100.85.85.95
Test-NetConnection 100.85.85.95 -Port 5432
```

TCP 검사는 PostgreSQL과 방화벽 설정을 마친 뒤 `TcpTestSucceeded : True`가 나오는지 확인한다.

## 4. 서버에 DB와 계정 생성

이미 생성한 계정과 DB는 다시 만들지 않는다.

서버 DBeaver에서 `Host=localhost`, `Database=postgres`, `Username=postgres`로 연결한다. 설치할 때 정한 관리자 비밀번호를 사용한다.

자동 커밋을 켜고 아래 문장을 하나씩 실행한다. `CREATE DATABASE`는 트랜잭션 블록 안에서 실행할 수 없다. 비밀번호 예시는 실제로 정한 서로 다른 값으로 바꾼다.

```sql
CREATE ROLE campusflow_loader LOGIN PASSWORD '<적재용_비밀번호>';
```

```sql
CREATE ROLE campusflow_team1 LOGIN PASSWORD '<조회용_비밀번호>';
```

```sql
CREATE DATABASE campusflow OWNER campusflow_loader;
```

| 계정 | 용도 |
|---|---|
| postgres | DB 관리·권한 부여 |
| campusflow_loader | 테이블 생성·CSV 적재 |
| campusflow_team1 | 개인 PC에서 데이터 조회 |

`postgres`와 적재 계정은 팀원 조회용으로 공유하지 않는다.

## 5. 서버의 PostgreSQL·방화벽 설정

서버 관리자 연결에서 설정 파일 위치를 확인하고 수정 전 복사본을 보관한다.

```sql
SHOW config_file;
SHOW hba_file;
```

이번 설치 기준 파일 위치는 `C:\Program Files\PostgreSQL\18\data\`다. 실제 위치는 위 조회 결과를 우선한다. 관리자 권한 편집기로 수정한다.

`postgresql.conf`의 수신 주소에는 서버 주소를 넣는다.

```conf
listen_addresses = 'localhost,100.85.85.95'
```

`pg_hba.conf`에는 조회 계정과 접속할 PC의 IP를 지정한다.

```conf
host    campusflow    campusflow_team1    <개인_PC_Tailscale_IP>/32    scram-sha-256
```

기존 규칙을 무조건 덮어쓰지 않는다. 먼저 일치하는 규칙이 적용되므로 기존의 더 넓은 허용 규칙도 확인한다.

서버 Tailscale이 연결된 상태에서 Windows 서비스 관리 화면의 PostgreSQL 18 서비스를 다시 시작한다. 이후 서버 DBeaver에서 확인한다.

```sql
SHOW listen_addresses;
SHOW port;
```

서버 Windows 방화벽에는 TCP 5432 인바운드 허용 규칙을 만들고 범위를 제한한다.

| 항목 | 범위 |
|---|---|
| 로컬 IP | `100.85.85.95` |
| 원격 IP | 허용할 개인 PC·팀원 PC의 Tailscale IP |
| 프로토콜·포트 | TCP 5432 |

기존 PostgreSQL 방화벽 규칙이 더 넓게 허용하는지도 확인한다. Tailscale 접근 제어를 제한했다면 접속 PC에서 서버 TCP 5432로의 접근도 허용해야 한다. 공유기의 인터넷 포트 포워딩은 필요하지 않다.

## 6. 서버에서 CSV 검증·적재

운영에 적용할 커밋의 프로젝트 전체를 준비한다. 배포 기준은 main, 개발 검증 기준은 develop이며 임의로 개발 데이터를 운영 DB에 반영하지 않는다. 오래된 데이터 브랜치에는 지도 경로 변경이 없을 수 있으므로 CSV와 적재 도구를 같은 버전으로 사용한다. 수정 중인 프로젝트를 덮어쓰지 말고 별도 폴더를 사용한다.

서버 PowerShell에서 프로젝트 루트로 이동한다. `C:\Windows\System32`에서 컴파일하지 않는다.

```powershell
Set-Location '<프로젝트_경로>'
Get-ChildItem
```

`data`와 `pipeline` 폴더가 보이는 위치에서 아래 명령을 하나씩 실행한다. 오류가 발생하면 다음 단계로 넘어가지 않는다.

```powershell
javac -encoding UTF-8 -d out @(Get-ChildItem -Recurse pipeline/src,pipeline/test -Filter *.java | ForEach-Object { $_.FullName })
```

```powershell
java -cp out campusflow.pipeline.CsvIngestTest
```

```powershell
java -cp out campusflow.pipeline.CsvIngest --check
```

`CSV 검증 통과 (DB 변경 없음)`과 각 CSV의 건수를 확인한다. 기본 입력은 `data/generated/`의 CSV 6종이다. CSV 파일을 손으로 고치거나 엑셀에서 다시 저장할 필요가 없다.

### 기존 데이터 백업

적재는 기존 6개 테이블의 행을 한 트랜잭션에서 전체 교체한다. 보관할 DB 자료가 있다면 먼저 백업한다. 아래 명령은 서버에서 실행하며 적재 계정 비밀번호를 대화형으로 입력한다. 백업 경로는 실제 경로로 바꾼다.

```powershell
& 'C:\Program Files\PostgreSQL\18\bin\pg_dump.exe' -h localhost -p 5432 -U campusflow_loader -d campusflow -W -Fc -f '<백업_파일_전체_경로>.dump'
```

종료 코드와 백업 파일 생성을 확인하고 적재를 진행한다.

### 적재 실행

아래 환경변수는 서버 PowerShell에 설정한다. `PGHOST`에는 서버 자신을 뜻하는 `127.0.0.1`을 사용한다.

```powershell
$env:PGHOST = '127.0.0.1'
$env:PGPORT = '5432'
$env:PGDATABASE = 'campusflow'
$env:PGUSER = 'campusflow_loader'
```

비밀번호를 명령 이력에 직접 남기지 않도록 숨김 입력으로 받는다. 적재 도구 실행 중에만 프로세스 환경변수로 전달하고, 성공·실패 모두 정리한다.

```powershell
$dbCredential = Get-Credential -UserName 'campusflow_loader' -Message '서버 DB 적재 계정의 비밀번호를 입력하세요'
try {
    if ($null -eq $dbCredential) { throw '비밀번호 입력을 취소했습니다.' }
    $env:PGPASSWORD = $dbCredential.GetNetworkCredential().Password
    java -cp out campusflow.pipeline.CsvIngest --psql 'C:\Program Files\PostgreSQL\18\bin\psql.exe'
    if ($LASTEXITCODE -ne 0) { throw 'DB 적재에 실패했습니다. 오류 내용을 확인하세요.' }
} finally {
    Remove-Item Env:\PGPASSWORD -ErrorAction SilentlyContinue
    Remove-Variable dbCredential -ErrorAction SilentlyContinue
}
```

`PostgreSQL 적재 완료`와 테이블별 건수가 나와야 성공이다. 스키마는 `pipeline/csv_ingest/schema_postgres.sql`을 사용하므로 테이블을 수동으로 먼저 만들지 않는다.

## 7. 서버에서 조회 권한 부여

권한 부여는 **postgres 계정으로 campusflow DB에 접속한 연결**에서 수행한다. 조회용 계정은 자기 자신에게 권한을 줄 수 없다.

서버 PowerShell에서 다음과 같이 접속할 수 있다. 비밀번호는 서버 PostgreSQL 설치 때 정한 관리자 비밀번호다.

```powershell
& 'C:\Program Files\PostgreSQL\18\bin\psql.exe' -h localhost -p 5432 -U postgres -d campusflow -W
```

접속 후 확인한다.

```sql
SELECT current_database(), current_user;
```

반드시 `campusflow | postgres`인지 확인하고 실행한다.

```sql
GRANT CONNECT ON DATABASE campusflow TO campusflow_team1;
GRANT USAGE ON SCHEMA public TO campusflow_team1;
GRANT SELECT ON ALL TABLES IN SCHEMA public TO campusflow_team1;

ALTER DEFAULT PRIVILEGES
FOR ROLE campusflow_loader IN SCHEMA public
GRANT SELECT ON TABLES TO campusflow_team1;
```

앞의 GRANT는 현재 테이블에, ALTER DEFAULT PRIVILEGES는 앞으로 `campusflow_loader`가 생성하는 테이블에 적용된다. DBeaver에서 수동 커밋으로 실행했다면 커밋까지 완료한다.

```sql
SELECT has_table_privilege('campusflow_team1', 'public.buildings', 'SELECT');
```

`t` 또는 `true`이면 해당 테이블의 조회 권한이 있다. psql은 `\q`로 종료한다.

## 8. 개인 PC에서 DBeaver 접속·조회

개인 PC의 Tailscale을 연결한 뒤 DBeaver에서 PostgreSQL 연결을 만든다.

| 항목 | 값 |
|---|---|
| Host | `100.85.85.95` |
| Port | 5432 |
| Database | campusflow |
| Username | campusflow_team1 |
| Password | 조회 계정 비밀번호 |
| SSH 터널 | 사용하지 않음 |

연결 테스트 성공 후 SQL 편집기에서 실행한다.

```sql
SELECT current_database(), current_user, inet_server_addr();
```

`campusflow`, `campusflow_team1`, 서버의 Tailscale IP가 나오는지 확인한다. 이어서 실제 건수를 조회한다.

```sql
SELECT 'buildings' AS table_name, COUNT(*) AS row_count FROM public.buildings
UNION ALL SELECT 'floors', COUNT(*) FROM public.floors
UNION ALL SELECT 'rooms', COUNT(*) FROM public.rooms
UNION ALL SELECT 'links', COUNT(*) FROM public.links
UNION ALL SELECT 'students', COUNT(*) FROM public.students
UNION ALL SELECT 'timetable', COUNT(*) FROM public.timetable;
```

2026-11-03 개인 PC에서 직접 조회한 결과는 다음과 같다. 건수는 이후 데이터 변경 시 달라질 수 있으므로 적재한 버전의 `--check` 결과와 비교한다.

| 테이블 | 내용 | 실제 조회 건수 |
|---|---|---:|
| buildings | 건물·출입구·교차점 등 장소 | 78 |
| floors | 층·경로 노드 | 115 |
| rooms | 강의실 | 295 |
| links | 계단·보행 연결 | 127 |
| students | 합성 학생 | 8,826 |
| timetable | 대면 수업 구간 | 52,007 |

buildings 전체를 강의동 수로, floors 전체를 강의층 수로 해석하지 않는다. 학생·시간표는 프로젝트의 합성 데이터이며 실측 재적·이동 기록이 아니다.

쓰기 권한은 실제 데이터를 변경하지 않고 다음으로 확인할 수 있다. 조회 전용 구성이라면 can_select만 true이고 나머지는 false여야 한다. 이 항목은 이번 확인에서 아직 검증하지 않았다.

```sql
SELECT c.relname AS table_name,
       has_table_privilege(c.oid, 'SELECT') AS can_select,
       has_table_privilege(c.oid, 'INSERT') AS can_insert,
       has_table_privilege(c.oid, 'UPDATE') AS can_update,
       has_table_privilege(c.oid, 'DELETE') AS can_delete,
       has_table_privilege(c.oid, 'TRUNCATE') AS can_truncate
FROM pg_catalog.pg_class c
JOIN pg_catalog.pg_namespace n ON n.oid = c.relnamespace
WHERE n.nspname = 'public' AND c.relkind = 'r'
ORDER BY c.relname;
```

## 9. 실제 발생한 오류와 해결

| 증상 | 확인·해결 |
|---|---|
| `javac`를 찾지 못하고 Java 8 실행 | JDK 21 설치 후 새 PowerShell에서 java·javac 버전과 PATH 확인 |
| `role campusflow_loader does not exist` | CREATE ROLE 성공 후 CREATE DATABASE 실행 |
| Tailscale `Logged out` | 해당 PC의 Tailscale 앱에서 로그인 |
| `offline`, `no matching peer`, 동기화 경고 | 서버 Tailscale 서비스 재시작으로 기기 목록 복구. 근본 원인은 미확정 |
| `connection attempt timed out` | Tailscale 상태 → ping → TCP 5432 → PostgreSQL 수신 주소·방화벽 순서로 확인 |
| `public.students` 릴레이션 없음 | 현재 DB·스키마와 테이블 생성 여부 확인 후 올바른 DB에 적재 |
| `buildings 테이블에 대한 접근 권한 없음` | 서버의 postgres/campusflow 연결에서 조회 계정에 USAGE·SELECT 권한 부여 |

이번 접근 권한 오류는 테이블이 생성된 상태에서 조회 계정에 SELECT 권한이 없어 발생했다. 권한 부여 후 서버 psql에서 `has_table_privilege`가 `t`인 것을 확인하고, 개인 PC DBeaver에서 6개 테이블 건수 조회에 성공했다. 테이블 목록이 보이는 것만으로 데이터 조회 권한이 있다고 판단하지 않는다.

Tailscale 동기화 오류 당시 서버의 관리자 PowerShell에서 사용한 명령은 다음과 같다.

```powershell
Restart-Service Tailscale
tailscale status
```

## 10. 다른 팀원 추가

팀원에게 이름·식별명, Tailscale 로그인 이메일, 기기 이름, Tailscale IPv4를 받는다. 제출 양식은 팀원용 안내에 있다. 로그인 비밀번호는 받지 않는다. 관리자는 설정 후 서버 접속 주소, DB 이름, 팀원별 DB 아이디와 초기 비밀번호를 개별 전달한다. 실제 제출 정보와 비밀번호는 이 문서나 공개 이슈에 붙여 넣지 않는다.

1. 팀원을 본인 계정으로 Tailscale 네트워크에 초대하고 필요한 기기 승인을 완료한다.
2. 팀원 PC의 `tailscale ip -4` 결과를 확인한다.
3. 서버에 `campusflow_team2` 등 개인별 조회 계정을 생성한다.
4. pg_hba.conf에 해당 계정과 팀원 IP의 `/32` 규칙을 추가한다.
5. 서버 방화벽의 원격 IP 목록과 Tailscale 접근 제어에 해당 기기를 반영한다.
6. 서버 postgres/campusflow 연결에서 새 계정에 7절의 권한을 부여한다. 미래 테이블 기본 권한도 계정별로 설정한다.
7. pg_hba.conf 변경을 반영하고 팀원 DBeaver에서 실제 조회한다.

```sql
SELECT pg_reload_conf();
```

listen_addresses 변경은 PostgreSQL 재시작이 필요하다. 다른 팀원 설정은 아직 실제 검증 전이다.

## 11. 운영과 데이터 갱신

- 접속이 필요한 동안 서버를 켜두고 절전 모드를 해제한다.
- Windows 로그인 전 연결이 필요하면 Tailscale의 Run unattended를 설정한다.
- 서버가 Tailscale IP를 수신 주소로 사용하므로 재부팅 후 Tailscale 연결과 PostgreSQL 기동 순서를 확인한다. 필요하면 Tailscale 연결 후 PostgreSQL을 다시 시작한다.
- 재부팅 후 개인 PC에서 TCP 5432와 DBeaver 조회를 다시 확인한다. 이 검증은 아직 남아 있다.
- 데이터 갱신은 사용할 커밋·CSV 버전 확인 → 백업 → CSV 검증 → 서버 적재 → 개인 PC 건수 확인 순서로 수행한다.
- 현 적재 도구는 기존 행을 교체한다. 다른 사람이 추가한 DB 행도 유지되지 않으므로 갱신 전에 팀에 알리고 자료를 보관한다.
- links·timetable의 키는 CSV 행 번호에 기반하므로 재적재 후 영구적으로 같은 의미의 ID라고 가정하지 않는다.
- 비밀번호·Tailscale 초대 링크는 커밋하지 않는다. 이 문서에 기재한 서버 주소는 팀 접속 안내용이며, 주소 변경 시 두 가이드를 함께 갱신한다.

## 12. 2026-11-03 확인 상태와 후속 작업

아래는 당시 운영 점검 기록이다. 문서가 저장소에 있다는 사실만으로 팀원 추가·권한·재부팅 검증까지 완료한 것으로 보지 않는다. 이후 문서 정리와 당시 운영 검증은 구분한다.

- [x] 학교 네트워크의 Tailscale 사용 허용 여부 확인 — 사용자 확인 기준
- [x] 서버 PostgreSQL 및 JDK 설치
- [x] 관리자 소유 서버·개인 PC의 Tailscale 연결
- [x] CampusFlow DB와 적재·조회 계정 생성
- [x] PostgreSQL 접속 허용·방화벽 구성 후 개인 PC에서 접속 성공
- [x] 데이터 적재 후 6개 테이블의 실제 건수 확인
- [x] 조회 권한 오류 해결 및 campusflow_team1 조회 성공
- [x] 설정·접속·적재·문제 해결 가이드 로컬 초안 작성
- [ ] 쓰기·TRUNCATE 권한 제한 검증
- [ ] 다른 팀원별 계정·접속·조회 검증
- [ ] 절전 설정 및 재부팅 후 연결 검증
- [ ] 문서 리뷰 및 저장소 PR 반영

현재 Java GUI는 CSV를 읽는다. 공용 DB에 적재했다고 앱이 자동으로 DB를 읽는 것은 아니다. 적재 도구는 운영체제의 PG* 환경변수를 사용하며 `.env`를 자동으로 읽지 않는다. 앱의 DB 조회 연동과 `.env` 자동 로딩은 별도 구현 범위다.

## 참고 자료

- [CampusFlow 파이프라인 안내](https://github.com/arpklas123/CampusFlow/blob/main/pipeline/README.md)
- [CSV 적재 도구](https://github.com/arpklas123/CampusFlow/blob/main/pipeline/src/campusflow/pipeline/CsvIngest.java)
- [PostgreSQL 스키마](https://github.com/arpklas123/CampusFlow/blob/main/pipeline/csv_ingest/schema_postgres.sql)
- [Tailscale 빠른 시작](https://tailscale.com/docs/how-to/quickstart)
- [PostgreSQL 18 접속 설정](https://www.postgresql.org/docs/18/runtime-config-connection.html)

문서 체계와 현재 입력 구조는 [문서 목차](../../../../docs/README.md), [데이터 안내](../data/DATA.md)를 참고한다. 이 가이드의 127개 links는 생성 CSV·DB 행 수이며 승강기를 추가한 실행 그래프 314개와 범위가 다르다.
