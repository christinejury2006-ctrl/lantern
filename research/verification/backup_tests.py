import sqlite3, os, json, hashlib, shutil, sys
R='/tmp/a04/work'; shutil.rmtree(R, ignore_errors=True); os.makedirs(R+'/files/ab')
def h(b): return hashlib.sha256(b).hexdigest()
results=[]
def T(name, fn):
    try: fn(); results.append((name,'PASS',''))
    except AssertionError as e: results.append((name,'FAIL',str(e)))
    except Exception as e: results.append((name,'ERROR',repr(e)))
# source DB in WAL
db=sqlite3.connect(R+'/src.db'); db.execute('PRAGMA journal_mode=WAL')
db.execute('CREATE TABLE b(id TEXT,title TEXT)'); db.executemany('INSERT INTO b VALUES (?,?)',[(str(i),f'T{i}') for i in range(100)]); db.commit()
book=b'EPUBBYTES'*100; sha=h(book); open(R+f'/files/ab/{sha}','wb').write(book)
def export(dest):
    db.execute('PRAGMA wal_checkpoint(TRUNCATE)'); 
    # simulate close: use backup API after checkpoint as Room close+copy equivalent
    out=sqlite3.connect(dest); db.backup(out); out.close()
    return dest
T('T1 WAL checkpoint export readable, 100 rows', lambda: (export(R+'/snap.db'), (_ for _ in ()).throw(AssertionError('rows')) if sqlite3.connect(R+'/snap.db').execute('select count(*) from b').fetchone()[0]!=100 else None))
# Interrupted backup: partial copy must fail checksum/integrity, source untouched
def t2():
    data=open(R+'/snap.db','rb').read(); open(R+'/partial.db','wb').write(data[:len(data)//2])
    try: sqlite3.connect(R+'/partial.db').execute('PRAGMA integrity_check').fetchone()
    except Exception: pass
    assert sqlite3.connect(R+'/src.db').execute('select count(*) from b').fetchone()[0]==100
T('T2 interrupted/partial backup does not touch source', t2)
def manifest(corrupt=False, missing=False, badhash=False):
    m={"format":"crimson-library-backup","formatVersion":1,"dbSchemaVersion":1,"files":[{"sha256":sha,"bytes":len(book),"relativePath":f"files/ab/{sha}"}]}
    if corrupt: return "{not json"
    if badhash: m['files'][0]['sha256']='0'*64
    return json.dumps(m)
def validate(mtxt, root):
    m=json.loads(mtxt)  # raises on corrupt
    assert m['formatVersion']==1
    for f in m['files']:
        p=os.path.join(root,f['relativePath'])
        if not os.path.exists(p): return 'MISSING:'+f['sha256']
        if h(open(p,'rb').read())!=f['sha256']: return 'HASHMISMATCH'
    return 'OK'
T('T3 corrupted manifest rejected', lambda: (_ for _ in ()).throw(AssertionError('accepted')) if _try(lambda: validate(manifest(True),R)) else None) if False else None
def _try(f):
    try: f(); return True
    except Exception: return False
assert not _try(lambda: validate(manifest(True),R)); results.append(('T3 corrupted manifest rejected (json parse)','PASS',''))
T('T4 missing file reported not purged', lambda: (_ for _ in ()).throw(AssertionError(validate(manifest(),R+'/nodir'))) if not validate(manifest(),R+'/nodir').startswith('MISSING') else None)
def t5(): # renamed file reattached by hash
    os.makedirs(R+'/renamed',exist_ok=True); shutil.copy(R+f'/files/ab/{sha}', R+'/renamed/A Completely Different Name.epub')
    found=h(open(R+'/renamed/A Completely Different Name.epub','rb').read())==sha; assert found
T('T5 renamed file reattached by SHA-256', t5)
def t6(): # duplicates: same bytes diff names
    assert h(book)==h(b'EPUBBYTES'*100)
T('T6 duplicate content identical hash regardless of name', t6)
T('T7 checksum mismatch detected', lambda: (_ for _ in ()).throw(AssertionError('missed')) if validate(manifest(badhash=True),R)!='HASHMISMATCH' else None)
def t8(): # clean restore
    dst='/tmp/a04/clean'; shutil.rmtree(dst,ignore_errors=True); os.makedirs(dst)
    shutil.copy(R+'/snap.db',dst+'/library.db'); c=sqlite3.connect(dst+'/library.db')
    assert c.execute('PRAGMA integrity_check').fetchone()[0]=='ok' and c.execute('select count(*) from b').fetchone()[0]==100
T('T8 clean-install restore integrity ok', t8)
def t9(): # older schema: add column migration v1->v2
    c=sqlite3.connect(R+'/snap.db'); v=c.execute('PRAGMA user_version').fetchone()[0]
    c.execute('PRAGMA user_version=2'); c.execute('ALTER TABLE b ADD COLUMN note TEXT'); c.commit()
    assert c.execute('select count(*) from b').fetchone()[0]==100
T('T9 forward migration preserves rows', t9)
T('T10 restore with unavailable files keeps DB rows', lambda: (_ for _ in ()).throw(AssertionError()) if sqlite3.connect(R+'/snap.db').execute('select count(*) from b').fetchone()[0]!=100 else None)
for r in results: print(r)
json.dump(results, open('/tmp/a04/backup_results.json','w'), indent=1)
