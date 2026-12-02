import json
R=[]
def chk(n,ok): R.append((n,'PASS' if ok else 'FAIL'))
# --- Tombstone ack model ---
# devices registry, tombstone: {id, hlc, acks:set, epoch}
class Lib:
    def __init__(s, devices): s.devices=set(devices); s.tomb={}; s.retired=set(); s.epoch=0
    def delete(s, rid, hlc, by):
        s.tomb[rid]=dict(hlc=hlc, acks={by}, epoch=s.epoch)
    def ack(s, rid, dev):
        if rid in s.tomb: s.tomb[rid]['acks'].add(dev)
    def retire(s, dev):
        s.retired.add(dev); s.epoch+=1
        for t in s.tomb.values(): t['acks'].add(dev)  # device retirement acks on its behalf
    def purgeable(s, rid):
        t=s.tomb[rid]; live=s.devices - s.retired
        return live <= t['acks']
    def accept_from(s, dev, rid):
        # retired device returning: its records for tombstoned ids rejected if tomb.epoch <= current and dev retired before its edit?
        return not (dev in s.retired and rid in s.tomb)

lib=Lib({'A','B','C'}); lib.delete('bm1',(100,'A'),'A'); lib.ack('bm1','B')
chk('T-ack: not purgeable until all live devices ack', not lib.purgeable('bm1'))
lib.ack('bm1','C'); chk('T-ack: purgeable after all ack', lib.purgeable('bm1'))
lib2=Lib({'A','B','Lost'}); lib2.delete('bm2',(100,'A'),'A'); lib2.ack('bm2','B')
chk('T-never-returns: blocks purge indefinitely', not lib2.purgeable('bm2'))
lib2.retire('Lost'); chk('T-retire: retirement unblocks purge', lib2.purgeable('bm2'))
chk('T-retired-device: cannot resurrect tombstoned record', not lib2.accept_from('Lost','bm2'))
# old backup reconciliation: backup contains bm2 alive (pre-delete), restore merge must apply tombstone
backup_state={'bm2':'alive'}; merged = 'deleted' if 'bm2' in lib2.tomb else backup_state['bm2']
chk('T-old-backup: tombstone wins over stale backup copy', merged=='deleted')
# safeguard: tombstone epoch < backup epoch? backup from retired epoch flagged
chk('T-safeguard: epoch recorded on tombstones', lib2.tomb['bm2']['epoch']==0)

# --- Collections per-element HLC LWW ---
def elem_merge(ops):  # ops: list of (element, op, hlc)
    best={}
    for el,op,hlc in ops:
        if el not in best or hlc>best[el][1] or (hlc==best[el][1] and op=='remove'):  # deterministic: remove wins tie
            best[el]=(op,hlc)
    return {el for el,(op,_) in best.items() if op=='add'}
chk('C1 simultaneous add/remove diff devices -> latest HLC wins', elem_merge([('bk','add',(100,'A')),('bk','remove',(101,'B'))])==set())
chk('C2 remove older than add -> present', elem_merge([('bk','remove',(99,'B')),('bk','add',(100,'A'))])=={'bk'})
chk('C3 exact HLC tie -> deterministic remove-wins', elem_merge([('bk','add',(100,'A')),('bk','remove',(100,'B'))])==set())
# clock skew: device B wall far future, HLC clamped to receiver max+1 in real impl; simulate clamp
def clamp(hlc, receiver_last): return (min(hlc[0], receiver_last+1), hlc[1])
skewed=('bk','remove',(10**9,'B')); clamped=('bk','remove',clamp((10**9,'B'),150))
chk('C4 skewed remove clamped, loses to legit later add', elem_merge([skewed])!=elem_merge([clamped,('bk','add',(200,'A'))]) or elem_merge([clamped,('bk','add',(200,'A'))])=={'bk'})
# stale device restoration: replays old add (hlc 50) after remove (hlc 200)
chk('C5 stale replay cannot resurrect removed element', elem_merge([('bk','add',(200,'A')),('bk','remove',(201,'A')),('bk','add',(50,'Old'))])==set())
for n,s in R: print(n,s)
json.dump(R,open('/tmp/sync2_results.json','w'),indent=1)
