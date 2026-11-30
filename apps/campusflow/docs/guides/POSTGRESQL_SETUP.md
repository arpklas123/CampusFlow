# CampusFlow MySQL 관리자용 구축·운영 가이드

Windows · MySQL 8.0.31 · Tailscale · DBeaver 기준
작성일 2026-11-23 · 관련 이슈 [#97](https://github.com/arpklas123/CampusFlow/issues/97)

팀원에게는 [MySQL 팀원 가이드](POSTGRESQL_TEAM_GUIDE.md)를 전달한다. 이 파일은 기존 PostgreSQL 가이드 경로를 유지하면서 MySQL 전환 내용으로 갱신했다. 이전 구축 과정은 [이슈 #65](https://github.com/arpklas123/CampusFlow/issues/65)와 [PR #66](https://github.com/arpklas123/CampusFlow/pull/66)에 기록돼 있다.

## 구성과 확인 상태

| 항목 | 값 |
|---|---|
| 서버 주소 | `100.85.85.95` |
| MySQL 포트 | `3306` |
| DB | `campusflow` |
| Windows 서비스 | `MySQL80` |
| 관리자 | `root`, 서버 로컬 관리 |
| 로컬 적재 계정 | `campusflow_loader@localhost` |
| 팀원 계정 예시 | `campusflow_team2@<팀원_Tailscale_IP>` |

사용자는 서버 서비스·DB·적재 계정 준비와 초기 데이터 적재를 완료했다고 보고했다. 이후 팀원별 접속·학생 8,826건·시간표 52,007건 조회, 조회 전용 권한, 서버 재부팅 후 재접속·조회를 완료했다고 확인했다. 6개 테이블 전체 건수·한글·참조 관계와 학교 내부·외부 환경별 상세 기록은 #97에서 관리한다.

## 서버 시작과 로컬 접속

서버의 관리자 PowerShell에서 서비스를 확인한다. Stopped이면 시작한다.

```powershell
Get-Service -Name MySQL80
Start-Service -Name MySQL80
```

DBeaver에서 MySQL 연결을 만들고 `localhost:3306`, `root`와 서버에 설정한 비밀번호를 사용한다. SQL 편집기에서 한 문장을 선택하고 Ctrl+Enter로 실행한다.

```sql
SELECT VERSION(), CURRENT_USER(), @@port;
```

비밀번호 재설정용 `mysqld --init-file ... --console` 실행을 마쳤다면 해당 서버의 정상 종료 후 Windows 서비스를 시작한다. `mysql-init.txt`에는 비밀번호가 포함되므로 재설정 성공 확인 후 삭제한다. 비밀번호 분실 복구는 [공식 Windows 절차](https://dev.mysql.com/doc/refman/8.0/en/resetting-permissions.html)를 따른다.

## DB와 적재 계정

기존 DB와 계정 상태를 먼저 확인한다. 아래 문장은 각각 실행한다.

```sql
SHOW CREATE DATABASE campusflow;
SHOW TABLES FROM campusflow;
SELECT User, Host FROM mysql.user WHERE User = 'campusflow_loader';
```

새 환경에서는 다음 문장을 한 개씩 실행한다. `<적재용_비밀번호>`는 실제 값으로 바꾼다.

```sql
CREATE DATABASE campusflow CHARACTER SET utf8mb4 COLLATE utf8mb4_bin;
CREATE USER 'campusflow_loader'@'localhost' IDENTIFIED BY '<적재용_비밀번호>';
GRANT ALL PRIVILEGES ON campusflow.* TO 'campusflow_loader'@'localhost';
```

이미 존재한다는 오류가 나오면 기존 구성과 비밀번호를 확인한다. DB를 지워서 오류를 해소하지 않는다.

## 초기 적재와 이후 갱신

현재 저장소의 `CsvIngest --check`로 동일 커밋의 CSV를 검증한다. 저장소 루트에서 `Set-Location 'apps/campusflow'`로 이동한 뒤 앱 루트에서 실행한다.

```powershell
javac -encoding UTF-8 -d out @(Get-ChildItem -Recurse pipeline/src,pipeline/test -Filter *.java | ForEach-Object { $_.FullName })
java -cp out campusflow.pipeline.CsvIngestTest
java -cp out campusflow.pipeline.CsvIngest --check
```

이번 전환에서는 별도로 전달한 `CampusFlow-MySQL-initial.zip`의 `import-campusflow.cmd`와 `CampusFlow_MySQL_initial_import.sql`을 사용했다. 이 패키지는 빈 `campusflow` DB에 최초 1회 실행하는 용도이며 저장소에는 포함돼 있지 않다. 새 구축 시 관리자가 보관한 패키지를 전달받아야 한다. 패키지의 저장소 관리와 재생성 절차는 #97에서 추적한다.

소스 CSV 기준 커밋은 `cd3e71881cbaff7e4414addbbbc57eac64c5731f`다. Java CSV 검증, SQL 전체 값 대조, 별도 로컬 MySQL 26.7의 적재·한글 요일·중복 실행 거부를 확인했다. 학교 서버의 MySQL 8.0.31 적재 완료는 사용자 보고 기준이다.

테이블 생성은 개별 커밋되고 INSERT는 한 트랜잭션으로 실행된다. 초기 적재 오류가 나면 오류와 생성된 테이블 상태를 확인한다. 기존 데이터가 있는 환경의 갱신은 백업과 검증을 포함한 별도 적재 절차를 준비해야 한다. 현재 `CsvIngest --psql`은 PostgreSQL 적재 명령이다.

## 팀원 계정과 권한

Tailscale의 Users에서 팀원 가입을 확인하고 Machines에서 실제 PC 등록을 확인한다. 팀원 PC에서 아래를 실행해 서버 연결과 최종 IPv4를 전달받는다.

```text
tailscale ping 100.85.85.95
tailscale ip -4
```

서버 MySQL의 root 연결에서 아래 문장을 각각 실행한다. 사용자 이름은 반각 숫자를 사용하고 `<팀원_Tailscale_IP>`와 비밀번호를 해당 팀원의 값으로 바꾼다.

```sql
CREATE USER 'campusflow_team2'@'<팀원_Tailscale_IP>'
IDENTIFIED BY '<팀원용_비밀번호>';

GRANT SELECT ON campusflow.*
TO 'campusflow_team2'@'<팀원_Tailscale_IP>';

SHOW GRANTS FOR 'campusflow_team2'@'<팀원_Tailscale_IP>';
```

다른 팀원은 `campusflow_team3` 등 개인 계정을 발급한다. MySQL은 사용자 이름과 host를 함께 구분하므로 GRANT에도 CREATE USER와 같은 host를 지정한다. 같은 이름이라도 `@localhost` 계정은 별도다. 계정 변경 명령 후 FLUSH PRIVILEGES를 추가 실행할 필요는 없다.

## 원격 접속과 방화벽

서버에서 수신 설정을 확인한다.

```sql
SHOW VARIABLES LIKE 'bind_address';
SHOW VARIABLES LIKE 'port';
```

`*` 또는 `0.0.0.0`은 원격 접속 가능한 수신 설정이다. `127.0.0.1`로 제한돼 있으면 서버의 `my.ini`에서 `[mysqld]`의 bind-address를 검토하고 외부 접속 가능한 주소로 설정한 뒤 MySQL80을 재시작한다. 예를 들어 Tailscale 주소로 제한하려면 `bind-address=127.0.0.1,100.85.85.95`를 사용한다. 이 방식은 서버 시작 전에 Tailscale IP가 준비돼 있어야 한다. 기존 설정 파일은 수정 전에 보관한다.

Windows 방화벽의 TCP 3306 인바운드 규칙은 로컬 IP `100.85.85.95`, 원격 IP는 허용한 팀원 Tailscale IP 목록으로 제한한다. 설치 시 생성된 광범위한 MySQL 허용 규칙도 함께 검토한다. Tailscale 접근 정책을 제한한 경우 팀원에서 서버 TCP 3306으로의 접근을 허용한다.

Windows 팀원은 PowerShell에서 TCP 연결을 확인한다.

```powershell
Test-NetConnection 100.85.85.95 -Port 3306
```

macOS 팀원은 터미널에서 확인한다.

```bash
nc -vz 100.85.85.95 3306
```

## 실제 적재 건수와 권한 검증

MySQL DBeaver에서 한 문장씩 실행한다.

```sql
SELECT DATABASE(), CURRENT_USER(), @@port;

SELECT 'buildings' AS table_name, COUNT(*) AS row_count FROM campusflow.buildings
UNION ALL SELECT 'floors', COUNT(*) FROM campusflow.floors
UNION ALL SELECT 'rooms', COUNT(*) FROM campusflow.rooms
UNION ALL SELECT 'links', COUNT(*) FROM campusflow.links
UNION ALL SELECT 'students', COUNT(*) FROM campusflow.students
UNION ALL SELECT 'timetable', COUNT(*) FROM campusflow.timetable;
```

| 테이블 | 기준 CSV 건수 |
|---|---:|
| buildings | 78 |
| floors | 115 |
| rooms | 295 |
| links | 127 |
| students | 8,826 |
| timetable | 52,007 |

이 표는 위 커밋의 참고 건수다. 실제 서버와 각 팀원 연결에서 조회한 결과를 이슈에 기록한다. 링크 127개는 DB에 적재한 생성 CSV 간선 수이며, 실행 시 승강기를 추가한 그래프 수와 구분한다.

각 팀원 계정에서 `SHOW GRANTS;`를 실행해 `campusflow.*`의 SELECT 권한을 확인한다. 글로벌 USAGE는 일반적인 로그인 계정 표시다. INSERT·UPDATE·DELETE·CREATE·DROP 권한이나 추가 역할이 부여돼 있는지도 확인한다. 권한 검증을 위해 실제 데이터 변경·삭제를 실행할 필요는 없다.

## .env와 프로그램 연결 범위

팀원별 접속 정보는 저장소 루트의 `.env`에 다음처럼 보관할 수 있다. 계정·비밀번호를 각자의 값으로 바꾼다.

```dotenv
DB_HOST=100.85.85.95
DB_PORT=3306
DB_NAME=campusflow
DB_USER=campusflow_team2
DB_PASSWORD="<본인에게_발급된_비밀번호>"
```

Java GUI의 기본 실행은 CSV 입력을 사용한다. `run.bat --db`는 이 파일에서 DB_* 설정을 읽어 MySQL의 기본 데이터를 조회한다. `CsvIngest`는 별도 PostgreSQL 적재 도구이며 기존 PG* 환경변수를 사용한다.

저장소 `.gitignore`에는 `.env`가 등록돼 있다. 실제 값은 Git·이슈·PR에 포함하지 않는다. 접속 정보는 팀원별 조회 계정을 사용하며 비밀번호를 감싼 한 쌍의 따옴표는 설정 로딩 시 제거한다. [MySQL 실행 방법](../../README.md#mysql-읽기-전용-실행)

## 오류와 운영 점검

| 증상 | 조치 |
|---|---|
| no matching peer | 같은 네트워크의 Users·Machines 등록과 팀원 앱의 연결 프로필 확인 |
| Public Key Retrieval is not allowed | 팀원 가이드의 DBeaver 인증 설정 확인 |
| Access denied | 계정·비밀번호·접속 host·SHOW GRANTS 확인 |
| Can't create database, database exists | 기존 DB와 테이블 목록 확인 |
| 두 SQL 문장 실행 중 1064 | 한 문장 선택 후 Ctrl+Enter 또는 스크립트 실행 사용 |
| 포트 연결 시간 초과 | 서버 서비스·bind_address·Tailscale·방화벽 확인 |

재부팅 후 서버 MySQL80 서비스와 Tailscale 연결을 확인하고 팀원 PC에서 TCP 3306 및 DB 조회를 다시 검증한다. 필요하면 Tailscale의 Run unattended와 서비스 자동 시작을 설정한다. 사용자가 확인한 MySQL 재부팅 후 팀원 접속·조회 결과는 #97에 반영했다.

## 참고

- [MySQL 계정과 권한](https://dev.mysql.com/doc/refman/8.0/en/creating-accounts.html)
- [MySQL 수신 주소](https://dev.mysql.com/doc/refman/8.0/en/server-system-variables.html#sysvar_bind_address)
- [문서 목차](../../../../docs/README.md)
- [CSV 파이프라인](../../pipeline/README.md)
