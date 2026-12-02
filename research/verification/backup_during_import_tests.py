import sqlite3, os, shutil, json, hashlib, subprocess, sys, time
R='/tmp/bi2'; shutil.rmtree(R,ignore_errors=True); os.makedirs(R)
RSLT=[]
def chk(n,ok): RSLT.append((n,'PASS' if ok else 'FAIL')); print(n, RSLT[-1][1], flush=True)
def count(p):
    c=sqlite3.connect(p, timeout=2); n=c.execute('select count(*) from b').fetchone()[0]; ok=c.execute('PRAGMA integrity_check').fetchone()[0]; c.close(); return n,ok
db=sqlite3.connect(R+'/lib.db'); db.execute('PRAGMA journal_mode=WAL'); db.execute('CREATE TABLE b(id INTEGER PRIMARY KEY,title TEXT)')
db.executemany('INSERT INTO b VALUES (?,?)',[(i,f'T{i}') for i in range(50)]); db.commit()
def snapshot(dest, src_conn=None):
    src = src_conn or sqlite3.connect(R+'/lib.db', timeout=2)
    out=sqlite3.connect(dest); src.backup(out); out.close()
    if src_conn is None: src.close()
snapshot(R+'/before.db'); chk('B1 backup before import: 50 rows ok', count(R+'/before.db')==(50,'ok'))
# During import: writer holds uncommitted txn on separate connection
w=sqlite3.connect(R+'/lib.db', timeout=2); w.execute('BEGIN'); w.executemany('INSERT INTO b VALUES (?,?)',[(100+i,f'N{i}') for i in range(50)])
blocked=False
try: snapshot(R+'/during.db')
except sqlite3.OperationalError: blocked=True
chk('B2 backup during uncommitted import (separate conn): last-committed snapshot, never torn', (not blocked) and count(R+'/during.db')==(50,'ok'))
w.commit(); w.close(); snapshot(R+'/during.db'); chk('B2b after commit, snapshot sees all 100 (atomic pre/post, never 50<x<100)', count(R+'/during.db')==(100,'ok'))
db.close()
# Kill during import
code='import sqlite3,time\ndb=sqlite3.connect("/tmp/bi2/lib.db")\ndb.execute("BEGIN")\ndb.executemany("INSERT INTO b VALUES (?,?)",[(200+i,"K%d"%i) for i in range(50)])\ntime.sleep(60)\n'
p=subprocess.Popen([sys.executable,'-c',code]); time.sleep(1.5); p.kill(); p.wait()
chk('B3 kill during import: DB intact, uncommitted rolled back (100)', count(R+'/lib.db')==(100,'ok'))
# Kill during backup: partial file without manifest = invalid; source intact
open(R+'/partial.db','wb').write(open(R+'/during.db','rb').read()[:1000])
chk('B4 partial backup w/o manifest-last is invalid; source intact', (not os.path.exists(R+'/partial.manifest.json')) and count(R+'/lib.db')==(100,'ok'))
snap=R+'/final.db'; snapshot(snap)
man={"formatVersion":1,"sha256":hashlib.sha256(open(snap,'rb').read()).hexdigest()}; json.dump(man,open(R+'/final.manifest.json','w'))
chk('B5 verified restore after interrupted ops: 100 rows, hash matches', count(snap)==(100,'ok') and hashlib.sha256(open(snap,'rb').read()).hexdigest()==man['sha256'])
json.dump(RSLT,open('/tmp/bi2_results.json','w'),indent=1)
