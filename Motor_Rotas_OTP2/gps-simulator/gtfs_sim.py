"""Simulação multioperador, sem GPS real. GTFS lido em modo leitura de ZIPs.

Os identificadores GTFS mantêm-se originais dentro de cada feed. Os IDs apresentados
na interface são identificados por um prefixo para não colidir entre operadores.
"""
import bisect
import csv
import io
import math
from array import array
from collections import defaultdict
from datetime import timedelta
from functools import lru_cache
from pathlib import Path
from zipfile import ZipFile
from zoneinfo import ZoneInfo

LISBON = ZoneInfo("Europe/Lisbon")
EARTH_RADIUS_M = 6371000.0


def rows(z, filename):
    """Lê CSV de ZIP sem descompactar/copiar GTFS para o disco."""
    if filename not in z.namelist():
        return
    with z.open(filename) as raw:
        yield from csv.DictReader(io.TextIOWrapper(raw, encoding="utf-8-sig", newline=""))


def seconds(value):
    hh, mm, ss = (int(part) for part in value.split(":"))
    return hh * 3600 + mm * 60 + ss


def distance_m(lat1, lon1, lat2, lon2):
    a1, a2 = math.radians(lat1), math.radians(lat2)
    dlat, dlon = a2 - a1, math.radians(lon2 - lon1)
    h = math.sin(dlat / 2) ** 2 + math.cos(a1) * math.cos(a2) * math.sin(dlon / 2) ** 2
    return 2 * EARTH_RADIUS_M * math.atan2(math.sqrt(h), math.sqrt(max(0, 1 - h)))


def bearing_deg(a, b):
    lat1, lon1 = math.radians(a[0]), math.radians(a[1])
    lat2, lon2 = math.radians(b[0]), math.radians(b[1])
    dlon = lon2 - lon1
    y = math.sin(dlon) * math.cos(lat2)
    x = math.cos(lat1) * math.sin(lat2) - math.sin(lat1) * math.cos(lat2) * math.cos(dlon)
    return (math.degrees(math.atan2(y, x)) + 360) % 360


def nice_color(raw, fallback):
    raw = (raw or "").strip().lstrip("#")
    return "#" + raw if len(raw) == 6 and all(c in "0123456789abcdefABCDEF" for c in raw) else fallback


