import sqlite3,time,hashlib,json,os,zlib,resource,random
random.seed(11)
out=[]
for N in (10000,25000,50000,100000):
    p=f'/tmp/a04/s{N}.db'
    if os.path.exists(p): os.remove(p)
    db=sqlite3.connect(p); t=time.time()
    db.executescript("CREATE TABLE b(id INTEGER PRIMARY KEY,title TEXT,author TEXT,series TEXT,fmt TEXT,descr TEXT,tags TEXT,year INT,sha TEXT,size INT); CREATE VIRTUAL TABLE f USING fts5(title,author,series,descr,tags,content=b,content_rowid=id);")
    rows=[]
    for i in range(N):
        rows.append((i,f"{'Long '* (i%5)}Title {i%20000} & Sub {i%97}",f"Author {i%3000}",f"Series {i%1000}" if i%3==0 else "",random.choice(['epub','pdf','mobi','cbz','m4b']),"Desc "*(i%40),",".join(f"t{j}" for j in range(i%8)),1950+i%76,hashlib.sha256(str(i).encode()).hexdigest(), random.randint(300_000,80_000_000)))
    db.executemany("INSERT INTO b VALUES (?,?,?,?,?,?,?,?,?,?)",rows); db.commit(); ins=time.time()-t
    t=time.time(); db.execute("INSERT INTO f(f) VALUES('rebuild')"); db.commit(); fts=time.time()-t
    t=time.time()
    for q in ['Title 123','Author 45','Series 9','Subtitle 7','t3']*20: db.execute("SELECT count(*) FROM f WHERE f MATCH ?",(q,)).fetchone()
    srch=(time.time()-t)
    t=time.time(); db.execute("SELECT sha,count(*) FROM b GROUP BY sha HAVING count(*)>1").fetchall(); dup=time.time()-t
    sz=os.path.getsize(p); t=time.time(); raw=open(p,'rb').read(); comp=zlib.compress(raw,6); ex=time.time()-t
    t=time.time(); d2=sqlite3.connect(':memory:'); d2.deserialize(zlib.decompress(comp)); cnt=d2.execute('select count(*) from b').fetchone()[0]; imp=time.time()-t
    mem=resource.getrusage(resource.RUSAGE_SELF).ru_maxrss//1024
    out.append(dict(N=N,import_s=round(ins,2),fts_s=round(fts,2),search100_ms=round(srch*1000,1),dup_s=round(dup,3),db_mb=round(sz/1e6,1),zip_mb=round(len(comp)/1e6,1),export_s=round(ex,2),restore_s=round(imp,2),rows=cnt,peak_rss_mb=mem))
    print(out[-1]); os.remove(p)
json.dump(out,open('/tmp/a04/scale.json','w'),indent=1)
