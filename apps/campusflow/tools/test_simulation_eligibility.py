"""수강 자격과 가상 세부전공 배분의 회귀 검사. 저장소 루트에서 실행한다."""
import unittest
import csv
from collections import Counter
from pathlib import Path
import pandas as pd
from simulate_sunmoon_2026_2 import eligible, assign_major_tracks
from xlsx_reader import read_records


def student(department='건축학부', track='건축학전공', foreign=False):
    return {'학생ID': '20260000001', '소속학과': department, '세부전공': track,
            '학년': 3, '계열': '공학계열', '유학생여부': foreign,
            '학과특성': '일반과정', '다전공구분': '단일', '다전공학과명': ''}


def course(department='건축학부(건축학전공)', note='건축학전공전용분반'):
    return {'dept': department, 'note': note, 'name': '시험 전공',
            'cat': '전선', 'grade': 1, 'target': 10}


class EligibilityTest(unittest.TestCase):
    def test_architecture_alias_does_not_reject_qualified_track(self):
        self.assertTrue(eligible(student(), course(), 'major'))

    def test_architecture_tracks_remain_separate(self):
        self.assertFalse(eligible(student(track='건축공학전공'), course(), 'major'))
        self.assertFalse(eligible(student(department='컴퓨터공학부', track=''), course(), 'major'))

    def test_architectural_engineering_alias(self):
        self.assertTrue(eligible(student(track='건축공학전공'),
                                 course('건축학부 (건축공학전공)', '건축공학 전용'), 'major'))

    def test_food_engineering_is_not_engineering_field(self):
        s = student('식품공학・영양학부', '식품공학전공')
        s['계열'] = '자연과학계열'
        c = course('식품공학.영양학부(식품공학)', '* 공학전공전용')
        self.assertTrue(eligible(s, c, 'major'))
        s['세부전공'] = '식품영양학전공'
        self.assertFalse(eligible(s, c, 'major'))

    def test_legacy_food_department_and_nutrition(self):
        s = student('식품과학부', '식품영양학전공')
        s['계열'] = '자연과학계열'
        self.assertTrue(eligible(s, course('식품공학.영양학부(식품영양학)',
                                          '* 영양학 전공 전용'), 'major'))

    def test_unknown_track_is_not_silently_qualified(self):
        self.assertFalse(eligible(student(track=''), course(), 'major'))

    def test_foreign_student_is_not_a_military_cadet(self):
        c = course('학군후보생(학군 후보생 양성과정)', '일반학생 수강불가')
        c['cat'] = '일선'
        for foreign in (True, False):
            self.assertFalse(eligible(student(foreign=foreign), c, 'general'))

    def test_explicit_military_qualification(self):
        s = student()
        s['학군후보생여부'] = True
        c = course('학군후보생(학군 후보생 양성과정)', '일반학생 수강불가')
        c['cat'] = '일선'
        self.assertTrue(eligible(s, c, 'general'))

    def test_foreign_only_restriction_still_applies(self):
        c = course('교양선택', '외국인 전용')
        c['cat'] = '교선'
        self.assertFalse(eligible(student(), c, 'general'))
        self.assertTrue(eligible(student(foreign=True), c, 'general'))

    def test_track_quota_is_reproducible_and_preserves_order_independence(self):
        students = pd.DataFrame([{'학생ID': str(i), '소속학과': '건축학부'} for i in range(10)])
        classes = [course(), course('건축학부(건축공학전공)', '건축공학전공전용')]
        classes[0]['target'] = 30
        first = assign_major_tracks(students, classes, 2026)
        shuffled = students.sample(frac=1, random_state=9).reset_index(drop=True)
        second = assign_major_tracks(shuffled, list(reversed(classes)), 2026)
        self.assertEqual(first, second)
        self.assertEqual(students.set_index('학생ID')['세부전공'].to_dict(),
                         shuffled.set_index('학생ID')['세부전공'].to_dict())
        self.assertEqual({'건축학전공': 7, '건축공학전공': 3},
                         students['세부전공'].value_counts().to_dict())


class GeneratedSourceTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        root = Path(__file__).resolve().parent.parent
        with (root / 'data/simulation_source/students_master.csv').open(encoding='utf-8-sig', newline='') as handle:
            cls.students = {row['학생ID']: row for row in csv.DictReader(handle)}
        with (root / 'data/simulation_source/timetables_detail.csv').open(encoding='utf-8-sig', newline='') as handle:
            cls.assignments = list(csv.DictReader(handle))
        cls.schedule = {(str(row['교과목번호']).zfill(6), str(row['분반']).zfill(2)): row
                        for row in read_records(str(root / 'data/26-2_최종_시간표_수정본.xlsx'))}

    def test_no_unverified_military_assignments(self):
        invalid = [row for row in self.assignments
                   if '학군후보생' in self.schedule[(row['교과목번호'], row['분반'])]['단과대학(학과)']]
        self.assertEqual([], invalid)

    def test_generated_students_stay_in_their_major_track(self):
        for row in self.assignments:
            department = self.schedule[(row['교과목번호'], row['분반'])]['단과대학(학과)']
            for family, label, expected in (
                ('건축학부', '(건축학전공)', '건축학전공'),
                ('건축학부', '(건축공학전공)', '건축공학전공'),
                ('식품공학', '(식품공학)', '식품공학전공'),
                ('식품공학', '(식품영양학)', '식품영양학전공'),
            ):
                if family in department and label in department:
                    self.assertEqual(expected, self.students[row['학생ID']]['세부전공'],
                                     (row['교과목번호'], row['분반']))

    def test_previously_rejected_courses_receive_qualified_students(self):
        counts = Counter((row['교과목번호'], row['분반']) for row in self.assignments)
        for key in [('052362', '11'), ('052362', '12'), ('525080', '11'),
                    ('525086', '11'), ('523016', '11')]:
            self.assertGreater(counts[key], 0, key)


if __name__ == '__main__':
    unittest.main()