class Simulation:
    allow_missing_shapes = False

    def __init__(self, path, operator_id, operator_label, color):
        self.path = Path(path)
        self.operator_id = operator_id
        self.operator_label = operator_label
        self.color = color
        self._day_cache = {}
        if not self.path.is_file():
            raise FileNotFoundError(str(self.path))

        with ZipFile(self.path) as z:
            names = set(z.namelist())
            required = {"agency.txt", "routes.txt", "trips.txt", "stop_times.txt", "stops.txt", "shapes.txt"}
            if self.allow_missing_shapes:
                required.remove("shapes.txt")
            missing = required - names
            if missing:
                raise ValueError(f"GTFS incompleto ({self.path.name}): {', '.join(sorted(missing))}")
            self.agencies = {a.get("agency_id", ""): a.get("agency_name", "") for a in rows(z, "agency.txt")}
            self.routes = {r["route_id"]: r for r in rows(z, "routes.txt")}
            self.trips = {r["trip_id"]: r for r in rows(z, "trips.txt")}
            self.stops = {
                r["stop_id"]: (float(r["stop_lat"]), float(r["stop_lon"]))
                for r in rows(z, "stops.txt") if r.get("stop_lat") and r.get("stop_lon")
            }
            self.calendar = {r["service_id"]: r for r in rows(z, "calendar.txt")}
            self.exceptions = defaultdict(dict)
            for r in rows(z, "calendar_dates.txt"):
                self.exceptions[r["date"]][r["service_id"]] = r["exception_type"] == "1"

            # Os GTFS fornecidos têm shapes.txt agrupado por shape_id. Arrays compactos
            # evitam colocar milhões de pares de floats em tuplos Python pesados.
            self.shapes = {}
            current_id = None
            entries = []
            for r in rows(z, "shapes.txt"):
                sid = r["shape_id"]
                if sid != current_id:
                    if current_id is not None:
                        self.shapes[current_id] = self._make_shape(entries)
                    current_id = sid
                    entries = []
                try:
                    entries.append((int(r["shape_pt_sequence"]), float(r["shape_pt_lat"]),
                                    float(r["shape_pt_lon"]), r.get("shape_dist_traveled", "")))
                except (ValueError, KeyError):
                    continue
            if current_id is not None:
                self.shapes[current_id] = self._make_shape(entries)

            times = defaultdict(list)
            for r in rows(z, "stop_times.txt"):
                if r.get("trip_id") not in self.trips or r.get("stop_id") not in self.stops:
                    continue
                if not r.get("arrival_time") or not r.get("departure_time"):
                    continue
                try:
                    d = float(r["shape_dist_traveled"]) if r.get("shape_dist_traveled") else None
                    times[r["trip_id"]].append((int(r["stop_sequence"]),
                        seconds(r["arrival_time"]), seconds(r["departure_time"]), r["stop_id"], d))
                except (ValueError, KeyError):
                    continue
            self.times = {}
            for tid, timetable in times.items():
                timetable.sort(key=lambda t: t[0])
                if len(timetable) > 1 and timetable[-1][1] > timetable[0][2]:
                    self.times[tid] = timetable

        self.route_catalog = sorted(({
            "route_id": rid,
            "route_key": f"{operator_id}:{rid}",
            "short_name": r.get("route_short_name") or rid,
            "long_name": r.get("route_long_name", ""),
        } for rid, r in self.routes.items()),
        key=lambda r: (r["short_name"].casefold(), r["route_id"]))

    @staticmethod
    def _make_shape(entries):
        entries.sort(key=lambda r: r[0])
        coords = array("d")  # lat,lon,lat,lon,...
        cumulative = array("d")
        external = array("d")
        prev = None
        total = 0.0
        usable_external = True
        for _, lat, lon, rawdist in entries:
            if prev:
                total += distance_m(prev[0], prev[1], lat, lon)
            coords.extend((lat, lon))
            cumulative.append(total)
            if rawdist:
                try:
                    external.append(float(rawdist))
                except ValueError:
                    usable_external = False
            else:
                usable_external = False
            prev = (lat, lon)
        if len(coords) < 2:
            return (coords, cumulative, None)
        if not usable_external or len(external) != len(cumulative) or external[-1] <= external[0]:
            external = None
        elif any(external[i] + 1e-6 < external[i - 1] for i in range(1, len(external))):
            external = None
        return (coords, cumulative, external)

    def active_services(self, day):
        key = day.strftime("%Y%m%d")
        weekday = ("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday")[day.weekday()]
        services = {
            sid for sid, cal in self.calendar.items()
            if cal.get("start_date", "") <= key <= cal.get("end_date", "") and cal.get(weekday) == "1"
        }
        for sid, enabled in self.exceptions.get(key, {}).items():
            (services.add if enabled else services.discard)(sid)
        return services

    def day_index(self, day):
        key = day.isoformat()
        if key not in self._day_cache:
            services = self.active_services(day)
            entries = []
            for tid, trip in self.trips.items():
                if (trip.get("service_id") not in services or tid not in self.times
                        or trip.get("shape_id") not in self.shapes):
                    continue
                first, last = self.times[tid][0], self.times[tid][-1]
                entries.append((first[2], last[1], tid))
            entries.sort()
            self._day_cache[key] = (entries, [r[0] for r in entries])
            if len(self._day_cache) > 8:
                self._day_cache.pop(next(iter(self._day_cache)))
        return self._day_cache[key]

    @lru_cache(maxsize=15000)
    def stop_progress(self, tid):
        trip = self.trips[tid]
        coords, distances, ext = self.shapes[trip["shape_id"]]
        records = self.times[tid]
        if ext is not None:
            values = [rec[4] for rec in records]
            if (all(v is not None for v in values)
                and all(values[i] <= values[i + 1] + 1e-6 for i in range(len(values) - 1))
                and values[0] >= ext[0] - 0.01 and values[-1] <= ext[-1] + 0.01):
                progress = []
                for v in values:
                    j = bisect.bisect_right(ext, v) - 1
                    j = max(0, min(j, len(ext) - 2))
                    span = ext[j + 1] - ext[j]
                    f = 0 if span <= 0 else max(0, min(1, (v - ext[j]) / span))
                    progress.append(distances[j] + f * (distances[j + 1] - distances[j]))
                return progress

        # Fallback rápido para GTFS sem distâncias nas paragens, ou distâncias
        # inconsistentes: procura a geometria mais próxima numa grelha espacial.
        # Os shapes fornecidos são densos; o ponto mais próximo é uma boa
        # aproximação da posição da paragem para uma demonstração visual.
        spatial = self._spatial_index(trip["shape_id"])
        progress = []
        previous = 0.0
        for _, arr, dep, stop_id, _ in records:
            lat, lon = self.stops[stop_id]
            cell_y = math.floor(lat * 200)
            cell_x = math.floor(lon * 200)
            cos_lat = math.cos(math.radians(lat))
            best_error = float("inf")
            best_progress = previous
            found = False
            for radius in (0, 1, 2, 3, 5, 8):
                for dy in range(-radius, radius + 1):
                    for dx in range(-radius, radius + 1):
                        if radius and max(abs(dx), abs(dy)) != radius:
                            continue
                        for point_index in spatial.get((cell_y + dy, cell_x + dx), ()):
                            candidate = distances[point_index]
                            if candidate < previous - 1e-4:
                                continue
                            y = (coords[2 * point_index] - lat) * 111320
                            x = (coords[2 * point_index + 1] - lon) * 111320 * cos_lat
                            err = x * x + y * y
                            if err < best_error:
                                best_error = err
                                best_progress = candidate
                                found = True
                if found:
                    break
            if not found:
                # Reserva para paragens mal georreferenciadas ou feed anómalo.
                for j in range(len(distances)):
                    if distances[j] < previous - 1e-4:
                        continue
                    y = (coords[2 * j] - lat) * 111320
                    x = (coords[2 * j + 1] - lon) * 111320 * cos_lat
                    err = x * x + y * y
                    if err < best_error:
                        best_error, best_progress = err, distances[j]
            previous = max(previous, best_progress)
            progress.append(previous)
        return progress

    @lru_cache(maxsize=1500)
    def _spatial_index(self, shape_id):
        coords, distances, _ = self.shapes[shape_id]
        cells = defaultdict(list)
        for j in range(len(distances)):
            cells[(math.floor(coords[2*j] * 200),
                   math.floor(coords[2*j + 1] * 200))].append(j)
        return cells

    def point(self, tid, offset):
        stops = self.times[tid]
        progress = self.stop_progress(tid)
        position, speed = progress[0], 0.0
        for j, (_, arrival, departure, _, _) in enumerate(stops):
            if offset < departure:
                position = progress[j]
                break
            if j + 1 >= len(stops):
                position = progress[-1]
                break
            next_arrival = stops[j + 1][1]
            if offset <= next_arrival and next_arrival > departure:
                fraction = max(0, min(1, (offset - departure) / (next_arrival - departure)))
                position = progress[j] + fraction * (progress[j + 1] - progress[j])
                speed = max(0, (progress[j + 1] - progress[j]) / (next_arrival - departure))
                break
        coords, distances, _ = self.shapes[self.trips[tid]["shape_id"]]
        if len(distances) == 1:
            return coords[0], coords[1], 0.0, speed
        j = max(0, min(len(distances) - 2, bisect.bisect_right(distances, position) - 1))
        span = distances[j + 1] - distances[j]
        f = 0 if span <= 0 else max(0, min(1, (position - distances[j]) / span))
        a = coords[2 * j], coords[2 * j + 1]
        b = coords[2 * j + 2], coords[2 * j + 3]
        return a[0] + f * (b[0] - a[0]), a[1] + f * (b[1] - a[1]), bearing_deg(a, b), speed

    def vehicles(self, instant, route_id=None):
        if instant.tzinfo is None:
            instant = instant.replace(tzinfo=LISBON)
        local = instant.astimezone(LISBON)
        result = []
        for day in (local.date() - timedelta(days=1), local.date()):
            entries, starts = self.day_index(day)
            offset = (local.date() - day).days * 86400 + local.hour * 3600 + local.minute * 60 + local.second
            upto = bisect.bisect_right(starts, offset)
            for start, end, tid in entries[:upto]:
                if offset > end:
                    continue
                trip = self.trips[tid]
                if route_id is not None and trip["route_id"] != route_id:
                    continue
                lat, lon, bearing, speed = self.point(tid, offset)
                route = self.routes.get(trip["route_id"], {})
                result.append({
                    "operator_id": self.operator_id,
                    "operator": self.operator_label,
                    "color": self.color,
                    "vehicle_id": f"{self.operator_id}-{day:%Y%m%d}-{tid}",
                    "trip_id": tid,
                    "route_id": trip["route_id"],
                    "route_key": f"{self.operator_id}:{trip['route_id']}",
                    "route": route.get("route_short_name") or trip["route_id"],
                    "headsign": trip.get("trip_headsign", ""),
                    "lat": round(lat, 6), "lon": round(lon, 6),
                    "bearing": round(bearing, 1), "speed_mps": round(speed, 2),
                    "service_date": day.strftime("%Y%m%d"),
                    "start_time": f"{start // 3600:02}:{start % 3600 // 60:02}:{start % 60:02}",
                })
        return result

    def shape(self, trip_id):
        trip = self.trips.get(trip_id)
        if not trip or trip.get("shape_id") not in self.shapes:
            return None
        coords, _, _ = self.shapes[trip["shape_id"]]
        return [[round(coords[i], 6), round(coords[i + 1], 6)] for i in range(0, len(coords), 2)]


