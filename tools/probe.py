"""Sonde des flux publics SNCF (exécutée sur GitHub Actions)."""
import csv, io, json, sys, time, unicodedata, urllib.request, zipfile

def get(url, timeout=120):
    req = urllib.request.Request(url, headers={"User-Agent": "tramtrain-probe"})
    t = time.time()
    with urllib.request.urlopen(req, timeout=timeout) as r:
        data = r.read()
        print(f"GET {url} -> {r.status} {len(data)} octets en {time.time()-t:.1f}s final={r.geturl()}")
        return data

def norm(s):
    s = unicodedata.normalize("NFD", s).encode("ascii", "ignore").decode().lower()
    return s.replace("-", " ")

print("=== Jeux de données transport.data.gouv.fr ===")
try:
    ds = json.loads(get("https://transport.data.gouv.fr/api/datasets"))
    for d in ds:
        title = d.get("title", "")
        if "sncf" in norm(title) or "ter" in norm(title).split():
            print("#", d.get("id"), "|", title, "|", d.get("slug"))
            for r in d.get("resources", []):
                print("   -", r.get("format"), "|", r.get("title"), "|", r.get("original_url") or r.get("url"))
except Exception as e:
    print("ERREUR api", e)

NAMES = ["nantes", "chapelle sur erdre centre", "haluchere", "babiniere", "chapelle aulnay",
         "erdre active", "suce sur erdre", "nort sur erdre", "abbaretz", "isse", "chateaubriant"]
CANDIDATES = [
    "https://eu.ftp.opendatasoft.com/sncf/gtfs/export-ter-gtfs-last.zip",
    "https://eu.ftp.opendatasoft.com/sncf/plandata/export-ter-gtfs-last.zip",
    "https://eu.ftp.opendatasoft.com/sncf/plandata/Export_OpenData_SNCF_GTFS_NewTripId.zip",
]
gtfs = None
for u in CANDIDATES:
    try:
        gtfs = get(u, 300); break
    except Exception as e:
        print("ERREUR", u, e)
if gtfs:
    z = zipfile.ZipFile(io.BytesIO(gtfs))
    for i in z.infolist(): print("  fichier", i.filename, i.file_size)
    def rows(name):
        return csv.DictReader(io.TextIOWrapper(z.open(name), "utf-8-sig"))
    stops = {}
    for r in rows("stops.txt"):
        n = norm(r["stop_name"])
        if any(k in n for k in NAMES):
            stops[r["stop_id"]] = r
            print("  arrêt", r)
    chat = {s for s, r in stops.items() if "chateaubriant" in norm(r["stop_name"])}
    chap = {s for s, r in stops.items() if "chapelle sur erdre centre" in norm(r["stop_name"])}
    trips_by = {}
    for r in rows("stop_times.txt"):
        if r["stop_id"] in stops:
            trips_by.setdefault(r["trip_id"], []).append(r)
    line = {t: v for t, v in trips_by.items() if any(x["stop_id"] in chap for x in v)}
    print("trajets passant par La Chapelle Centre:", len(line))
    for t, v in list(line.items())[:3]:
        print(" trip", t)
        for x in sorted(v, key=lambda x: int(x["stop_sequence"])): print("    ", x)
    tr = {r["trip_id"]: r for r in rows("trips.txt") if r["trip_id"] in line}
    print("  exemples trips.txt:", list(tr.values())[:3])
    routes = {r["route_id"] for r in tr.values()}
    for r in rows("routes.txt"):
        if r["route_id"] in routes: print("  route", r)
    names = z.namelist()
    services = {r["service_id"] for r in tr.values()}
    if "calendar.txt" in names:
        c = [r for r in rows("calendar.txt") if r["service_id"] in services]
        print("  calendar.txt lignes pour la ligne:", len(c), c[:2])
    if "calendar_dates.txt" in names:
        c = [r for r in rows("calendar_dates.txt") if r["service_id"] in services]
        print("  calendar_dates lignes pour la ligne:", len(c), c[:3])
    line_trip_ids = set(line)
else:
    line_trip_ids = set()

print("=== GTFS-RT ===")
from google.transit import gtfs_realtime_pb2
for u in ["https://proxy.transport.data.gouv.fr/resource/sncf-ter-gtfs-rt-trip-updates",
          "https://proxy.transport.data.gouv.fr/resource/sncf-gtfs-rt-trip-updates",
          "https://proxy.transport.data.gouv.fr/resource/sncf-gtfs-rt-service-alerts",
          "https://proxy.transport.data.gouv.fr/resource/sncf-all-gtfs-rt-trip-updates"]:
    try:
        data = get(u)
        f = gtfs_realtime_pb2.FeedMessage(); f.ParseFromString(data)
        print("  entités:", len(f.entity), "horodatage:", f.header.timestamp)
        hits = [e for e in f.entity if e.HasField("trip_update") and e.trip_update.trip.trip_id in line_trip_ids]
        print("  correspondances exactes avec la ligne:", len(hits))
        sample = hits[:2] or [e for e in f.entity if e.HasField("trip_update")][:2]
        for e in sample: print(str(e)[:1500])
        alerts = [e for e in f.entity if e.HasField("alert")][:2]
        for e in alerts: print(str(e)[:1500])
    except Exception as e:
        print("ERREUR", u, e)
