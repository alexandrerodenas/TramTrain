"""Sonde 3 : API Train Nomade pour le tram-train, comparée au GTFS-RT SNCF."""
import gzip, json, time, urllib.request

def get(url):
    req = urllib.request.Request(url, headers={"User-Agent": "TramTrain-perso (sonde)", "Accept-Encoding": "gzip"})
    t = time.time()
    with urllib.request.urlopen(req, timeout=60) as r:
        raw = r.read()
        enc = r.headers.get("Content-Encoding")
        data = gzip.decompress(raw) if enc == "gzip" else raw
        print(f"GET {url} -> {r.status} transféré {len(raw)} o (décompressé {len(data)} o, {enc}) en {time.time()-t:.1f}s ETag={r.headers.get('ETag')}")
        return data

for u in ["https://proxy.transport.data.gouv.fr/resource/sncf-gtfs-rt-trip-updates",
          "https://proxy.transport.data.gouv.fr/resource/sncf-gtfs-rt-service-alerts"]:
    get(u)

d = json.loads(get("https://api.trainnomade.fr/gare/87481564,87481002.json"))
print("clés:", list(d.keys()))
for k, v in d.items():
    if k != "passages": print(k, "=", json.dumps(v, ensure_ascii=False)[:600])
ps = d.get("passages", [])
print("passages:", len(ps))
cats = {}
for p in ps: cats[p.get("pr")] = cats.get(p.get("pr"), 0) + 1
print("catégories:", cats)
for p in [p for p in ps if p.get("pr") == "tramTrain"][:15]: print("  ", json.dumps(p, ensure_ascii=False))
for p in ps[:5]: print(" ex:", json.dumps(p, ensure_ascii=False))

s = json.loads(get("https://api.trainnomade.fr/sncf.json"))
tt = {n: t for n, t in s["trains"].items() if t.get("p") == "tramTrain"}
print("sncf.json:", s.get("nb_trains"), "trains, tram-train:", len(tt), "perime_apres", s.get("perime_apres"))
for n, t in list(tt.items())[:4]: print("  ", n, json.dumps(t, ensure_ascii=False)[:700])
