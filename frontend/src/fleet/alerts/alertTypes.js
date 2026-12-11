// Alert types of the alert dialog (Type tab). Each alert is a Traccar notification: `type` is the
// event type it matches and the parameters are notification attributes read by the server.

const duration = (label, min = 1) => ({
  key: 'duration',
  label,
  kind: 'number',
  required: true,
  min,
});
const minParking = {
  key: 'minParking',
  label: 'Minimal parking duration (minutes)',
  kind: 'number',
  min: 0,
  defaultValue: '5',
  helper: 'Shorter interruptions do not reset the timer.',
};
const geofences = { key: 'geofenceIds', label: 'Geofences', kind: 'geofences' };
const points = { key: 'pointIds', label: 'POIs', kind: 'points', required: true };
const tolerance = {
  key: 'tolerance',
  label: 'Distance tolerance (m)',
  kind: 'number',
  min: 1,
  defaultValue: '100',
};

export const taskStatuses = [
  { value: 'Pending', label: 'Task new' },
  { value: 'In progress', label: 'Task in progress' },
  { value: 'Failed', label: 'Task failed' },
  { value: 'Completed', label: 'Task completed' },
];

export const alertTypes = [
  {
    id: 'overspeed',
    label: 'Overspeed',
    type: 'alertOverspeed',
    fields: [
      { key: 'speedLimit', label: 'Overspeed (kph)', kind: 'number', required: true, min: 1 },
      {
        key: 'duration',
        label: 'Continuous duration(s)',
        kind: 'number',
        min: 0,
        defaultValue: '0',
        helper: 'Alert only when the speed stays above the limit this long.',
      },
    ],
  },
  {
    id: 'stopDuration',
    label: 'Stop duration',
    type: 'alertStopDuration',
    fields: [duration('Stop duration longer than (minutes)')],
  },
  {
    id: 'offlineDuration',
    label: 'Offline duration',
    type: 'alertOfflineDuration',
    fields: [duration('Offline duration longer than (minutes)')],
  },
  {
    id: 'moveDuration',
    label: 'Move duration',
    type: 'alertMoveDuration',
    fields: [duration('Move duration longer than (minutes)'), minParking],
  },
  {
    id: 'ignitionDuration',
    label: 'Ignition duration',
    type: 'alertIgnitionDuration',
    fields: [duration('Ignition duration longer than (minutes)')],
  },
  {
    id: 'idleDuration',
    label: 'Idle duration',
    type: 'alertIdleDuration',
    fields: [duration('Idle duration longer than (minutes)'), minParking],
  },
  {
    id: 'ignition',
    label: 'Ignition ON/OFF',
    fields: [
      {
        key: 'state',
        label: 'State',
        kind: 'select',
        defaultValue: 'all',
        options: [
          { value: 'all', label: 'All' },
          { value: 'on', label: 'On' },
          { value: 'off', label: 'Off' },
        ],
      },
    ],
    notificationType: (values) =>
      ({ on: 'ignitionOn', off: 'ignitionOff' })[values.state] || 'ignitionOnOff',
  },
  {
    id: 'startMoving',
    label: 'Start of movement',
    type: 'alertStartMoving',
    fields: [duration('Stop duration longer than (minutes)')],
  },
  {
    id: 'driverChange',
    label: 'Driver change',
    type: 'driverChanged',
    fields: [
      {
        key: 'driverIds',
        label: 'Drivers',
        kind: 'drivers',
        helper: 'Leave all unchecked to alert on any driver.',
      },
    ],
  },
  {
    id: 'driverAuthorization',
    label: 'Driver change authorization',
    type: 'driverAuthorization',
    fields: [
      {
        key: 'authorized',
        label: 'Authorized',
        kind: 'select',
        defaultValue: 'no',
        options: [
          { value: 'no', label: 'No' },
          { value: 'yes', label: 'Yes' },
        ],
        helper: 'A driver is authorized when the driver ID is registered under Drivers.',
      },
    ],
  },
  {
    id: 'fuel',
    label: 'Fuel (Fill/Theft)',
    fields: [
      {
        key: 'state',
        label: 'State',
        kind: 'select',
        defaultValue: 'all',
        options: [
          { value: 'all', label: 'Fill/Theft' },
          { value: 'fill', label: 'Fill' },
          { value: 'theft', label: 'Theft' },
        ],
        helper: 'Thresholds are set per object in the object dialog (Accuracy tab).',
      },
    ],
    notificationType: (values) =>
      ({ fill: 'deviceFuelIncrease', theft: 'deviceFuelDrop' })[values.state] || 'fuelFillTheft',
  },
  { id: 'geofenceIn', label: 'Geofence In', type: 'geofenceEnter', fields: [geofences] },
  { id: 'geofenceOut', label: 'Geofence Out', type: 'geofenceExit', fields: [geofences] },
  { id: 'geofenceInOut', label: 'Geofence In/Out', type: 'geofenceInOut', fields: [geofences] },
  {
    id: 'customEvents',
    label: 'Custom events',
    type: 'alarm',
    fields: [{ key: 'alarms', label: 'Event', kind: 'alarms', required: true }],
  },
  { id: 'sos', label: 'SOS', type: 'alarm', fields: [], fixed: { alarms: 'sos' } },
  {
    id: 'distance',
    label: 'Distance',
    type: 'alertDistance',
    fields: [
      { key: 'distanceLimit', label: 'Distance limit(Km)', kind: 'number', required: true, min: 1 },
      {
        key: 'period',
        label: 'Period(Days)',
        kind: 'number',
        required: true,
        min: 1,
        defaultValue: '1',
      },
    ],
  },
  {
    id: 'poiStop',
    label: 'POI - Stop duration',
    type: 'alertPoiStop',
    fields: [duration('Stop duration longer than (minutes)'), tolerance, points],
  },
  {
    id: 'poiIdle',
    label: 'POI - Idle duration',
    type: 'alertPoiIdle',
    fields: [duration('Idle duration longer than (minutes)'), tolerance, points],
  },
  {
    id: 'taskStatus',
    label: 'Task status',
    type: 'alertTaskStatus',
    fields: [
      {
        key: 'taskStatuses',
        label: 'Statuses',
        kind: 'multiselect',
        required: true,
        options: taskStatuses,
      },
    ],
  },
  {
    id: 'expiration',
    label: 'Device expiration',
    type: 'alertExpiration',
    fields: [
      {
        key: 'expirationCase',
        label: 'Case',
        kind: 'select',
        defaultValue: 'expired',
        options: [
          { value: 'expired', label: 'Expired' },
          { value: 'expiring', label: 'Expiring' },
          { value: 'simExpired', label: 'SIM expired' },
          { value: 'simExpiring', label: 'SIM expiring' },
        ],
      },
      {
        key: 'days',
        label: 'Days',
        kind: 'number',
        min: 1,
        defaultValue: '7',
        required: true,
        visible: (values) => values.expirationCase?.endsWith('xpiring'),
        helper: 'Days before the expiration date.',
      },
    ],
  },
  // Traccar status events, after the GPSWOX list
  { id: 'deviceOnline', label: 'Object online', type: 'deviceOnline', fields: [] },
  { id: 'deviceOffline', label: 'Object offline', type: 'deviceOffline', fields: [] },
  { id: 'deviceMoving', label: 'Object moving', type: 'deviceMoving', fields: [] },
  { id: 'deviceStopped', label: 'Object stopped', type: 'deviceStopped', fields: [] },
  { id: 'maintenance', label: 'Service due', type: 'maintenance', fields: [] },
];

