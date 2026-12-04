#!/usr/bin/env bash
set -euo pipefail

# Requer curl e osmium-tool instalados no computador (Linux, macOS ou WSL2).
command -v curl >/dev/null || { echo 'Falta curl'; exit 1; }
command -v osmium >/dev/null || { echo 'Falta osmium-tool'; exit 1; }
mkdir -p data

# Recorte com margem das coordenadas efetivamente encontradas nas paragens dos 7 GTFS.
# BBox: oeste, sul, este, norte.
if [ ! -f data/portugal-latest.osm.pbf ]; then
  curl --fail --location --retry 3 \
    'https://download.geofabrik.de/europe/portugal-latest.osm.pbf' \
    -o data/portugal-latest.osm.pbf
fi
osmium extract \
  --bbox=-8.95,41.10,-7.65,41.93 \
  --strategy=complete_ways \
  data/portugal-latest.osm.pbf \
  -o data/noroeste-portugal.osm.pbf \
  --overwrite

echo 'OSM criado: data/noroeste-portugal.osm.pbf'
echo 'Pode apagar data/portugal-latest.osm.pbf para libertar espaco.'