class RailSimulation(Simulation):
    """CP: quando não há shapes, aproxima o percurso pelas estações do horário.

    A geometria é exclusivamente interna; os IDs de viagens e linhas do GTFS
    mantêm-se. A velocidade é uma estimativa em linha reta, não velocidade real.
    """
    allow_missing_shapes = True

    def __init__(self, path, operator_id, operator_label, color):
        super().__init__(path, operator_id, operator_label, color)
        self.approximate_trips = set()
        by_stops = {}
        for tid, timetable in self.times.items():
            trip = self.trips[tid]
            if trip.get("shape_id") in self.shapes:
                continue
            stop_ids = tuple(record[3] for record in timetable)
            if stop_ids not in by_stops:
                sid = f"__cp_estimated_{len(by_stops)}"
                while sid in self.shapes:
                    sid += "_"
                self.shapes[sid] = self._make_shape([
                    (i, *self.stops[stop_id], "")
                    for i, stop_id in enumerate(stop_ids)
                ])
                by_stops[stop_ids] = sid
            trip["shape_id"] = by_stops[stop_ids]
            self.approximate_trips.add(tid)

    @lru_cache(maxsize=15000)
    def stop_progress(self, tid):
        if tid in self.approximate_trips:
            # Cada vértice corresponde exatamente à estação nessa sequência.
            return self.shapes[self.trips[tid]["shape_id"]][1]
        return super().stop_progress(tid)

    def point(self, tid, offset):
        # Durante a paragem (incluindo o instante da chegada), a velocidade é zero.
        if tid in self.approximate_trips:
            for _, arrival, departure, stop_id, _ in self.times[tid]:
                if arrival <= offset < departure:
                    lat, lon = self.stops[stop_id]
                    _, _, bearing, _ = super().point(tid, offset)
                    return lat, lon, bearing, 0.0
        return super().point(tid, offset)

    def vehicles(self, instant, route_id=None):
        result = super().vehicles(instant, route_id=route_id)
        for vehicle in result:
            vehicle["vehicle_type"] = "train"
            vehicle["geometry_approximate"] = vehicle["trip_id"] in self.approximate_trips
        return result
