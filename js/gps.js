// Distance from the phone's GPS for outside runs. Noisy fixes are dropped and
// tiny moves are held back, so standing still doesn't add distance.

const EARTH_RADIUS_M = 6371000;
const MAX_ACCURACY_M = 30;
const MIN_STEP_M = 5;
const MAX_SPEED_MS = 7; // About 25 km/h: anything faster is a GPS jump.

export function metresBetween(a, b) {
  const rad = (degrees) => (degrees * Math.PI) / 180;
  const dLat = rad(b.lat - a.lat);
  const dLon = rad(b.lon - a.lon);
  const h = Math.sin(dLat / 2) ** 2 + Math.cos(rad(a.lat)) * Math.cos(rad(b.lat)) * Math.sin(dLon / 2) ** 2;
  return 2 * EARTH_RADIUS_M * Math.asin(Math.sqrt(h));
}

// Takes the last counted fix and a new one; returns the metres to add and the
// fix to measure from next.
export function stepDistance(last, fix) {
  if (fix.accuracy > MAX_ACCURACY_M) return { add: 0, last };
  if (!last) return { add: 0, last: fix };
  const metres = metresBetween(last, fix);
  const seconds = (fix.time - last.time) / 1000;
  if (seconds > 0 && metres / seconds > MAX_SPEED_MS) return { add: 0, last };
  if (metres < MIN_STEP_M) return { add: 0, last };
  return { add: metres, last: fix };
}

export function formatDistance(metres) {
  return `${(metres / 1000).toFixed(2)} km`;
}

export function formatPace(metres, seconds) {
  if (metres < 50) return "--";
  const perKm = seconds / (metres / 1000);
  const minutes = Math.floor(perKm / 60);
  return `${minutes}:${String(Math.round(perKm % 60)).padStart(2, "0")} /km`;
}

export class GpsTracker {
  constructor(onUpdate) {
    this.onUpdate = onUpdate;
    this.watchId = null;
    this.last = null;
    this.status = "off";
  }

  start() {
    if (!navigator.geolocation) {
      this.setStatus("unavailable");
      return;
    }
    this.stop();
    this.last = null;
    this.setStatus("searching");
    this.watchId = navigator.geolocation.watchPosition(
      (position) => this.receive(position),
      (error) => this.setStatus(error.code === error.PERMISSION_DENIED ? "denied" : "searching"),
      { enableHighAccuracy: true, maximumAge: 0, timeout: 20000 },
    );
  }

  // Called after a pause, so the gap isn't counted as distance.
  restart() {
    this.last = null;
  }

  stop() {
    if (this.watchId != null) navigator.geolocation.clearWatch(this.watchId);
    this.watchId = null;
    this.setStatus("off");
  }

  receive(position) {
    const fix = {
      lat: position.coords.latitude,
      lon: position.coords.longitude,
      accuracy: position.coords.accuracy,
      time: position.timestamp,
    };
    const step = stepDistance(this.last, fix);
    this.last = step.last;
    this.setStatus(fix.accuracy > MAX_ACCURACY_M ? "weak" : "ok");
    if (step.add) this.onUpdate(step.add);
  }

  setStatus(status) {
    this.status = status;
    this.onUpdate(0);
  }
}
