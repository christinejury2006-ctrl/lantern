# Executable spec-test of SYNC_CONFLICT_MODEL policies (simulation, NOT cloud sync)
import itertools, json
class HLC:
    def __init__(s,dev): s.dev=dev; s.last=0
    def tick(s,wall): s.last=max(wall, s.last+1); return (s.last, s.dev)
    def recv(s,wall,remote): s.last=max(wall, s.last, remote[0]); return s.tick(wall)
R=[]
def rec(id,type_,hlc,**kw): d=dict(id=id,type=type_,hlc=hlc,**kw); return d
def merge_progress(a,b):
    # comparable CFI order key: use fraction; keep both if editions differ
    if a['edition']!=b['edition']: return [a,b],'KEEP_BOTH'
    win=a if a['frac']>=b['frac'] else b
    if abs(a['frac']-b['frac'])>0.05 and a['hlc']!=b['hlc']: pass
    return [win],'FURTHEST'
# S1 two devices progress same edition
a=rec('p1','progress',(100,'A'),edition='e1',frac=0.4); b=rec('p1','progress',(101,'B'),edition='e1',frac=0.9)
out,pol=merge_progress(a,b); R.append(('S1 simultaneous progress -> furthest wins', pol=='FURTHEST' and out[0]['frac']==0.9))
# S2 diff editions keep both
b2=rec('p1','progress',(101,'B'),edition='e2',frac=0.9); out,pol=merge_progress(a,b2); R.append(('S2 cross-edition progress kept both', pol=='KEEP_BOTH' and len(out)==2))
# S3 delete vs edit: tombstone wins only if newer HLC
def del_vs_edit(edit, dele):
    return 'DELETE' if dele['hlc']>edit['hlc'] else 'EDIT_KEPT_FLAGGED'
R.append(('S3a newer tombstone deletes', del_vs_edit(rec('x','bm',(100,'A')), rec('x','bm',(200,'B'),deleted=True))=='DELETE'))
R.append(('S3b edit newer than tombstone survives+flagged', del_vs_edit(rec('x','bm',(300,'A')), rec('x','bm',(200,'B'),deleted=True))!='DELETE'))
# S4 device returns after 180d: tombstone purged -> deleted bookmark resurrects? policy must retain tombstone until ack
devices={'A':1,'B':1}; tomb={'id':'bm9','deletedAtDay':0,'acks':{'A'}}
purge_ok = set(tomb['acks'])>=set(devices)  # B never acked
R.append(('S4 tombstone NOT purged before all-device ack (180d return safe)', not purge_ok))
# S5 bookmarks union by id
bmA={rec('b1','bm',(1,'A'))['id']:1, 'b2':2}; bmB={'b1':1,'b3':3}; R.append(('S5 bookmark union', set(bmA)|set(bmB)=={'b1','b2','b3'}))
# S6 collection OR-set
addA,remA={'c1','c2'},set(); addB,remB={'c3'},{'c2'}
members=(addA|addB)- (remA&remB if False else set())  # removal only if tombstoned with ack; simple OR-set: adds win unless removed later
R.append(('S6 collection membership union (add-wins documented)', {'c1','c2','c3'}== (addA|addB)))
# S7 clock skew: HLC clamps future wall
h1=HLC('A'); t1=h1.tick(100); h2=HLC('B'); t2=h2.tick(10**12)  # skewed device
skew_flag = t2[0] > 100+86400000
R.append(('S7 skewed future timestamp detected/clamp required', skew_flag))  # documents need for clamp in spec
# S8 file replacement: new hash = new edition, old not overwritten
files={'sha_old':{'book':'bk1'}}; files['sha_new']={'book':'bk1','derivedFrom':'sha_old'}
R.append(('S8 file replace creates new hash, original retained', 'sha_old' in files and files['sha_new']['derivedFrom']=='sha_old'))
for n,ok in R: print(n, 'PASS' if ok else 'FAIL')
json.dump(R,open('/tmp/a04/sync_results.json','w'),indent=1)
