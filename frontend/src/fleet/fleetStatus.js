import dayjs from 'dayjs';

// Traccar speeds are in knots. 1.6 kn is about 3 km/h.
const MOVING_SPEED_KNOTS = 1.6;
const PARKED_SPEED_KNOTS = 3;

export const vehicleStates = ['running', 'idle', 'stopped', 'offline', 'noData'];

export const vehicleStateColors = {
  running: '#16a34a',
  idle: '#d97706',
  stopped: '#dc2626',
  offline: '#64748b',
  noData: '#94a3b8',
};

export const vehicleStateKeys = {
  running: 'fleetStateRunning',
  idle: 'fleetStateIdle',
  stopped: 'fleetStateStopped',
  offline: 'fleetStateOffline',
  noData: 'fleetStateNoData',
};

/** Owner-facing state: running, idle (ignition on, not moving), stopped, offline or noData. */
export const vehicleState = (device, position) => {
  if (!position) return 'noData';
  if (device.status !== 'online') return 'offline';
  const attributes = position.attributes || {};
  if (position.speed > MOVING_SPEED_KNOTS || (attributes.motion && position.speed > 0.5)) {
    return 'running';
  }
  return attributes.ignition ? 'idle' : 'stopped';
};

export const todayRange = () => ({ from: dayjs().startOf('day'), to: dayjs() });

export const dayRange = (daysAgo) => {
  const start = dayjs().subtract(daysAgo, 'day').startOf('day');
  return { from: start, to: daysAgo === 0 ? dayjs() : start.add(1, 'day') };
};

/** Fuel reading from a position: liters ("fuel") or percent ("fuelLevel"). */
export const fuelReading = (position) => {
  const attributes = position?.attributes;
  if (!attributes) return null;
  if (typeof attributes.fuel === 'number') return { value: attributes.fuel, unit: 'L' };
  if (typeof attributes.fuelLevel === 'number') return { value: attributes.fuelLevel, unit: '%' };
  return null;
};

export const fuelText = (reading) =>
  reading ? `${reading.value.toFixed(1)} ${reading.unit}` : '—';

/**
 * Finds refills and sudden drops in a route. A change counts when fuel moves by at
 * least `threshold` (liters or percent) within 30 minutes while the vehicle is parked,
 * so fuel burned while driving is not reported. Same rules as the Android app.
 */
export const detectFuelChanges = (route, threshold = 5) => {
  const readings = route
    .map((position) => ({ position, reading: fuelReading(position) }))
    .filter((item) => item.reading);
  const changes = [];
  if (readings.length < 2) return changes;
  let anchor = 0;
  let index = 1;
  const minutesBetween = (a, b) =>
    dayjs(readings[b].position.fixTime).diff(dayjs(readings[a].position.fixTime), 'minute');
  while (index < readings.length) {
    // Compare against the oldest reading from the last 30 minutes.
    while (anchor < index - 1 && minutesBetween(anchor, index) > 30) anchor += 1;
    const current = readings[index];
    if (current.position.speed >= PARKED_SPEED_KNOTS) {
      // Driving: fuel burned on the road is not an event. Restart from here.
      anchor = index;
      index += 1;
      continue;
    }
    const start = readings[anchor];
    const delta = current.reading.value - start.reading.value;
    const withinWindow = minutesBetween(anchor, index) <= 30;
    if (Math.abs(delta) >= threshold && withinWindow) {
      let end = index;
      while (end + 1 < readings.length) {
        const next = readings[end + 1].reading.value - readings[end].reading.value;
        if (next !== 0 && next > 0 === delta > 0) end += 1;
        else break;
      }
      const last = readings[end];
      changes.push({
        time: last.position.fixTime,
        before: start.reading.value,
        after: last.reading.value,
        amount: last.reading.value - start.reading.value,
        unit: start.reading.unit,
        refill: last.reading.value > start.reading.value,
        position: last.position,
      });
      anchor = end;
      index = end + 1;
    } else {
      index += 1;
    }
  }
  return changes;
};

/** Event types counted as alerts on the home dashboard. */
export const alertEventTypes = [
  'alarm',
  'deviceOverspeed',
  'geofenceEnter',
  'geofenceExit',
  'ignitionOn',
  'ignitionOff',
  'deviceFuelDrop',
  'deviceFuelIncrease',
  'alertOverspeed',
  'alertStopDuration',
  'alertIdleDuration',
];

/** Phone number of the driver assigned to the vehicle, if known. */
export const driverPhone = (device, position, drivers) => {
  const uniqueId = position?.attributes?.driverUniqueId;
  const driver = uniqueId && Object.values(drivers).find((item) => item.uniqueId === uniqueId);
  return driver?.attributes?.phone || device.attributes?.driverPhone || null;
};

export const driverName = (position, drivers) => {
  const uniqueId = position?.attributes?.driverUniqueId;
  if (!uniqueId) return null;
  return Object.values(drivers).find((item) => item.uniqueId === uniqueId)?.name || uniqueId;
};
