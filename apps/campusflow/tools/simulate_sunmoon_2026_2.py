"""Synthetic Sun Moon University 2026-2 enrolment.

Optional data-generation tool requiring pandas and numpy. The Java runtime and
tools/extract.py remain dependency-free. Run from the repository root with the
default data/simulation_inputs and data/simulation_source paths.
"""
from __future__ import annotations
import argparse, json, re, zlib
from collections import Counter, defaultdict
from pathlib import Path
import numpy as np
import pandas as pd

DORMS = {'101동':('남',124),'103동':('남',792),'106동':('남',158),'108동':('남',190),
         '102동':('여',138),'104동':('여',656),'105동':('여',236),'107동':('여',166)}
SUCCESSOR = {'법・경찰학과':'경찰행정법학과','스포츠과학부':'스포츠과학과',
 '글로벌관광학부':'관광호텔경영학과','스마트정보통신공학과':'정보통신공학과',
 '제약화장품학과':'제약생명공학과','식품과학부':'식품공학・영양학부',
 '디지털콘텐츠학부':'디지털콘텐츠학과','미디어커뮤니케이션학부':'미디어커뮤니케이션학과',
 '기계ICT융합공학부':'기계공학과','건축사회환경공학부':'건설시스템안전공학과'}
GENERAL={'채플','인성','글쓰기','영어','AI정보화(필)','AI정보화(선)','학기','교필','교선',
 '일선','타교','봉사','취업','대생','한국어','중국어','일본어','현통'}
SOFT_MIN={1:15,2:15,3:15,4:0,5:0}
GRADE_POINTS={'F':0.0,'D0':1.0,'D+':1.5,'C0':2.0,'C+':2.5,
              'B0':3.0,'B+':3.5,'A0':4.0,'A+':4.5}
POINT_ORDER=np.array(list(GRADE_POINTS.values()))
TRACK_GROUPS = (
 ('건축학부', ('건축학부',),
  {'건축학전공': ('건축학전공',), '건축공학전공': ('건축공학전공',)}),
 ('식품공학・영양학부', ('식품공학・영양학부', '식품과학부'),
  {'식품공학전공': ('식품공학',), '식품영양학전공': ('식품영양학',)}),
)
def txt(x): return '' if pd.isna(x) else str(x).strip()
def n(x):
 try: return int(float(x))
 except (ValueError,TypeError): return 0
def norm(x): return re.sub('[^가-힣a-z0-9]','',txt(x).lower())
def match(dept, offering):
 a,b=norm(dept),norm(offering)
 if not a or not b: return False
 if a in b or b in a: return True
 a=norm(SUCCESSOR.get(dept,dept))
 if a in b or b in a: return True
 stem=norm(re.split('학부|학과',dept)[0])
 return len(stem)>=3 and stem in b

def course_track(course):
 """개설 학부의 괄호 안 전공으로만 해석한다. 계열명으로 확대하지 않는다."""
 if '_track' in course: return course['_track']
 department=norm(course['dept'])
 for family,_aliases,tracks in TRACK_GROUPS:
  if norm(family) not in department: continue
  detail=re.findall(r'\(([^()]*)\)',course['dept'])
  for track,labels in tracks.items():
   if any(norm(label)==norm(part) for label in labels for part in detail): return track
 return ''

