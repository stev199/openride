// Geo helpers — pure math, no external services (free/open by design)
export function haversineKm(lat1, lng1, lat2, lng2) {
  const R = 6371.0088;
  const toRad = (d) => (d * Math.PI) / 180;
  const dLat = toRad(lat2 - lat1);
  const dLng = toRad(lng2 - lng1);
  const a =
    Math.sin(dLat / 2) ** 2 +
    Math.cos(toRad(lat1)) * Math.cos(toRad(lat2)) * Math.sin(dLng / 2) ** 2;
  return 2 * R * Math.asin(Math.sqrt(a));
}

// Street-manhattan multiplier approximation for city driving distance
export function roadKm(lat1, lng1, lat2, lng2) {
  return haversineKm(lat1, lng1, lat2, lng2) * 1.32;
}

export function durationMin(km) {
  return (km / 26) * 60; // ~26 km/h city average
}

export const VEHICLE_CLASSES = {
  bike: { label: 'Bike', seats: 1, base: 0.7, perKm: 0.28, perMin: 0.06, currency: '$' },
  economy: { label: 'Economy', seats: 4, base: 1.2, perKm: 0.55, perMin: 0.1, currency: '$' },
  comfort: { label: 'Comfort', seats: 4, base: 2.0, perKm: 0.78, perMin: 0.13, currency: '$' },
  xl: { label: 'XL', seats: 6, base: 2.8, perKm: 1.05, perMin: 0.16, currency: '$' },
};

export function priceRange(vehicleClass, km, min) {
  const c = VEHICLE_CLASSES[vehicleClass] || VEHICLE_CLASSES.economy;
  const mid = c.base + c.perKm * km + c.perMin * min;
  const lo = mid * 0.9;
  const hi = mid * 1.1;
  const round = (v) => Math.round(v * 10) / 10;
  return { min: round(lo), max: round(hi), mid: round(mid) };
}

export function etaMin(driverLat, driverLng, pickupLat, pickupLng) {
  const km = roadKm(driverLat, driverLng, pickupLat, pickupLng);
  return Math.max(1, Math.round((km / 22) * 60) + 1);
}
