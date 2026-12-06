"""공식 조사 JSON에서 비활성 엘리베이터 설정 초안을 만든다. 기존 설정은 덮어쓰지 않는다."""
import csv
import json
from pathlib import Path


def main():
    root = Path(__file__).resolve().parents[1]
    research = json.loads((root / 'data/research/elevators_asan_2026-11-02.json').read_text(encoding='utf-8'))
    target = root / 'data/elevator_scenario.csv'
    if target.exists():
        raise SystemExit('기존 엘리베이터 설정을 보존합니다. 새 초안이 필요하면 별도 복사 후 실행하세요.')
    # 대응은 검토용 후보다. enabled=false인 동안에는 그래프에 등록하지 않는다.
    candidates = {'공과대학': 'B03', '자연과학관': 'B05', '인문사회관': 'B02',
                  '학생회관-1': 'P14', '산학협력관': 'B08', '스포츠과학': 'B07'}
    with target.open('x', encoding='utf-8', newline='') as output:
        output.write('# 공식 사양은 조사일 2026-11-02 기준. 건물·정차 층·시간 가정 승인 전에는 활성화하지 않는다.\n')
        output.write('# stops는 실제 사용할 층 표기(B1;1;2 등). 빈 값은 미확인이고 0으로 대체하지 않는다.\n')
        writer = csv.writer(output)
        writer.writerow(['elevatorId', 'buildingId', 'stops', 'capacity', 'speed', 'floorHeight',
                         'waitSeconds', 'doorSeconds', 'enabled', 'source'])
        for row in research['rows']:
            number, location = row[:2]
            building = candidates.get(location, '')
            if location.startswith('본관'):
                building = 'B01'
            elif location.startswith('원화관'):
                building = 'B04'
            elif location.startswith('보건의료'):
                building = 'B06'
            elif location.startswith('도서관'):
                building = 'P12'
            writer.writerow([number, building, '', row[8], row[13].split()[0], '', '', '',
                             'false', '국가승강기정보센터 2026-11-02 설치위치 ' + location
                             + ' / 등록범위 ' + row[9] + ' / 건물·정차 층·시간 설정 미확정'])


if __name__ == '__main__':
    main()
