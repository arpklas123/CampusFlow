# CampusFlow MySQL 팀원용 접속·환경변수 안내

Windows·macOS · Tailscale · DBeaver 기준
작성일 2026-11-23 · 관련 이슈 [#97](https://github.com/arpklas123/CampusFlow/issues/97)

관리자는 [MySQL 관리자 가이드](POSTGRESQL_SETUP.md)를 참고한다.

## 1. 팀원 PC 준비

Tailscale과 DBeaver를 설치한다. Tailscale은 본인 계정으로 로그인하고 관리자의 네트워크 초대를 수락한다. DB 조회에는 MySQL 서버나 JDK 설치가 필요하지 않다.

관리자에게 이름·Tailscale 로그인 이메일을 개인 메시지로 전달한다. 가입 후에는 기기 이름과 Tailscale IPv4도 전달한다. 비밀번호·인증번호·초대 링크는 저장소나 공개 이슈에 올리지 않는다.

## 2. 초대받은 네트워크 연결 확인

초대 수락 후 PC의 Tailscale 앱에서 관리자 네트워크를 선택한다. 아래 명령은 Windows PowerShell과 macOS 터미널에서 사용할 수 있다.

```text
tailscale status
tailscale ping 100.85.85.95
tailscale ip -4
```

서버 `desktop-9g41kus`가 보이고 ping에 pong이 나오면 서버까지 연결된다. 본인 기기의 최종 IPv4를 관리자에게 전달한다. 프로필을 전환하면 IP가 바뀔 수 있다.

`no matching peer`가 나오고 목록에 본인 기기만 보이면 등록된 프로필을 확인한다.

```text
tailscale switch --list
```

현재 프로필은 별표로 표시된다. macOS는 메뉴 막대 Tailscale 아이콘의 계정 메뉴에서 Add Account를 선택하거나 `tailscale login`을 실행해 초대받은 프로필을 추가한다. 본인 계정으로 인증하고 관리자가 초대한 네트워크를 선택한다. 선택지가 없으면 관리자에게 Users의 가입 계정과 Machines의 PC 등록 상태 확인을 요청한다.

Users의 가입 승인은 계정 상태이며, Machines에서 PC가 등록됐는지 별도로 확인한다. Windows에서 `Tailscale is stopped`가 나오면 앱의 Connect로 연결한다.

## 3. 관리자에게 전달할 정보

```text
[CampusFlow DB 접속 신청]
이름 또는 팀 내 식별명:
Tailscale 로그인 이메일:
PC 기기 이름:
Tailscale IPv4:
서버 ping 결과:
```

여러 PC에서 사용할 예정이면 기기별 IP를 전달한다. 관리자가 MySQL 계정과 방화벽 설정을 완료한 후 본인 DB 아이디·비밀번호를 받는다.

## 4. DBeaver 접속

새 연결에서 MySQL을 선택하고 다음 정보를 입력한다.

| 항목 | 값 |
|---|---|
| Host | `100.85.85.95` |
| Port | `3306` |
| Database | `campusflow` |
| Username | 발급받은 본인 계정, 예시 `campusflow_team2` |
| Password | 개인별로 전달받은 DB 비밀번호 |
| SSH 터널 | 사용하지 않음 |

팀원 PC의 localhost는 팀원 PC 자신을 가리킨다. 서버 접속에는 위 Host를 사용한다. MySQL 드라이버 다운로드 요청이 나오면 설치하고 연결 테스트를 실행한다.

### Public Key Retrieval 오류

이 오류는 MySQL 로그인에 사용할 RSA 공개키 요청을 드라이버가 차단할 때 발생한다. 서버 주소와 Tailscale 연결을 확인하고 해당 DBeaver 연결의 설정을 변경한다.

1. 연결 우클릭 후 연결 편집을 연다.
2. 왼쪽 Connection settings를 선택한다.
3. 오른쪽 Driver properties 탭에서 `allowPublicKeyRetrieval`을 `true`로 설정한다.
4. 연결 테스트 후 적용하고 다시 연결한다.

이 옵션은 서버 공개키를 받아오도록 허용한다. 인증서를 검증하는 TLS 연결이 구성돼 있으면 그 연결 설정을 우선한다. SSL을 끄는 설정을 추가할 필요는 없다. [MySQL 드라이버 인증 설정](https://dev.mysql.com/doc/connectors/en/connector-j-connp-props-security.html)

## 5. 계정과 데이터 확인

SQL 편집기에서 각 문장을 선택하고 Ctrl+Enter로 실행한다. macOS는 메뉴의 SQL 문장 실행 단축키를 사용한다. 여러 문장을 선택해서 한 문장 실행을 요청하면 1064 오류가 날 수 있으므로 스크립트 실행 기능을 사용하거나 한 문장씩 실행한다.

```sql
SELECT DATABASE(), CURRENT_USER(), @@port;
```

DB가 campusflow, 포트가 3306, 계정이 발급받은 계정인지 확인한다.

```sql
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

기준은 main 커밋 `cd3e71881cbaff7e4414addbbbc57eac64c5731f`의 CSV다. 실제 조회 결과를 관리자에게 전달한다. 내용 확인은 다음처럼 조회한다.

```sql
SELECT * FROM campusflow.students LIMIT 20;
```

## 6. .env 접속 정보 보관

저장소 루트의 로컬 `.env` 파일에 다음 값을 넣을 수 있다. 사용자명과 비밀번호는 각자의 실제 값으로 바꾼다. SQL의 `@팀원_IP` 부분은 DB_USER에 붙이지 않는다.

```dotenv
DB_HOST=100.85.85.95
DB_PORT=3306
DB_NAME=campusflow
DB_USER=campusflow_team2
DB_PASSWORD="<본인에게_발급된_비밀번호>"
```

Java 앱은 `run.bat --db`에서 루트 `.env`의 DB_* 설정을 읽는다. 기존 MySQL Connector/J JAR 경로는 `MYSQL_JDBC_JAR`로 지정한다. `run.bat --db-check`는 화면과 LLM 없이 읽기 전용 조회와 CSV 결과 대조를 수행한다. 기존 PostgreSQL 적재 도구의 설정은 별도로 유지한다. [MySQL 실행 방법](../../README.md#mysql-읽기-전용-실행)

`.env`는 저장소에서 무시된다. 개인 파일을 공유하거나 강제로 Git에 추가하지 않는다. 접속이 확인되면 다음처럼 결과를 개인 메시지로 보낸다.

```text
[CampusFlow MySQL 접속 확인]
이름 / 기기 이름:
본인 DB 계정:
접속 환경: 학교 내부 / 학교 외부
DBeaver 연결 테스트: 성공 / 실패
실제 조회 건수: buildings= / floors= / rooms= / links= / students= / timetable=
오류 코드·문구:
```

## 7. 연결 실패 시 확인

Windows PowerShell에서 실행한다.

```powershell
Test-NetConnection 100.85.85.95 -Port 3306
```

macOS 터미널에서 실행한다.

```bash
nc -vz 100.85.85.95 3306
```

| 결과 | 다음 확인 |
|---|---|
| Tailscale ping 실패 | 네트워크 프로필, 서버 전원·Tailscale, 기기 승인 |
| ping 성공, TCP 실패 | 관리자에게 서버 MySQL 서비스·수신 주소·방화벽 확인 요청 |
| Access denied | 아이디·비밀번호·팀원 IP에 대응하는 MySQL host 설정 |
| 테이블 조회 권한 오류 | 관리자에게 SELECT 권한 확인 요청 |
| 테이블 없음 | 현재 DB와 적재 완료 상태 확인 요청 |

팀원 계정은 조회용이다. 변경이 필요한 데이터는 관리자에게 요청한다. PC 교체나 Tailscale IP 변경 시 새 기기 정보를 전달한다. 서버가 꺼져 있거나 절전 상태면 접속이 끊기므로 관리자에게 상태를 확인한다.

[관리자 가이드](POSTGRESQL_SETUP.md) · [문서 목차](../../../../docs/README.md)