export const findAlertType = (id) => alertTypes.find((item) => item.id === id);

// Works out the dialog type of a stored notification, including ones made in other screens.
export const detectAlertType = (notification) => {
  const stored = findAlertType(notification.attributes?.alertType);
  if (stored) {
    return stored.id;
  }
  switch (notification.type) {
    case 'ignitionOn':
    case 'ignitionOff':
    case 'ignitionOnOff':
      return 'ignition';
    case 'deviceFuelIncrease':
    case 'deviceFuelDrop':
    case 'fuelFillTheft':
      return 'fuel';
    case 'alarm':
      return notification.attributes?.alarms === 'sos' ? 'sos' : 'customEvents';
    default:
      return alertTypes.find((item) => item.type === notification.type)?.id || null;
  }
};

// State of the alert, derived from the stored type where needed.
export const detectState = (notification) => {
  switch (notification.type) {
    case 'ignitionOn':
      return 'on';
    case 'ignitionOff':
      return 'off';
    case 'deviceFuelIncrease':
      return 'fill';
    case 'deviceFuelDrop':
      return 'theft';
    default:
      return notification.attributes?.state || 'all';
  }
};

export const alertTypeLabel = (notification, t) => {
  const type = findAlertType(detectAlertType(notification));
  if (type) {
    return type.label;
  }
  const key = `event${notification.type.charAt(0).toUpperCase()}${notification.type.slice(1)}`;
  return t(key) || notification.type;
};
