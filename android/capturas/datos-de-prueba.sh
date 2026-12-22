#!/usr/bin/env bash
# Datos inventados para las capturas de las tiendas: una cuenta y cuatro vehículos con matrículas imposibles (las
# matrículas españolas no llevan vocales), repostajes con consumo y avisos. Nunca datos reales.
# Uso: datos-de-prueba.sh http://localhost:8080
set -euo pipefail
S="${1:?Falta la dirección del servidor}"
EMAIL="demo@example.com"
CLAVE="contrasena-de-demo-123"

pedir() { # método ruta [json]
  curl -sS --fail-with-body -X "$1" "$S$2" -H "Content-Type: application/json" ${TOKEN:+-H "Authorization: Bearer $TOKEN"} ${3:+-d "$3"}
}
dia() { date -u -d "$1" +%F; }

pedir POST /api/cuentas "{\"email\":\"$EMAIL\",\"contrasena\":\"$CLAVE\"}" >/dev/null
TOKEN=$(pedir POST /api/sesiones "{\"email\":\"$EMAIL\",\"contrasena\":\"$CLAVE\"}" | jq -r .token)

coche=$(pedir POST /api/vehiculos '{"nombre":"Coche de casa","tipo":"coche","marca":"Toyota","modelo":"Corolla","anio":2019,"combustible":"hibrido","matricula":"1234 ABC"}' | jq -r .id)
furgo=$(pedir POST /api/vehiculos '{"nombre":"Furgoneta","tipo":"furgoneta","marca":"Renault","modelo":"Kangoo","anio":2015,"combustible":"diesel","matricula":"5678 EFG"}' | jq -r .id)
moto=$(pedir POST /api/vehiculos '{"nombre":"Moto","tipo":"moto","marca":"Honda","anio":2018,"combustible":"gasolina","matricula":"9012 IOU"}' | jq -r .id)
bici=$(pedir POST /api/vehiculos '{"nombre":"Bici","tipo":"bicicleta"}' | jq -r .id)

repostar() { # vehiculo dias-atras km litros(milésimas) euros(céntimos) gasolinera
  pedir POST "/api/vehiculos/$1/registros" "{\"tipo\":\"repostaje\",\"fecha\":\"$(dia "$2 days ago")\",\"odometro\":$3,\"cantidad_milesimas\":$4,\"unidad_cantidad\":\"l\",\"importe_centimos\":$5,\"moneda\":\"EUR\",\"deposito_lleno\":true,\"proveedor\":\"$6\"}" >/dev/null
}
# Coche: siete llenos, consumo entre 4,6 y 5,4 l/100.
repostar "$coche" 84 61210 30100 4910 "Gasolinera del pueblo"
repostar "$coche" 70 61840 31500 5135 "Gasolinera del pueblo"
repostar "$coche" 56 62430 31250 5063 "Área de servicio"
repostar "$coche" 42 63050 30400 4986 "Gasolinera del pueblo"
repostar "$coche" 28 63690 33100 5395 "Gasolinera del pueblo"
repostar "$coche" 14 64320 29800 4917 "Área de servicio"
repostar "$coche" 2 64910 30900 5130 "Gasolinera del pueblo"
# Furgoneta: tres llenos.
repostar "$furgo" 60 148200 40500 6070 "Gasolinera del polígono"
repostar "$furgo" 31 148850 41200 6180 "Gasolinera del polígono"
repostar "$furgo" 5 149470 39900 5945 "Gasolinera del polígono"

pedir POST "/api/vehiculos/$coche/registros" "{\"tipo\":\"mantenimiento\",\"fecha\":\"$(dia '40 days ago')\",\"odometro\":62800,\"titulo\":\"Cambio de aceite y filtros\",\"proveedor\":\"Taller de barrio\",\"importe_centimos\":14900,\"moneda\":\"EUR\"}" >/dev/null
pedir POST "/api/vehiculos/$coche/registros" "{\"tipo\":\"gasto\",\"fecha\":\"$(dia '20 days ago')\",\"titulo\":\"Lavado\",\"importe_centimos\":1200,\"moneda\":\"EUR\"}" >/dev/null

pedir POST "/api/vehiculos/$coche/avisos" "{\"tipo\":\"itv\",\"titulo\":\"ITV\",\"proxima_fecha\":\"$(dia '+12 days')\",\"cada_meses\":24}" >/dev/null
pedir POST "/api/vehiculos/$coche/avisos" "{\"tipo\":\"mantenimiento\",\"titulo\":\"Cambio de aceite\",\"proximo_odometro\":77800,\"cada_distancia\":15000}" >/dev/null
pedir POST "/api/vehiculos/$coche/avisos" "{\"tipo\":\"seguro\",\"titulo\":\"Seguro\",\"proxima_fecha\":\"$(dia '+5 months')\",\"cada_meses\":12}" >/dev/null
pedir POST "/api/vehiculos/$furgo/avisos" "{\"tipo\":\"impuesto\",\"titulo\":\"Impuesto de circulación\",\"proxima_fecha\":\"$(dia '+3 months')\",\"cada_meses\":12}" >/dev/null
pedir POST "/api/vehiculos/$coche/avisos" "{\"tipo\":\"mantenimiento\",\"titulo\":\"Pastillas de freno\",\"proximo_odometro\":74400,\"cada_distancia\":40000}" >/dev/null
pedir POST "/api/vehiculos/$coche/avisos" "{\"tipo\":\"mantenimiento\",\"titulo\":\"Ruedas\",\"proximo_odometro\":92900,\"cada_distancia\":40000}" >/dev/null
pedir POST "/api/vehiculos/$coche/avisos" "{\"tipo\":\"mantenimiento\",\"titulo\":\"Batería\",\"proxima_fecha\":\"$(dia '+27 months')\",\"cada_meses\":48}" >/dev/null
pedir POST "/api/vehiculos/$moto/registros" "{\"tipo\":\"lectura\",\"fecha\":\"$(dia '3 days ago')\",\"odometro\":18905}" >/dev/null
pedir POST "/api/vehiculos/$moto/avisos" "{\"tipo\":\"mantenimiento\",\"titulo\":\"Cambio de aceite\",\"proximo_odometro\":18500,\"cada_distancia\":6000}" >/dev/null
pedir POST "/api/vehiculos/$bici/avisos" "{\"tipo\":\"mantenimiento\",\"titulo\":\"Revisar los frenos\",\"proxima_fecha\":\"$(dia '+3 months')\",\"cada_meses\":6}" >/dev/null

echo "Datos de prueba listos: $EMAIL"
