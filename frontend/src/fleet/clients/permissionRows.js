import { parsePermissions } from '../../common/util/permissions';

// Rows of the client permission matrix. "actions" are the columns that exist for the row
// (v view, e edit, r remove); "locked" actions are always granted, as in GPSWOX.
export const permissionSections = [
  {
    id: 'main',
    label: 'Main',
    rows: [
      { key: 'devices', label: 'Devices', actions: 'ver', locked: 'v' },
      { key: 'alerts', label: 'Alerts', actions: 'ver' },
      { key: 'events', label: 'Events', actions: 'vr' },
      { key: 'geofences', label: 'Geofences', actions: 'ver' },
      { key: 'routes', label: 'Routes', actions: 'ver' },
      { key: 'poi', label: 'POI', actions: 'ver' },
      { key: 'reports', label: 'Reports', actions: 'ver' },
      { key: 'drivers', label: 'Drivers', actions: 'ver' },
      { key: 'custom_events', label: 'Custom events', actions: 'ver' },
      { key: 'user_gprs_templates', label: 'User GPRS templates', actions: 'ver' },
      { key: 'user_sms_templates', label: 'User SMS templates', actions: 'ver' },
      { key: 'send_command', label: 'Send command', actions: 'v' },
      { key: 'history', label: 'History', actions: 'vr' },
      { key: 'maintenance', label: 'Maintenance', actions: 'ver' },
      { key: 'camera', label: 'Cameras', actions: 'v' },
      { key: 'tasks', label: 'Tasks', actions: 'ver' },
      { key: 'task_sets', label: 'Task sets', actions: 'ver' },
      { key: 'chat', label: 'Chat', actions: 've' },
      { key: 'sharing', label: 'Sharing', actions: 'ver' },
      { key: 'gps_device_activation', label: 'GPS device activation', actions: 'v' },
      { key: 'device_expenses', label: 'Device expenses', actions: 'ver' },
    ],
  },
  {
    id: 'device',
    label: 'Device',
    rows: [
      { key: 'device.name', label: 'Name', actions: 've', locked: 'v' },
      { key: 'device.imei', label: 'IMEI', actions: 've' },
      { key: 'device.sim_number', label: 'SIM number', actions: 've' },
      { key: 'device.forward', label: 'Forward', actions: 've' },
      { key: 'device.protocol', label: 'Protocol', actions: 'v' },
      { key: 'device.expiration_date', label: 'Expiration date', actions: 'v' },
      { key: 'device.installation_date', label: 'Installation date', actions: 've' },
      { key: 'device.sim_activation_date', label: 'SIM activation date', actions: 've' },
      { key: 'device.sim_expiration_date', label: 'SIM expiration date', actions: 've' },
      { key: 'device.device_model', label: 'Device model', actions: 've' },
      { key: 'device.plate_number', label: 'Plate number', actions: 've' },
      { key: 'device.registration_number', label: 'Registration/Asset number', actions: 've' },
      { key: 'device.object_owner', label: 'Object owner/Manager', actions: 've' },
      { key: 'device.vin', label: 'VIN', actions: 've' },
      { key: 'device.additional_notes', label: 'Additional notes', actions: 've' },
      { key: 'device.comment', label: 'Comment', actions: 've' },
      { key: 'device.max_speed', label: 'Max speed', actions: 've' },
    ],
  },
];

export const permissionRows = permissionSections.flatMap((section) => section.rows);

const rowByKey = Object.fromEntries(permissionRows.map((row) => [row.key, row]));

// Keeps the flags in column order, limited to the columns of the row, with locked actions added.
const normalize = (row, flags) =>
  [...row.actions]
    .filter((action) => flags.includes(action) || (row.locked || '').includes(action))
    .join('');

export const fullMatrix = () =>
  Object.fromEntries(permissionRows.map((row) => [row.key, row.actions]));

// Matrix of a stored user, including the Traccar restrictions that mirror matrix rows.
export const decodePermissions = (user) => {
  const stored = parsePermissions(user?.attributes?.permissions);
  const matrix = {};
  permissionRows.forEach((row) => {
    matrix[row.key] = stored[row.key] != null ? normalize(row, stored[row.key]) : row.actions;
  });
  const drop = (key, actions) => {
    matrix[key] = normalize(
      rowByKey[key],
      [...matrix[key]].filter((action) => !actions.includes(action)).join(''),
    );
  };
  if (user?.deviceReadonly) {
    drop('devices', 'er');
  }
  if (user?.disableReports) {
    drop('reports', 'ver');
  }
  return matrix;
};

// Attribute value: only rows that differ from full access. Demo accounts are read-only through
// the Traccar readonly flag, so their edit and remove columns are not stored.
export const encodePermissions = (matrix, role) =>
  permissionRows
    .map((row) => {
      let flags = matrix[row.key] ?? row.actions;
      if (role === 'demo') {
        flags = normalize(row, `${flags}er`);
      }
      return flags === row.actions ? null : `${row.key}:${flags}`;
    })
    .filter(Boolean)
    .join(',');

export const setAction = (matrix, row, action, checked) => {
  let flags = matrix[row.key] ?? row.actions;
  if (checked) {
    flags += action;
    if (action !== 'v') {
      flags += 'v';
    }
  } else {
    flags = flags.replace(action, '');
    if (action === 'v') {
      flags = '';
    }
  }
  return { ...matrix, [row.key]: normalize(row, flags) };
};

// Preset applied when the group changes: demo accounts only view, operators can not change objects.
export const rolePreset = (matrix, role) => {
  const next = { ...matrix };
  if (role === 'demo') {
    permissionRows
      .filter((row) => !row.key.startsWith('device.'))
      .forEach((row) => {
        next[row.key] = normalize(row, next[row.key].includes('v') ? 'v' : '');
      });
  } else if (role === 'operator') {
    next.devices = 'v';
  } else if (role === 'user' || role === 'manager' || role === 'admin') {
    permissionRows
      .filter((row) => !row.key.startsWith('device.'))
      .forEach((row) => {
        next[row.key] = row.actions;
      });
  }
  return next;
};

export const roleOf = (user) => {
  if (!user) {
    return 'user';
  }
  if (user.administrator) {
    return 'admin';
  }
  if ((user.userLimit || 0) !== 0) {
    return 'manager';
  }
  if (user.attributes?.role === 'operator') {
    return 'operator';
  }
  if (user.readonly) {
    return 'demo';
  }
  return 'user';
};
