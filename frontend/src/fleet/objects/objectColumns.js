import dayjs from 'dayjs';

// Columns of the objects table. The client dialog ("Objects list" tab) stores the chosen columns,
// sort and page size in the "objectsList" user attribute as JSON.
const attribute = (key) => (device) => device.attributes?.[key] ?? '';

const dateTime = (value) => (value ? dayjs(value).format('YYYY-MM-DD HH:mm:ss') : '');

export const objectColumns = [
  { key: 'id', label: 'ID', value: (device) => device.id },
  { key: 'active', label: 'Active', value: (device) => (device.disabled ? 'No' : 'Yes') },
  { key: 'name', label: 'Name', value: (device) => device.name, field: 'device.name' },
  { key: 'imei', label: 'IMEI', value: (device) => device.uniqueId, field: 'device.imei' },
  { key: 'online', label: 'Online', value: (device) => device.status || 'unknown' },
  {
    key: 'position',
    label: 'Position',
    value: (device, position) =>
      position ? `${position.latitude.toFixed(6)}, ${position.longitude.toFixed(6)}` : '',
  },
  {
    key: 'speed',
    label: 'Speed',
    value: (device, position) => (position ? Math.round(position.speed * 1.852) : ''),
    unit: 'kph',
  },
  {
    key: 'protocol',
    label: 'Protocol',
    value: (device, position) => position?.protocol || '',
    field: 'device.protocol',
  },
  {
    key: 'device_model',
    label: 'Device model',
    value: (device) => device.model || '',
    field: 'device.device_model',
  },
  {
    key: 'plate_number',
    label: 'Plate number',
    value: attribute('plateNumber'),
    field: 'device.plate_number',
  },
  { key: 'vin', label: 'VIN', value: attribute('vin'), field: 'device.vin' },
  {
    key: 'registration_number',
    label: 'Registration/Asset number',
    value: attribute('registrationNumber'),
    field: 'device.registration_number',
  },
  {
    key: 'object_owner',
    label: 'Object owner/Manager',
    value: (device) => device.contact || '',
    field: 'device.object_owner',
  },
  {
    key: 'additional_notes',
    label: 'Additional notes',
    value: attribute('notes'),
    field: 'device.additional_notes',
  },
  {
    key: 'sim_number',
    label: 'SIM number',
    value: (device) => device.phone || '',
    field: 'device.sim_number',
  },
  {
    key: 'sim_activation_date',
    label: 'SIM activation date',
    value: attribute('simActivationDate'),
    field: 'device.sim_activation_date',
  },
  {
    key: 'sim_expiration_date',
    label: 'SIM expiration date',
    value: attribute('simExpirationDate'),
    field: 'device.sim_expiration_date',
  },
  {
    key: 'installation_date',
    label: 'Installation date',
    value: attribute('installationDate'),
    field: 'device.installation_date',
  },
  {
    key: 'distance',
    label: 'Distance',
    value: (device, position) => {
      const meters = position?.attributes?.totalDistance;
      return meters != null ? Math.round(meters / 100) / 10 : '';
    },
    unit: 'km',
  },
  {
    key: 'stop_duration',
    label: 'Stop duration',
    value: (device, position) => {
      if (!position || position.speed > 0 || position.attributes?.motion) {
        return '';
      }
      const minutes = dayjs().diff(dayjs(position.fixTime), 'minute');
      return minutes >= 60 ? `${Math.floor(minutes / 60)}h ${minutes % 60}min` : `${minutes}min`;
    },
  },
  {
    key: 'group',
    label: 'Group',
    value: (device, position, groups) => groups[device.groupId]?.name || '',
  },
  { key: 'address', label: 'Address', value: (device, position) => position?.address || '' },
  {
    key: 'expiration_date',
    label: 'Expiration date',
    value: (device) => dateTime(device.expirationTime),
    field: 'device.expiration_date',
  },
  {
    key: 'last_connection',
    label: 'Last connection',
    value: (device) => dateTime(device.lastUpdate),
  },
];

export const defaultObjectsList = {
  columns: ['active', 'name', 'imei', 'online', 'speed', 'address', 'last_connection'],
  sort: 'name',
  direction: 'asc',
  rows: 20,
};

export const parseObjectsList = (value) => {
  try {
    const parsed = typeof value === 'string' && value ? JSON.parse(value) : null;
    if (parsed && Array.isArray(parsed.columns)) {
      return { ...defaultObjectsList, ...parsed };
    }
  } catch {
    // invalid settings fall back to the defaults
  }
  return defaultObjectsList;
};

// Sensor columns use the computed attribute key, for example "sensor:fuel".
export const sensorColumn = (sensor) => ({
  key: `sensor:${sensor.attribute}`,
  label: sensor.description || sensor.attribute,
  value: (device, position) => {
    const value = position?.attributes?.[sensor.attribute];
    if (value == null) {
      return '';
    }
    if (typeof value === 'boolean') {
      return value ? 'On' : 'Off';
    }
    return typeof value === 'number' ? Math.round(value * 100) / 100 : String(value);
  },
});
