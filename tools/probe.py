"""Sonde 2 : flux GTFS NewTripId + GTFS-RT, focalisée sur le tram-train."""
import csv, io, time, urllib.request, zipfile
from collections import Counter

def get(url, timeout=300):
    req = urllib.request.Request(url, headers={"User-Agent": "tramtrain-probe"})
    t = time.time()
    with urllib.request.urlopen(req, timeout=timeout) as r:
        data = r.read()
        print(f"GET {url} -> {r.status} {len(data)} octets en {time.time()-t:.1f}s")
        return data

z = zipfile.ZipFile(io.BytesIO(get("https://eu.ftp.opendatasoft.com/sncf/plandata/Export_OpenData_SNCF_GTFS_NewTripId.zip")))
for i in z.infolist(): print("  fichier", i.filename, i.file_size)
def rows(name): return csv.DictReader(io.TextIOWrapper(z.open(name), "utf-8-sig"))
print("en-têtes:", {n: next(csv.reader(io.TextIOWrapper(z.open(n), "utf-8-sig"))) for n in z.namelist()})
for r in rows("feed_info.txt"): print("feed_info", r)

stops = {}
for r in rows("stops.txt"):
    if "TramTrain" in r["stop_id"] or "Chapelle" in r["stop_name"] and r["stop_lon"].startswith("-1.5"):
        stops[r["stop_id"]] = r
        print("  arrêt", r["stop_id"], "|", r["stop_name"], "|", r.get("parent_station"))
tt = {s for s in stops if "TramTrain" in s}
trips = {}
for r in rows("stop_times.txt"):
    if r["stop_id"] in tt:
        trips.setdefault(r["trip_id"], []).append(r)
print("trips tram-train:", len(trips))
for t, v in list(trips.items())[:2]:
    print(" trip", t)
    for x in sorted(v, key=lambda x: int(x["stop_sequence"])): print("    ", dict(x))
tr = {r["trip_id"]: r for r in rows("trips.txt") if r["trip_id"] in trips}
print("  trips.txt:", list(tr.values())[:3])
routes = Counter(r["route_id"] for r in tr.values())
for r in rows("routes.txt"):
    if r["route_id"] in routes: print("  route", routes[r["route_id"]], r)
services = {r["service_id"] for r in tr.values()}
names = z.namelist()
for n in ("calendar.txt", "calendar_dates.txt"):
    if n in names:
        c = [r for r in rows(n) if r["service_id"] in services]
        print(f"  {n} pour la ligne:", len(c), c[:3])
        if n == "calendar_dates.txt":
            print("   dates min/max", min(r["date"] for r in c), max(r["date"] for r in c))

from google.transit import gtfs_realtime_pb2
f = gtfs_realtime_pb2.FeedMessage()
f.ParseFromString(get("https://proxy.transport.data.gouv.fr/resource/sncf-gtfs-rt-trip-updates"))
print("RT entités", len(f.entity))
tu = [e for e in f.entity if e.HasField("trip_update")]
line = [e for e in tu if any("TramTrain" in s.stop_id for s in e.trip_update.stop_time_update)]
print("RT tram-train:", len(line), "dont trip_id présent dans le GTFS:", sum(e.trip_update.trip.trip_id in trips for e in line))
print("RT schedule_relationship:", Counter(e.trip_update.trip.schedule_relationship for e in tu))
for e in line[:3]: print(str(e)[:2500])
canc = [e for e in tu if e.trip_update.trip.schedule_relationship == 3][:1]
for e in canc: print("ANNULÉ exemple:", str(e)[:800])
skip = [e for e in tu if any(s.schedule_relationship == 1 for s in e.trip_update.stop_time_update)][:1]
for e in skip: print("SKIPPED exemple:", str(e)[:1500])

a = gtfs_realtime_pb2.FeedMessage()
a.ParseFromString(get("https://proxy.transport.data.gouv.fr/resource/sncf-gtfs-rt-service-alerts"))
al = [e for e in a.entity if e.HasField("alert")]
print("alertes:", len(al))
mine = [e for e in al if any(ie.trip.trip_id in trips or "TramTrain" in ie.stop_id for ie in e.alert.informed_entity)]
print("alertes tram-train:", len(mine))
for e in (mine or al)[:2]: print(str(e)[:1500])