def assign_major_tracks(students,cs,seed):
 """완료 인원 합의 비중으로 가상 세부전공을 배분한다. 실제 전공 인원이 아니다."""
 students['세부전공']=''
 result={}
 for family,aliases,tracks in TRACK_GROUPS:
  ids=list(students.index[students['소속학과'].isin(aliases)])
  if not ids: continue
  weights={track:sum(c['target'] for c in cs if course_track(c)==track) for track in tracks}
  total=sum(weights.values())
  if total<=0: raise ValueError('세부전공 배분 근거 인원이 없습니다: '+family)
  ids.sort(key=lambda sid:(zlib.crc32((str(seed)+':'+students.at[sid,'학생ID']).encode('utf-8')),
                           students.at[sid,'학생ID']))
  counts={track:len(ids)*weight//total for track,weight in weights.items()}
  remaining=len(ids)-sum(counts.values())
  order=sorted(tracks,key=lambda track:(-(len(ids)*weights[track]%total),track))
  for track in order[:remaining]: counts[track]+=1
  start=0
  for track,count in counts.items():
   students.loc[ids[start:start+count],'세부전공']=track
   start+=count
  result[family]={'basis':'개설 전공별 완료 인원 합의 비중을 사용한 가상 배분이며 실제 전공 인원 아님',
                  'source_completed_seats':weights,'synthetic_student_counts':counts}
 return result

def track_note_aliases(track):
 return {
  '건축학전공': {'건축학전공'},
  '건축공학전공': {'건축공학전공','건축공학'},
  '식품공학전공': {'식품공학전공','식품공학','공학전공'},
  '식품영양학전공': {'식품영양학전공','식품영양학','영양학전공'},
 }.get(track,set())
def slots(value):
 s=txt(value); out=set()
 # Recorded/online periods are asynchronous for conflict checks. Keep any
 # in-person periods listed on the same course, e.g. 월3-원격수업 수1,2.
 if s.startswith(('원격수업','사이버','OCU')): return frozenset()
 markers=list(re.finditer(r'(?<![가-힣A-Za-z])([월화수목금토일])\s*(?=\d)',s))
 for pos,m in enumerate(markers):
  day=m.group(1);part=s[m.end():markers[pos+1].start() if pos+1<len(markers) else len(s)]
  part=re.sub(r'(?:\d+\s*,\s*)*\d+\s*[-~]\s*(?:원격수업|온라인수업)(?:\([^)]*\))?','',part)
  part=re.sub(r'\([^)]*\)','',part)
  for lo,hi in re.findall(r'(\d+)\s*[-~～]\s*(\d+)',part):
   out.update((day,i) for i in range(int(lo),int(hi)+1))
  part=re.sub(r'\d+\s*[-~～]\s*\d+','',part)
  out.update((day,int(v)) for v in re.findall(r'\d+',part))
 return frozenset(out)
def people(path,rng):
 raw=pd.read_excel(path,header=None).iloc[7:]; result=[]; serial=1
 for _,row in raw.iterrows():
  size=n(row[6])
  if not size: continue
  dept=txt(row[0]) or '학과미상(원본누락)'; status=txt(row[3])
  groups=[('남',False,n(row[9])),('남',True,n(row[10])),('여',False,n(row[11])),('여',True,n(row[12]))]
  assert sum(g[2] for g in groups)==size,(dept,size)
  composition=[(sex,intl) for sex,intl,count in groups for _ in range(count)]
  rng.shuffle(composition)
  if status=='폐과': grades=rng.choice([3,4],size,p=[.45,.55])
  elif status=='신설': grades=rng.choice([1,2],size,p=[.52,.48])
  elif '건축학전공' in dept or dept=='건축학부': grades=rng.choice([1,2,3,4,5],size,p=[.21,.20,.20,.20,.19])
  else: grades=rng.choice([1,2,3,4],size,p=[.26,.25,.25,.24])
  for (sex,intl),grade in zip(composition,grades):
   result.append({'학생ID':f'{2027-int(grade):04d}{serial:07d}','소속학과':dept,'학과상태':status,
    '학과특성':txt(row[2]),
    '계열':txt(row[4]),'학년':int(grade),'성별':sex,'유학생여부':bool(intl),
    '다전공구분':'단일','다전공학과명':'','거주구분':'통학/자취'})
   serial+=1
 s=pd.DataFrame(result)
 assert len(s)==8826 and s['성별'].value_counts().to_dict()=={'남':5200,'여':3626}
 return s

def grade_distributions(input_dir):
 """Historical course-grade marginals; they are not individual cumulative GPAs."""
 gf=list(input_dir.glob('교양과목 성적 분포*.xlsx'))
 mf=list(input_dir.glob('전공과목 성적 분포*.xlsx'))
 if len(gf)!=1 or len(mf)!=1: raise FileNotFoundError('교양·전공 성적 분포 파일이 각각 하나씩 필요합니다')
 general=pd.read_excel(gf[0],header=3)
 general['학기']=general['학기'].ffill()
 general=general[general['학기'].eq('2학기')]
 major=pd.read_excel(mf[0],header=3)
 major['기준연도']=major['기준연도'].ffill().astype(int)
 major['학과명']=major['학과명'].ffill()
 major['학기']=major['학기'].ffill()
 def distribution(frame):
  counts=frame.groupby('등급')['학생수'].sum().reindex(GRADE_POINTS,fill_value=0).to_numpy(dtype=float)
  if counts.sum()<=0: raise ValueError('성적 분포에 유효한 등급 인원이 없습니다')
  return counts/counts.sum(),int(counts.sum())
 general_probs,general_n=distribution(general)
 reference=major[(major['기준연도']==2025)&(major['학기'].eq('2학기'))]
 major_global,major_n=distribution(reference)
 # Prefer the comparable 2025 second semester. Use 2025-1 then 2026-1
 # only when a department has no 2025-2 distribution. Avoid 2026-2 rows.
 priority=((2025,'2학기'),(2025,'1학기'),(2026,'1학기'))
 by_dept={}
 for dept in major['학과명'].dropna().unique():
  for year,term in priority:
   rows=major[(major['학과명']==dept)&(major['기준연도']==year)&(major['학기'].eq(term))]
   if not rows.empty:
    local,count=distribution(rows)
    shrink=count/(count+80)
    by_dept[dept]=(shrink*local+(1-shrink)*major_global,(year,term),count)
    break
 return general_probs,major_global,by_dept,{'general_grade_records':general_n,'major_reference_grade_records':major_n}

def historical_gpa(students,input_dir,rng):
 """Approximate prior cumulative GPA using correlated historical grade draws."""
 general,major_global,by_dept,meta=grade_distributions(input_dir)
 ability=rng.standard_normal(len(students))
 terms={1:1,2:3,3:5,4:7,5:9}
 major_share={1:.45,2:.60,3:.70,4:.75,5:.80}
 results=[];source_counts=Counter()
 for sid,stu in students.iterrows():
  grade=int(stu['학년']);n_courses=min(30,terms[grade]*5)
  dept=stu['소속학과']
  source=by_dept.get(dept) or by_dept.get(SUCCESSOR.get(dept,''))
  probs=source[0] if source else major_global
  source_counts[str(source[1]) if source else 'global_fallback']+=1
  z=.65*ability[sid]+np.sqrt(1-.65**2)*rng.standard_normal(n_courses)
  u=1/(1+np.exp(-1.702*z))
  is_major=rng.random(n_courses)<major_share[grade]
  earned=np.empty(n_courses)
  earned[is_major]=POINT_ORDER[np.searchsorted(np.cumsum(probs),u[is_major]).clip(max=8)]
  earned[~is_major]=POINT_ORDER[np.searchsorted(np.cumsum(general),u[~is_major]).clip(max=8)]
  weights=rng.choice([2,3],size=n_courses,p=[.25,.75])
  results.append(round(float(np.average(earned,weights=weights)),2))
 meta['student_major_grade_source_counts']=dict(source_counts)
 meta['method']='과거 교양·전공 등급분포에서 학생별 상관된 과목 성적을 가상 추출해 학점가중 누적평점 근사'
 return np.array(results),meta
def dorms(s,rng):
 for sex in ('남','여'):
  buildings=[(name,cap) for name,(gender,cap) in DORMS.items() if sex==gender]
  ids=s.index[s['성별'].eq(sex)].to_numpy(); g=s.loc[ids,'학년'].to_numpy()
  w=np.where(g==1,2.5,np.where(g>=4,.5,1.0))*np.where(s.loc[ids,'유학생여부'].to_numpy(),2.5,1.0)
  selected=rng.choice(ids,sum(cap for _,cap in buildings),replace=False,p=w/w.sum()); rng.shuffle(selected)
  start=0
  for name,cap in buildings:
   s.loc[selected[start:start+cap],'거주구분']=name; start+=cap
def courses(schedule,enrol):
 a=pd.read_excel(schedule,dtype={'교과목번호':str,'분반':str}); b=pd.read_excel(enrol,dtype={'교과목코드':str,'분반':str})
 for frame,key in ((a,'교과목번호'),(b,'교과목코드')):
  frame[key]=frame[key].str.strip().str.zfill(6); frame['분반']=frame['분반'].str.strip().str.zfill(2)
 if a.duplicated(['교과목번호','분반']).any() or b.duplicated(['교과목코드','분반']).any(): raise ValueError('중복 분반')
 x=a.merge(b,left_on=['교과목번호','분반'],right_on=['교과목코드','분반'],how='left',
           validate='one_to_one',indicator=True,suffixes=('','_현황'))
 if not x['_merge'].eq('both').all(): raise ValueError('최종 시간표에 수강인원 현황이 없는 분반이 있습니다')
 excluded=b.merge(a[['교과목번호','분반']],left_on=['교과목코드','분반'],right_on=['교과목번호','분반'],how='left',indicator=True)
 excluded=excluded[excluded['_merge'].eq('left_only')]
 out=[]
 for _,r in x.iterrows():
  grade=re.search(r'\d+',txt(r['학년'])); cap=n(r['완료'])
  out.append({'code':txt(r['교과목번호']),'section':txt(r['분반']),'name':txt(r['교과목명']),
   'cat':txt(r['이수']),'credit':n(r['학점']),'rawcredit':txt(r['학점']),'time':txt(r['시간']),
   'room':txt(r['강의실']),'prof':txt(r['담당교수명']),'dept':txt(r['단과대학(학과)']),
   'note':txt(r['비고']),'grade':int(grade.group()) if grade else 0,
   'target':cap,'remain':cap,'published_limit':n(r['제한인원_현황']),'slots':slots(r['시간'])})
 for course in out: course['_track']=course_track(course)
 return out,int(pd.to_numeric(b['완료'],errors='coerce').fillna(0).sum()),excluded
def eligible(s,c,relation):
 note=c['note']; own=match(s['소속학과'],c['dept'])
 track=course_track(c)
 if track and s.get('세부전공','')!=track: return False
 restricted_targets=(
  ('AI소프트웨어전용','AI소프트웨어학과'),('피트니스전용','피트니스재활학과'),
  ('기계공학전용','기계공학과'),('기계공학 전용','기계공학과'),
  ('전자공학 전용','전자공학과'),('영어학과 1학년 전용','외국어학부 영어학전공'))
 for phrase,required in restricted_targets:
  if phrase in note and s['소속학과']!=required: return False
 if '영어트랙' in c['dept']+note and not s['유학생여부']: return False
 if '외국인 전용' in note and not s['유학생여부']: return False
 if '일반학생 수강불가' in note:
  if '학군후보생' not in c['dept'] or not s.get('학군후보생여부',False): return False
 if '계약학과' in c['dept']+note and s['학과특성']!='계약학과': return False
 if '계약학과 전용' in note and s['학과특성']!='계약학과': return False
 if '군복무자 전용' in note or '토픽 3급' in note: return False
 if '학번 끝자리 홀수' in note and int(s['학생ID'][-1])%2!=1: return False
 if '학번 끝자리 짝수' in note and int(s['학생ID'][-1])%2!=0: return False
 if '보건계열전용' in note and not any(x in s['소속학과'] for x in ('간호','물리치료','치위생','응급구조')): return False
 if '공학전공전용' in note and not track and '공학' not in s['계열']: return False
 if '신학대 전용' in note and '신학' not in s['소속학과']: return False
 if '다전공 전용' in note and s['다전공구분']=='단일': return False
 if c['name']=='영성생활지도': return False
 if c['cat']=='채플' and s['학년'] not in (1,2): return False
 if c['cat']=='취업' and s['학년']!=3: return False
 if c['cat'] in ('인성','글쓰기','영어','AI정보화(필)','학기','대생') and s['학년']!=1: return False
 if (c['cat']=='한국어' or re.search('TOPIK|Korean|한국어',c['name'],re.I)) and not s['유학생여부']: return False
 if relation=='general' and '현장실습' in c['name'] and s['학년']<4: return False
 if ('유학생 전용' in note or '유학생전용' in note) and not s['유학생여부']: return False
 if ('타학과수강불가' in note or '타학과 수강 불' in note or '타학과 수강 X' in note) and not own: return False
 if '스포츠과학과 수강 불' in note and '스포츠과학' in s['소속학과']: return False
 for phrase in ('러시아어전공','스페인어중남미전공','상담심리학과'):
  if phrase in note and '수강' in note and '불가' in note and phrase in s['소속학과']: return False
 for phrase in ('일본어전공','중국어전공'):
  if phrase in note and '3,4학년수강불가' in note and phrase in s['소속학과'] and s['학년'] in (3,4): return False
 for m in re.finditer(r'([가-힣A-Za-z0-9・·ㆍ]+(?:학과|학부|전공))\s*전용',note):
  if track and norm(m.group(1)) in {norm(alias) for alias in track_note_aliases(track)}: continue
  if not match(s['소속학과'],m.group(1)): return False
 if '3학년 이상' in note and s['학년']<3: return False
 if '2학년 이상' in note and s['학년']<2: return False
 allowed=re.search(r'([1-5])\s*[,~\-]\s*([1-5])학년\s*전용',note)
 if allowed:
  a,b=map(int,allowed.groups())
  if s['학년'] not in (range(a,b+1) if '~' in allowed.group() or '-' in allowed.group() else (a,b)): return False
 if '1학년 전용' in note and s['학년']!=1: return False
 if re.search(r'1,\s*2학년\s*수강불가',note) and s['학년'] in (1,2): return False
 if '수강대상 2,3,4학년' in note and s['학년'] not in (2,3,4): return False
 if '2~4학년/다전공 전용' in note and s['학년'] not in (2,3,4): return False
 if '통합분반, 3,4학년 수강' in note and s['학년'] not in (3,4): return False
 if c['grade'] and c['grade']>s['학년']+(relation=='secondary') and not ('2학년 수강가능' in note and s['학년']==2): return False
 if relation=='major' and not own: return False
 if relation=='secondary' and not match(s['다전공학과명'],c['dept']): return False
 if relation=='general' and c['cat'] not in GENERAL and not c['cat'].startswith('균형'): return False
 return True

def run(input_dir,output_dir,seed):
 rng=np.random.default_rng(seed)
 s=people(input_dir/'재적 학생 현황 (대학)_2026_0행제거.xlsx',rng)
 s['평점평균'],grade_meta=historical_gpa(s,input_dir,rng)
 dorms(s,rng)
 cs,source_total,excluded=courses(input_dir.parent/'26-2_최종_시간표_수정본.xlsx',input_dir.parent/'26-2_수강인원현황.xlsx')
 track_meta=assign_major_tracks(s,cs,seed)
 categories=defaultdict(list)
 for i,c in enumerate(cs): categories[c['cat']].append(i)
 huss=[i for i,c in enumerate(cs) if 'HUSS-' in c['dept']]
 english_track=[i for i,c in enumerate(cs) if '영어트랙' in c['dept']+c['note']]
 module=[i for i,c in enumerate(cs) if '모듈형과정' in c['dept']]
 full=[i for i,c in enumerate(cs) if '풀스텍' in c['dept']]
 special=set(huss+module+full)
 major=[i for i,c in enumerate(cs) if c['cat'] in ('전필','전선') and i not in special]
 general=[i for i,c in enumerate(cs) if i not in special and (c['cat'] in GENERAL or c['cat'].startswith('균형'))]
 major_by_dept={d:[i for i in major if match(d,cs[i]['dept'])] for d in s['소속학과'].unique()}
 secondary_by_dept={d:[i for i in major if match(d,cs[i]['dept'])] for d in
                    ('경영학과','컴퓨터공학부','AI소프트웨어학과','미디어커뮤니케이션학과','상담심리학과')}
 ids=s.index[(s['학년']==3)&s['소속학과'].str.contains('컴퓨터공학부|AI소프트웨어학과|IT경영학과')].to_numpy()
 if full and len(ids)<26: raise ValueError('풀스택 대상 학생이 26명 미만')
 selected=set(map(int,rng.choice(ids,26,replace=False))) if full else set()
 for sid in selected:
  s.at[sid,'다전공구분']='융합';s.at[sid,'다전공학과명']='소프트웨어융합학부(AI소프트웨어풀스텍전문가융합)'
 # Select 25% in each eligible department, including the full-stack cohort.
 for dept,group in s.groupby('소속학과'):
  if any(x in dept for x in ('간호학과','물리치료학과','치위생학과','응급구조학과')) or group['학과특성'].eq('계약학과').any(): continue
  candidates=group.index[group['학년'].between(2,4)].to_numpy()
  need=round(len(candidates)*.25)-sum(i in selected for i in candidates)
  available=np.array([i for i in candidates if i not in selected],dtype=int)
  if need<=0 or not len(available): continue
  for sid0 in rng.choice(available,min(need,len(available)),replace=False):
   sid=int(sid0); r=rng.random()
   if any(x in dept for x in ('경찰','미디어','컴퓨터','경영','외국어','행정','사회')) and r<.22:
    typ='HUSS'; target='HUSS-위험사회(디지털융합기획)' if r<.11 else 'HUSS-글로벌공생(ESG융합경영)'
   elif any(x in dept for x in ('건축','건설','일본','경찰','법')) and r<.42:
    typ='모듈';target=('모듈형과정(3. 3D설계기반 창조건설 인재양성)' if any(x in dept for x in ('건축','건설')) else
     '모듈형과정(5. 일본취업 특화과정)' if '일본' in dept else '모듈형과정(6. 경찰공무원 코스)')
   else:
    typ='복수'; choices=[x for x in ('경영학과','컴퓨터공학부','AI소프트웨어학과','미디어커뮤니케이션학과','상담심리학과') if not match(dept,x)]
    target=str(rng.choice(choices))
   s.at[sid,'다전공구분']=typ;s.at[sid,'다전공학과명']=target
 student_data=s.to_dict('records')
 occupied=[set() for _ in range(len(s))]; codes=[set() for _ in range(len(s))]
 allocated=[[] for _ in range(len(s))]; credits=np.zeros(len(s),dtype=int)
 ceilings=np.where(s['평점평균'].to_numpy()>=4.0,21,19).astype(int)
 def desired(g,high_gpa):
  if g<=3:
   if g in (2,3) and rng.random()<.06: return int(rng.choice([12,13,14]))
   if high_gpa and rng.random()<.12: return int(rng.choice([20,21]))
   return int(rng.choice([15,16,17,18,19],p=[.04,.07,.17,.45,.27]))
  r=rng.random()
  if r<.68: return int(rng.integers(9,13))
  if r<.84: return int(rng.integers(0,9))
  return int(rng.integers(13,19))
 wishes=np.array([desired(int(g),float(gpa)>=4.0) for g,gpa in zip(s['학년'],s['평점평균'])])
 def add(sid,ci,ceiling):
  c=cs[ci]
  if len(allocated[sid])>=10: return False
  if c['rawcredit']=='P' and any(cs[j]['rawcredit']=='P' for j in allocated[sid]): return False
  if c['remain']<=0 or c['code'] in codes[sid] or c['slots']&occupied[sid] or credits[sid]+c['credit']>ceiling: return False
  allocated[sid].append(ci);codes[sid].add(c['code']);occupied[sid].update(c['slots'])
  credits[sid]+=c['credit'];c['remain']-=1;return True
 def choose(sid,pool,relation,ceiling,count=1,pred=None):
  stu=student_data[sid]
  if pool is major:
   pool=major_by_dept[stu['소속학과']] if relation=='major' else secondary_by_dept.get(stu['다전공학과명'],[])
  elif pool is general and len(pool)>120:
   pool=rng.choice(pool,120,replace=False)
  options=[ci for ci in pool if cs[ci]['remain']>0 and eligible(stu,cs[ci],relation)
   and (pred is None or pred(cs[ci])) and not(cs[ci]['slots']&occupied[sid])
   and cs[ci]['code'] not in codes[sid] and credits[sid]+cs[ci]['credit']<=ceiling]
  def score(ci):
   c=cs[ci];v=c['remain']/max(c['target'],1)+rng.random()*.25
   if stu['거주구분']=='통학/자취':
    v-=.9*any(p==1 for _,p in c['slots']);v-=.8*any(p>=9 for _,p in c['slots'])
    v-=.35*any(day in ('월','금') for day,_ in c['slots'])
   return v
  options.sort(key=score,reverse=True);done=0
  for ci in options:
   if add(sid,ci,ceiling):
    done+=1
    if done>=count: break
  return done
 order=rng.permutation(len(s))
 # First pass: required general education and own major.
 for sid0 in order:
  sid=int(sid0);stu=student_data[sid];g=int(stu['학년']);hi=ceilings[sid]
  if g>=4 and wishes[sid]==0: continue
  if sid in selected:choose(sid,full,'secondary',18)
  if g in (1,2): choose(sid,categories['채플'],'general',hi,pred=lambda c:'채플' in c['name'])
  if g==3: choose(sid,categories['취업'],'general',hi,pred=lambda c:'취업전략' in c['name'])
  if g==1:
   for cat in ('인성','글쓰기','영어','AI정보화(필)'):choose(sid,categories[cat],'general',hi)
   if any(x in stu['계열'] for x in ('공학','자연')):choose(sid,categories['학기'],'general',hi)
  if stu['다전공구분']=='HUSS':
   choose(sid,[i for i in huss if cs[i]['dept']==stu['다전공학과명']],'secondary',hi,count=2)
  elif stu['다전공구분']=='모듈':
   choose(sid,[i for i in module if cs[i]['dept']==stu['다전공학과명']],'secondary',hi,count=2)
  goal={1:5,2:10,3:10,4:min(8,wishes[sid]),5:min(8,wishes[sid])}[g];got=0
  for _ in range(6):
   if got>=goal:break
   before=credits[sid]
   if not choose(sid,major,'major',hi,pred=lambda c:c['grade'] in (0,g)):
    if not choose(sid,major,'major',hi):break
   got+=credits[sid]-before
 # Source lists identical overlapping weekly periods for the six full-stack classes.
 for sid in selected:choose(sid,full,'secondary',18,count=6)
 for sid0 in order:
  sid=int(sid0);typ=s.at[sid,'다전공구분'];g=int(s.at[sid,'학년']);hi=ceilings[sid]
  if wishes[sid]==0: continue
  if typ=='복수':choose(sid,major,'secondary',hi,count=2)
 # Give students with no major/required course first access to open general seats.
 for sid0 in order:
  sid=int(sid0)
  if not allocated[sid] and wishes[sid]>0:choose(sid,general,'general',ceilings[sid])
 for sid0 in order:
  sid=int(sid0);hi=ceilings[sid]
  for _ in range(9):
   if credits[sid]>=wishes[sid]:break
   if not choose(sid,general,'general',hi):
    if not choose(sid,major,'major',hi):break
 # Second pass seeks remaining seats for students below their grade minimum.
 for ci in sorted(range(len(cs)),key=lambda j:cs[j]['remain'],reverse=True):
  c=cs[ci]
  if c['remain']<=0 or ci in special:continue
  for sid0 in order:
   if c['remain']<=0:break
   sid=int(sid0);stu=student_data[sid];lo=wishes[sid] if int(stu['학년'])<=3 else 0;hi=ceilings[sid]
   if credits[sid]>=lo or credits[sid]+c['credit']>hi:continue
   rel='general' if ci in general else 'major' if match(stu['소속학과'],c['dept']) else 'secondary'
   if rel=='secondary' and stu['다전공구분']!='복수':continue
   if eligible(stu,c,rel):add(sid,ci,hi)
 rows=[]
 for sid,items in enumerate(allocated):
  stu=s.iloc[sid]
  for ci in items:
   c=cs[ci]
   rows.append({'학생ID':stu['학생ID'],'학과':stu['소속학과'],'학년':int(stu['학년']),
    '거주구분':stu['거주구분'],'교과목번호':c['code'],'분반':c['section'],'교과목명':c['name'],
    '이수구분':c['cat'],'학점':c['rawcredit'],'요일교시':c['time'],'강의실':c['room'],'담당교수명':c['prof']})
 s['총신청학점']=credits;s['총신청과목수']=[len(items) for items in allocated]
 s['수강목표학점']=wishes
 output_dir.mkdir(parents=True,exist_ok=True)
 student_cols=['학생ID','소속학과','세부전공','학과상태','학년','평점평균','성별','유학생여부','다전공구분','다전공학과명','거주구분','수강목표학점','총신청학점','총신청과목수']
 s[student_cols].to_csv(output_dir/'students_master.csv',index=False,encoding='utf-8-sig')
 pd.DataFrame(rows).to_csv(output_dir/'timetables_detail.csv',index=False,encoding='utf-8-sig')
 excluded[['교과목코드','분반','교과목명','완료','제한인원']].to_csv(
  output_dir/'excluded_from_final_schedule.csv',index=False,encoding='utf-8-sig')
 for sid,items in enumerate(allocated):
  used=set()
  for ci in items:
   assert not used&cs[ci]['slots'],(sid,ci,'time clash')
   used.update(cs[ci]['slots'])
   relation=('secondary' if ci in special else 'general' if ci in general else
             'major' if match(s.at[sid,'소속학과'],cs[ci]['dept']) else 'secondary')
   assert eligible(student_data[sid],cs[ci],relation),(sid,ci,'restriction')
 assert all(0<=c['remain']<=c['target'] for c in cs)
 assert s['총신청과목수'].max()<=10
 assert np.all(credits<=ceilings)
 counts=s['거주구분'].value_counts().to_dict()
 assert all(counts.get(name)==cap for name,(_,cap) in DORMS.items()) and counts.get('통학/자취')==6366
 grouped=s.groupby(['학년','계열'])[['총신청학점','총신청과목수']].agg(['count','mean'])
 under={str(g):int(((s['학년']==g)&(s['총신청학점']<15)).sum()) for g in (1,2,3)}
 planned_low={str(g):int(((s['학년']==g)&(s['수강목표학점']<15)).sum()) for g in (1,2,3)}
 full_counts=Counter(sum(ci in full for ci in allocated[sid]) for sid in selected)
 english_track_violations=sum(not bool(s.at[sid,'유학생여부']) for sid,items in enumerate(allocated) for ci in items if ci in english_track)
 assert english_track_violations==0
 schedule_target=sum(c['target'] for c in cs)
 schedule_credit_capacity=sum(c['target']*c['credit'] for c in cs)
 excluded_seats=int(pd.to_numeric(excluded['완료'],errors='coerce').fillna(0).sum())
 assert source_total==schedule_target+excluded_seats
 report={'seed':seed,'students':len(s),'source_completed_seats':source_total,
  'schedule_sections':len(cs),'excluded_sections_not_in_final_schedule':len(excluded),
  'excluded_completed_seats':excluded_seats,'section_target_seats':schedule_target,
  'schedule_credit_capacity':schedule_credit_capacity,
  'planned_target_credits_total':int(wishes.sum()),
  'simulated_credits_total':int(credits.sum()),
  'simulated_registrations':len(rows),
  'completion_fill_percent':round(100*len(rows)/schedule_target,2),
  'all_enrolment_file_fill_percent':round(100*len(rows)/source_total,2),
  'dorm_counts':{x:counts[x] for x in DORMS},
  'commuters':counts['통학/자취'],'below_15_credits_by_grade_1_to_3':under,
  'planned_12_to_14_credit_students_by_grade':planned_low,
  'planned_target_average_by_grade':{str(k):round(float(v),2) for k,v in s.groupby('학년')['수강목표학점'].mean().items()},
  'gpa_4_or_above_students':int((s['평점평균']>=4).sum()),
  'gpa_4_or_above_taking_21_credits':int(((s['평점평균']>=4)&(s['총신청학점']==21)).sum()),
  'synthetic_gpa_mean':round(float(s['평점평균'].mean()),3),
  'historical_grade_calibration':grade_meta,
  'synthetic_major_tracks':track_meta,
  'military_qualification_policy':'학군후보생 자격 자료 없음: 해당 제한 강좌는 미배정',
  'military_restricted_assigned_seats':sum(c['target']-c['remain'] for c in cs
                                         if '학군후보생' in c['dept'] and '일반학생 수강불가' in c['note']),
  'maximum_courses_per_student':int(s['총신청과목수'].max()),
  'students_without_courses':int((s['총신청과목수']==0).sum()),
  'fullstack_selected':len(selected),'fullstack_course_counts':dict(full_counts),
  'huss_target_seats':sum(cs[i]['target'] for i in huss),
  'huss_assigned_seats':sum(cs[i]['target']-cs[i]['remain'] for i in huss),
  'english_track_target_seats':sum(cs[i]['target'] for i in english_track),
  'english_track_assigned_seats':sum(cs[i]['target']-cs[i]['remain'] for i in english_track),
  'english_track_noninternational_assignments':english_track_violations,
  'sections_with_completed_above_published_limit':sum(c['target']>c['published_limit'] for c in cs),
  'seats_above_published_limit':sum(max(0,c['target']-c['published_limit']) for c in cs),
  'fullstack_status':('현재 최종 시간표에 풀스택 6개 분반이 없음' if not full else
                      '풀스택 6개 강좌의 요일교시가 중복되어 18학점 동시 배정 불가')}
 body='선문대학교 2026-2 가상 배정 검증\n'+json.dumps(report,ensure_ascii=False,indent=2)+'\n\n학년별·계열별 평균 신청 학점 및 과목 수\n'+grouped.to_string()+'\n\n기숙사 동별 배정 검증\n'
 body+='\n'.join(f'{name} ({gender}): {counts[name]} / {cap}' for name,(gender,cap) in DORMS.items())
 body+=f'\n통학/자취: {counts["통학/자취"]}\n'
 body='\n'.join(line.rstrip() for line in body.splitlines())+'\n'
 (output_dir/'simulation_report.txt').write_text(body,encoding='utf-8')
 print(body)
def main():
 p=argparse.ArgumentParser(description=__doc__)
 data_dir=Path(__file__).resolve().parent.parent/'data'
 p.add_argument('--input-dir',type=Path,default=data_dir/'simulation_inputs')
 p.add_argument('--output-dir',type=Path,default=data_dir/'simulation_source')
 p.add_argument('--seed',type=int,default=2026)
 a=p.parse_args();run(a.input_dir,a.output_dir,a.seed)
if __name__=='__main__':main()
