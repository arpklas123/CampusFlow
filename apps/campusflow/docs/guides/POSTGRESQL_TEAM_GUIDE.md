# CampusFlow 팀원용 DB 접속·정보 제출 안내

Windows · Tailscale · DBeaver 기준
작성일: 2026-11-03 · 관련 이슈: [#65](https://github.com/arpklas123/CampusFlow/issues/65)

대상: 공용 DB를 조회할 팀원. 서버 관리자는 [관리자용 구축·운영 가이드](POSTGRESQL_SETUP.md)를 참고한다.

## 1. 무엇을 준비하나요?

학교 서버 PC에서 운영하는 공용 PostgreSQL에 Tailscale을 통해 접속한다. 팀원 PC에는 다음 두 프로그램을 설치한다.

- [Tailscale](https://tailscale.com/download): 서버와 연결하는 네트워크 프로그램
- [DBeaver Community](https://dbeaver.io/download/): DB 접속·SQL 조회 프로그램

조회만 하는 팀원은 PostgreSQL 서버, JDK, CampusFlow 프로젝트를 별도로 설치하거나 데이터를 적재할 필요가 없다. DBeaver가 PostgreSQL 드라이버 다운로드를 요청하면 진행한다.

Tailscale은 본인 계정으로 로그인한다. 다른 팀원의 계정이나 관리자 계정을 공유하지 않는다. Tailscale 로그인 계정과 나중에 받을 DB 계정은 별개다.

## 2. 관리자에게 먼저 보낼 정보

아래 두 항목을 관리자에게 개인 메시지 등 팀 내부 채널로 보낸다.

```text
[CampusFlow DB 접속 신청]
이름 또는 팀 내 식별명:
Tailscale 로그인 이메일:
```

관리자가 같은 Tailscale 네트워크(tailnet)에 초대하면, 본인 계정으로 초대를 수락한다. 앱에서도 로그인하고 서버가 등록된 네트워크를 선택한다. 초대 수락만 하고 앱이 로그아웃 상태이면 연결되지 않는다.

기기 승인이 필요한 경우 관리자의 승인을 기다린다. 초대 링크는 다른 사람에게 전달하거나 공개 이슈에 올리지 않는다.

## 3. 연결 후 추가로 보낼 정보

팀원 PC의 PowerShell에서 실행한다.

```powershell
tailscale ip -4
tailscale status
```

첫 번째 명령의 IPv4와 두 번째 명령에서 본인 기기의 이름을 확인한다. 다음 양식을 작성해 관리자에게 보낸다.

```text
[CampusFlow 접속 기기 등록]
이름 또는 팀 내 식별명:
Tailscale 로그인 이메일:
기기 이름:
Tailscale IPv4:
초대받은 네트워크 연결 여부: 완료 / 확인 필요
```

| 정보 | 관리자가 사용하는 목적 |
|---|---|
| 이름·식별명 | DB 계정 소유자 구분 |
| Tailscale 로그인 이메일 | 네트워크 초대·가입 확인 |
| 기기 이름 | 등록된 기기 확인 |
| Tailscale IPv4 | 서버 인증 규칙·방화벽 접속 허용 |

학교 Wi-Fi의 IP나 인터넷 공인 IP가 아니라 `tailscale ip -4` 결과를 보낸다. 여러 PC로 접속할 예정이면 기기별로 작성한다. 로그인 비밀번호·인증번호·복구 코드는 보내지 않는다. 기기 목록 전체 화면을 보낼 필요도 없다.

`tailscale` 명령을 찾지 못하면 설치 후 PowerShell을 새로 연다. 계속 찾지 못하면 아래처럼 설치 기본 경로로 실행한다.

```powershell
& 'C:\Program Files\Tailscale\tailscale.exe' ip -4
& 'C:\Program Files\Tailscale\tailscale.exe' status
```

## 4. 관리자에게 받을 정보

관리자가 접속 허용과 조회 권한 설정을 마치면 다음 정보를 전달한다.

| 항목 | 설명 |
|---|---|
| 서버 주소 | `100.85.85.95` (Tailscale IPv4) |
| Port | `5432` |
| Database | campusflow |
| DB 아이디 | 본인 전용 조회 계정 |
| DB 초기 비밀번호 | 관리자에게 개별 전달받은 비밀번호 |

서버 주소와 로그인 정보는 팀 내부에서만 공유한다. 비밀번호는 Git, 이슈, PR, SQL 파일에 적지 않는다. 다른 팀원의 DB 아이디를 대신 사용하지 않는다.

## 5. DBeaver 연결

1. 팀원 PC의 Tailscale이 서버 네트워크에 연결돼 있는지 확인한다.
2. DBeaver에서 새 데이터베이스 연결을 열고 PostgreSQL을 선택한다.
3. 아래 정보를 입력한다.

| 항목 | 입력값 |
|---|---|
| Host | `100.85.85.95` |
| Port | `5432` |
| Database | campusflow |
| Username | 본인 DB 아이디 |
| Password | 전달받은 DB 비밀번호 |
| SSH 터널 | 사용하지 않음 |

4. 연결 테스트를 실행하고, 성공하면 연결을 완료한다.
5. 해당 연결에서 SQL 편집기를 연다.

팀원 PC의 `localhost`는 팀원 PC 자신을 뜻하므로 Host에는 서버 주소를 입력한다.

## 6. 조회 확인 후 관리자에게 결과 전달

SQL 편집기에서 다음을 실행한다.

```sql
SELECT current_database(), current_user, inet_server_addr();
```

DB가 `campusflow`인지, 계정이 본인에게 발급된 아이디인지 확인한다. 서버 주소도 관리자가 안내한 주소와 대조한다.

다음 쿼리로 테이블별 건수를 확인한다.

```sql
SELECT 'buildings' AS table_name, COUNT(*) AS row_count FROM public.buildings
UNION ALL SELECT 'floors', COUNT(*) FROM public.floors
UNION ALL SELECT 'rooms', COUNT(*) FROM public.rooms
UNION ALL SELECT 'links', COUNT(*) FROM public.links
UNION ALL SELECT 'students', COUNT(*) FROM public.students
UNION ALL SELECT 'timetable', COUNT(*) FROM public.timetable;
```

2026-11-03 관리자 개인 PC에서 확인한 참고 건수는 다음과 같다. 이후 데이터 버전이 바뀌면 관리자에게 최신 기준을 확인한다.

| 테이블 | 건수 |
|---|---:|
| buildings | 78 |
| floors | 115 |
| rooms | 295 |
| links | 127 |
| students | 8,826 |
| timetable | 52,007 |

아래 양식으로 결과를 관리자에게 전달한다. 이 표의 건수는 실제 조회한 값으로 작성한다.

```text
[CampusFlow DB 접속 확인]
이름 또는 팀 내 식별명:
기기 이름:
접속 확인 일시:
접속한 DB / DB 아이디:
DBeaver 연결 테스트: 성공 / 실패
6개 테이블 조회: 성공 / 실패
조회 건수: buildings= / floors= / rooms= / links= / students= / timetable=
접속 환경: 학교 내부 / 학교 외부
오류가 있으면 오류 코드와 문구:
```

학교 내부와 외부에서 모두 접속했는지는 별도로 구분해 기록한다. 한 곳에서 성공했다고 다른 환경의 검증까지 완료로 표시하지 않는다.

## 7. 연결이 안 될 때

팀원 PC PowerShell에서 서버 연결을 확인한다. 서버 주소가 변경되면 관리자에게 새 주소를 확인한다.

```powershell
tailscale ping 100.85.85.95
Test-NetConnection 100.85.85.95 -Port 5432
```

| 증상 | 팀원이 확인할 내용 |
|---|---|
| `Logged out` | Tailscale 앱 로그인 여부 |
| 서버 기기가 안 보임 | 초대 수락, 올바른 네트워크 선택, 관리자 기기 승인 여부 |
| ping 실패·서버 offline | 관리자에게 서버 전원·Tailscale 상태 확인 요청 |
| TCP 5432가 False·연결 시간 초과 | 본인 기기 IP 등록 여부를 관리자에게 확인 요청 |
| 비밀번호 인증 실패 | 본인 DB 아이디와 전달받은 DB 비밀번호 확인 |
| `relation does not exist` | campusflow DB 접속 여부 확인 후 관리자에게 테이블 생성·적재 확인 요청 |
| 테이블 접근 권한 없음 | 관리자에게 본인 계정의 조회 권한 확인 요청 |

오류를 전달할 때 비밀번호가 보이는 화면이나 전체 로그 대신 오류 코드·문구와 필요한 진단 결과만 보낸다. 팀원이 임의로 테이블을 생성하거나 권한 부여 SQL을 실행할 필요는 없다.

## 8. 사용 범위와 변경 시 알릴 내용

- 발급된 계정은 조회용이다. 데이터를 고쳐야 하면 관리자에게 요청한다.
- 서버가 꺼져 있거나 절전 중이면 접속할 수 없다.
- PC 교체, Tailscale 재등록, IP 변경 또는 프로젝트 참여 종료 시 관리자에게 알린다.
- DB 조회를 위한 접속 안내이며, 현재 CampusFlow Java GUI의 CSV 입력 방식을 DB 입력으로 바꾸는 작업은 별도다.

## 팀원 체크리스트

- [ ] Tailscale·DBeaver 설치
- [ ] 관리자에게 이름·Tailscale 이메일 전달
- [ ] 초대 수락 및 올바른 네트워크 로그인
- [ ] 기기 이름·Tailscale IPv4 전달
- [ ] 관리자에게 서버 주소·개인 DB 계정 수령
- [ ] DBeaver 연결 테스트 성공
- [ ] 본인 계정과 campusflow DB 확인
- [ ] 6개 테이블 건수 조회 및 관리자에게 결과 전달

문서 체계와 현재 입력 구조는 [문서 목차](../../../../docs/README.md), [데이터 안내](../data/DATA.md)를 참고한다. 이 가이드의 127개 links는 생성 CSV·DB 행 수이며 승강기를 추가한 실행 그래프 314개와 범위가 다르다.
