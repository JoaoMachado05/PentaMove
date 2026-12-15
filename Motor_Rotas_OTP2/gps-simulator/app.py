"""PentaMove: API + mapa de posições SIMULADAS com os 8 GTFS da pasta data."""
import fnmatch
import os
import time
from datetime import datetime
from pathlib import Path

from fastapi import FastAPI, HTTPException, Query
from fastapi.responses import FileResponse, Response

from gtfs_sim import LISBON, RailSimulation, Simulation

GTFS_DIR = Path(os.getenv("GTFS_DIR", "/app/gtfs"))
STATIC = Path(__file__).parent / "static"

# Cada feed é separado para preservar o GTFS feedId ao comunicar com o OTP2.
FEEDS = (
    ("tub", "TUB · Braga", "tub_calendarios_*.zip", "#1479b8"),
    ("tuba", "TUBA · Barcelos", "11_gtfs_bcl_*.zip", "#cd6c2d"),
    ("mobiave", "MobiAve · Famalicão", "opengtfs_famalicao_*.zip", "#8e58ad"),
    ("guimabus", "Guimabus · Guimarães", "xi_gmr_gtfs_*.zip", "#2d9f71"),
    ("ave", "Ave Mobilidade", "gtfs_ave_*.zip", "#d19b29"),
    ("cavado_l1", "Mov Cávado · L1", "gtfs_cav_9.*_l1.zip", "#b84c6f"),
    ("cavado_l2", "Transdev/Avic Cávado · L2", "gtfs_cav_v*_l2.zip", "#4970c5"),
    ("cp", "CP · Comboios de Portugal", "gtfs_CP.zip", "#485260"),
)

app = FastAPI(
    title="PentaMove GPS Simulator — Multioperador", version="2.0.0",
    description="Posições VIRTUAIS calculadas a partir de GTFS estático. Não é GPS real."
)
engines = {}
problems = []
for oid, label, filename_pattern, color in FEEDS:
    candidates = sorted((f for f in GTFS_DIR.glob("*.zip") if fnmatch.fnmatch(f.name.lower(), filename_pattern.lower())),
                        key=lambda f: f.stat().st_mtime, reverse=True)
    if not candidates:
        problems.append(f"Não encontrado: {filename_pattern}")
        continue
    try:
        engine_class = RailSimulation if oid == "cp" else Simulation
        engines[oid] = engine_class(candidates[0], oid, label, color)
    except Exception as exc:
        problems.append(f"{oid}: {type(exc).__name__}: {exc}")


def instant_at(value):
    if not value:
        return datetime.now(LISBON)
    try:
        d = datetime.fromisoformat(value)
        return (d.replace(tzinfo=LISBON) if d.tzinfo is None else d).astimezone(LISBON)
    except ValueError as exc:
        raise HTTPException(422, detail="Data inválida. Usa AAAA-MM-DDTHH:MM:SS") from exc


def get_engine(operator_id):
    if operator_id not in engines:
        raise HTTPException(404, detail=f"Operador desconhecido ou sem GTFS: {operator_id}")
    return engines[operator_id]


@app.get("/", include_in_schema=False)
def home():
    return FileResponse(STATIC / "index.html")


@app.get("/api/health")
def health():
    return {
        "status": "ok" if engines else "sem_feeds", "simulation": True,
        "operators": len(engines), "feeds": [e.path.name for e in engines.values()],
        "warnings": problems,
        "trips": sum(len(e.trips) for e in engines.values()),
        "shapes": sum(len(e.shapes) for e in engines.values()),
    }


@app.get("/api/operators")
def operators():
    return {"simulation": True, "operators": [
        {"id": e.operator_id, "name": e.operator_label, "color": e.color,
         "feed_file": e.path.name, "routes": e.route_catalog,
         "routes_count": len(e.routes)}
        for e in engines.values()
    ], "warnings": problems}


@app.get("/api/vehicles")
def vehicles(
    at: str | None = Query(None, description="Hora local Portugal, ISO 8601"),
    operator: str | None = Query(None, description="tub, tuba, mobiave, guimabus, ave, cavado_l1, cavado_l2, cp"),
    route_key: str | None = Query(None, description="Identificador composto operador:route_id"),
):
    instant = instant_at(at)
    if operator and operator not in engines:
        raise HTTPException(404, detail="Operador não disponível")
    route_operator, route_id = None, None
    if route_key:
        route_operator, sep, route_id = route_key.partition(":")
        if not sep or not route_operator or not route_id or route_operator not in engines:
            raise HTTPException(422, detail="route_key inválido")
        if operator and operator != route_operator:
            raise HTTPException(422, detail="Linha não corresponde ao operador")
    selected = [engines[operator]] if operator else list(engines.values())
    if route_operator:
        selected = [engines[route_operator]]
    result = []
    for engine in selected:
        result.extend(engine.vehicles(instant, route_id=route_id if route_operator else None))
    return {
        "simulation": True, "source": "GTFS estático — posições estimadas, NÃO GPS real",
        "timestamp": instant.isoformat(timespec="seconds"), "total": len(result),
        "operators": len(selected), "operatorIds": [e.operator_id for e in selected], "vehicles": result,
    }


@app.get("/api/shape/{operator_id}/{trip_id}")
def shape(operator_id: str, trip_id: str):
    coordinates = get_engine(operator_id).shape(trip_id)
    if coordinates is None:
        raise HTTPException(404, detail="Trip/shape não encontrado")
    result = {"operator_id": operator_id, "trip_id": trip_id, "coordinates": coordinates}
    if operator_id == "cp":
        result["geometry_approximate"] = trip_id in get_engine(operator_id).approximate_trips
    return result


@app.get("/api/shape/{trip_id}")
def old_shape(trip_id: str):
    return shape("tub", trip_id)


def make_vehicle_feed(operator_id):
    from google.transit import gtfs_realtime_pb2

    engine = get_engine(operator_id)
    instant = datetime.now(LISBON)
    timestamp = int(time.time())
    feed = gtfs_realtime_pb2.FeedMessage()
    feed.header.gtfs_realtime_version = "2.0"
    feed.header.incrementality = gtfs_realtime_pb2.FeedHeader.FULL_DATASET
    feed.header.timestamp = timestamp
    for v in engine.vehicles(instant):
        entity = feed.entity.add()
        entity.id = v["vehicle_id"]
        entity.vehicle.trip.trip_id = v["trip_id"]
        entity.vehicle.trip.route_id = v["route_id"]
        entity.vehicle.trip.start_date = v["service_date"]
        entity.vehicle.trip.start_time = v["start_time"]
        entity.vehicle.vehicle.id = v["vehicle_id"]
        entity.vehicle.vehicle.label = f"{engine.operator_label} · {v['route']} (SIMULADO)"
        entity.vehicle.position.latitude = v["lat"]
        entity.vehicle.position.longitude = v["lon"]
        entity.vehicle.position.bearing = v["bearing"]
        entity.vehicle.position.speed = v["speed_mps"]
        entity.vehicle.timestamp = timestamp
    return Response(content=feed.SerializeToString(), media_type="application/x-protobuf",
                    headers={"Cache-Control": "no-store", "X-Simulation": "GTFS-static"})


@app.get("/gtfs-rt/{operator_id}/vehicle-positions.pb")
def gtfs_rt(operator_id: str):
    return make_vehicle_feed(operator_id)


@app.get("/gtfs-rt/vehicle-positions.pb")
def legacy_gtfs_rt():
    """Compatibilidade com o endpoint anterior (apenas TUB)."""
    return make_vehicle_feed("tub")
