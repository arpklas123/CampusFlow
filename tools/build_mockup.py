"""
화면 설계 목업 생성 — docs/mockup.html

시뮬레이션 수치는 계산하지 않는다. campusflow.Export 가 엔진으로 뽑아 둔 JSON을
템플릿에 끼워 넣기만 한다. 목업이 자체 모델로 따로 계산하면 엔진과 어긋난다 —
실제로 어긋났었다.

사용:
    javac -encoding UTF-8 -d out @sources.txt
    java -cp out campusflow.Export          # build/simdata.json 생성
    python tools/build_mockup.py

자세한 내용은 docs/ARCHITECTURE.md §5.13.
"""
import os
import sys

TOOLS = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(TOOLS)
TEMPLATE = os.path.join(TOOLS, "mockup_template.html")
SIMDATA = os.path.join(ROOT, "build", "simdata.json")
OUTPUT = os.path.join(ROOT, "docs", "mockup.html")


def main():
    try:
        sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    except AttributeError:
        pass

    if not os.path.exists(SIMDATA):
        raise SystemExit(
            "시뮬레이션 데이터가 없습니다: %s\n"
            "  먼저 엔진에서 내보내세요:  java -cp out campusflow.Export"
            % os.path.relpath(SIMDATA, ROOT))

    with open(SIMDATA, encoding="utf-8") as handle:
        payload = handle.read()
    with open(TEMPLATE, encoding="utf-8") as handle:
        html = handle.read()

    html = html.replace("__SIM_DATA__", payload)
    os.makedirs(os.path.dirname(OUTPUT), exist_ok=True)
    with open(OUTPUT, "w", encoding="utf-8") as handle:
        handle.write(html)

    print("%s  %.0f KB  (시뮬레이션 데이터 %.0f KB)"
          % (os.path.relpath(OUTPUT, ROOT),
             os.path.getsize(OUTPUT) / 1024,
             len(payload) / 1024))


if __name__ == "__main__":
    main()
