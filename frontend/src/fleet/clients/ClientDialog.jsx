import { useMemo, useState } from 'react';
import { useSelector } from 'react-redux';
import dayjs from 'dayjs';
import {
  Box,
  Button,
  ButtonBase,
  CircularProgress,
  Dialog,
  DialogActions,
  DialogContent,
  IconButton,
  Typography,
  useMediaQuery,
} from '@mui/material';
import { useTheme } from '@mui/material/styles';
import CloseIcon from '@mui/icons-material/Close';
import PeopleIcon from '@mui/icons-material/People';
import ContentCopyIcon from '@mui/icons-material/ContentCopy';
import { useAsyncTask, useCatch } from '../../reactHelper';
import fetchOrThrow from '../../common/util/fetchOrThrow';
import { featureAllowed, useAdministrator } from '../../common/util/permissions';
import useMapStyles from '../../map/core/useMapStyles';
import CheckList from '../alerts/CheckList';
import ScheduleTab from '../alerts/ScheduleTab';
import { Field, useFieldStyles } from '../objects/dialog/fields';
import {
  defaultObjectsList,
  objectColumns,
  parseObjectsList,
  sensorColumn,
} from '../objects/objectColumns';
import ClientMainTab from './ClientMainTab';
import ClientPermissionsTab from './ClientPermissionsTab';
import ClientDetailsTab from './ClientDetailsTab';
import ClientApiTab from './ClientApiTab';
import ClientObjectsListTab from './ClientObjectsListTab';
import {
  decodePermissions,
  encodePermissions,
  fullMatrix,
  roleOf,
  rolePreset,
} from './permissionRows';

const tabs = [
  { id: 'main', label: 'Main' },
  { id: 'permissions', label: 'Permissions' },
  { id: 'objects', label: 'Objects' },
  { id: 'client', label: 'Client' },
  { id: 'api', label: 'API' },
  { id: 'objects-list', label: 'Objects list' },
  { id: 'login-periods', label: 'Login periods' },
];

const CLIENT_FIELDS = [
  'first_name',
  'last_name',
  'personal_code',
  'birth_date',
  'address',
  'comment',
  'company_id',
];

const DEFAULT_MAPS = 'openFreeMap,locationIqStreets,locationIqDark';
const FULL_DAY = 0xffffff;
const MAX_DATE = dayjs('2037-12-31T23:59');

const fetchJson = async (url, signal) => (await fetchOrThrow(url, { signal })).json();

const jsonRequest = (method, body) => ({
  method,
  headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify(body),
});

// Link or unlink objects with Traccar permissions: the first key is the owner.
const syncLinks = async (initial, selected, entity) => {
  const added = [...selected].filter((id) => !initial.has(id)).map(entity);
  const removed = [...initial].filter((id) => !selected.has(id)).map(entity);
  if (added.length) {
    await fetchOrThrow('api/permissions/bulk', jsonRequest('POST', added));
  }
  if (removed.length) {
    await fetchOrThrow('api/permissions/bulk', jsonRequest('DELETE', removed));
  }
};

const generatePassword = () => {
  const alphabet = 'ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789';
  const values = new Uint32Array(12);
  window.crypto.getRandomValues(values);
  return Array.from(values, (value) => alphabet[value % alphabet.length]).join('');
};

const toInput = (value) => (value ? dayjs(value).format('YYYY-MM-DDTHH:mm') : '');

const ClientDialog = ({ userId, onClose, onSaved }) => {
  const theme = useTheme();
  const { classes } = useFieldStyles();
  const fullScreen = useMediaQuery(theme.breakpoints.down('sm'));

  const admin = useAdministrator();
  const currentUser = useSelector((state) => state.session.user);
  const server = useSelector((state) => state.session.server);
  const timezone = useSelector(
    (state) =>
      state.session.user.attributes?.timezone || state.session.server.attributes?.timezone || 'UTC',
  );
  const mapStyles = useMapStyles();

  const [tab, setTab] = useState('main');
  const [item, setItem] = useState(null);
  const [form, setForm] = useState(null);
  const [matrix, setMatrix] = useState(fullMatrix);
  const [maps, setMaps] = useState(() => new Set());
  const [devices, setDevices] = useState([]);
  const [groups, setGroups] = useState([]);
  const [deviceIds, setDeviceIds] = useState(() => new Set());
  const [initialDeviceIds, setInitialDeviceIds] = useState(() => new Set());
  const [client, setClient] = useState({});
  const [companies, setCompanies] = useState(null);
  const [objectsList, setObjectsList] = useState(defaultObjectsList);
  const [sensors, setSensors] = useState([]);
  const [loginPeriods, setLoginPeriods] = useState(() => ({
    enabled: false,
    days: Array(7).fill(FULL_DAY),
  }));
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState(null);
  const [result, setResult] = useState(null);

  // A manager with an expiration date can only create clients that expire before it.
  const managerExpirationTime = admin ? null : currentUser.expirationTime || null;
  const managerExpiration = useMemo(
    () => (managerExpirationTime ? dayjs(managerExpirationTime) : null),
    [managerExpirationTime],
  );
  // New clients of a restricted manager start with the permissions of the manager.
  const managerPermissions = admin ? null : currentUser.attributes?.permissions || null;
  const defaultMaps = server.attributes?.activeMapStyles || DEFAULT_MAPS;

  useAsyncTask(
    async ({ signal }) => {
      const user = userId
        ? await fetchJson(`api/users/${userId}`, signal)
        : {
            disabled: false,
            administrator: false,
            readonly: false,
            deviceLimit: admin ? -1 : 0,
            userLimit: 0,
            attributes: {},
          };
      user.attributes = user.attributes || {};
      const attributes = user.attributes;
      setItem(user);
      setForm({
        active: !user.disabled,
        email: user.email || '',
        phone: user.phone || '',
        role: roleOf(user),
        devicesLimited: user.deviceLimit >= 0,
        deviceLimit: String(user.deviceLimit >= 0 ? user.deviceLimit : 5),
        expirationEnabled: !!user.expirationTime || !!managerExpirationTime,
        expiration: toInput(
          user.expirationTime || managerExpirationTime || dayjs().add(30, 'day').endOf('minute'),
        ),
        passwordMode: userId ? 'keep' : 'auto',
        password: '',
        passwordConfirmation: '',
        sendEmail: false,
      });
      setMatrix(
        decodePermissions(userId ? user : { attributes: { permissions: managerPermissions } }),
      );
      const mapValue = attributes.activeMapStyles || defaultMaps;
      setMaps(
        new Set(
          String(mapValue)
            .split(',')
            .map((value) => value.trim())
            .filter(Boolean),
        ),
      );
      setClient(
        Object.fromEntries(
          CLIENT_FIELDS.map((field) => [field, attributes[`client.${field}`] || '']),
        ),
      );
      setObjectsList(parseObjectsList(attributes.objectsList));
      if (attributes.loginPeriods) {
        const days = String(attributes.loginPeriods)
          .split(',')
          .map((value) => parseInt(value, 16) || 0);
        setLoginPeriods({
          enabled: true,
          days: days.length === 7 ? days : Array(7).fill(FULL_DAY),
        });
      }

      const [allDevices, linkedDevices, allGroups, allSensors] = await Promise.all([
        fetchJson(admin ? 'api/devices?all=true' : 'api/devices', signal),
        userId ? fetchJson(`api/devices?userId=${userId}`, signal) : [],
        fetchJson(admin ? 'api/groups?all=true' : 'api/groups', signal).catch(() => []),
        fetchJson(
          admin ? 'api/attributes/computed?all=true' : 'api/attributes/computed',
          signal,
        ).catch(() => []),
      ]);
      setDevices(allDevices);
      setGroups(allGroups);
      const linked = new Set(linkedDevices.map((device) => device.id));
      setDeviceIds(linked);
      setInitialDeviceIds(new Set(linked));
      setSensors(allSensors);
      if (admin) {
        try {
          const companiesResponse = await fetchJson('api/admin/companies?limit=1000', signal);
          setCompanies(companiesResponse.data || []);
        } catch {
          setCompanies(null);
        }
      }
    },
    [userId, admin, defaultMaps, managerExpirationTime, managerPermissions],
  );

  const roles = useMemo(
    () => [
      ...(admin
        ? [{ value: 'admin', label: 'Admin', helper: 'Full access to the whole server.' }]
        : []),
      ...(admin || form?.role === 'manager'
        ? [{ value: 'manager', label: 'Manager', helper: 'Manages own clients and their objects.' }]
        : []),
      { value: 'user', label: 'User' },
      { value: 'demo', label: 'Demo', helper: 'Read-only account.' },
      {
        value: 'operator',
        label: 'Operator',
        helper: 'Follows objects, alerts and tasks, but can not change objects.',
      },
    ],
    [admin, form?.role],
  );

  const mapItems = useMemo(
    () =>
      mapStyles
        .filter((style) => style.available)
        .map((style) => ({ id: style.id, label: style.title })),
    [mapStyles],
  );

  const deviceItems = useMemo(() => {
    const groupIds = new Set(groups.map((group) => group.id));
    return devices
      .map((device) => ({
        id: device.id,
        label: device.name,
        secondary: device.uniqueId,
        groupId: groupIds.has(device.groupId) ? device.groupId : 0,
      }))
      .sort((a, b) => a.label.localeCompare(b.label));
  }, [devices, groups]);

  const deviceSections = useMemo(
    () => [
      ...groups
        .map((group) => ({ id: group.id, label: group.name }))
        .sort((a, b) => a.label.localeCompare(b.label)),
      { id: 0, label: 'Ungrouped' },
    ],
    [groups],
  );

  const listColumns = useMemo(() => {
    const seen = new Set();
    const sensorColumns = sensors
      .filter(
        (sensor) => sensor.attribute && !seen.has(sensor.attribute) && seen.add(sensor.attribute),
      )
      .map(sensorColumn);
    return [...objectColumns, ...sensorColumns];
  }, [sensors]);

  const granted = (row, action) => admin || featureAllowed(currentUser, server, row.key, action);

  const changeRole = (role) => {
    setForm((previous) => ({ ...previous, role }));
    setMatrix((previous) => rolePreset(previous, role));
  };

  const validate = () => {
    if (!/^[^@\s:]+@[^@\s]+$/.test(form.email)) {
      return { tab: 'main', message: 'Enter a valid email.' };
    }
    if (form.passwordMode === 'manual') {
      if (form.password.length < 6) {
        return { tab: 'main', message: 'The password must be at least 6 characters.' };
      }
      if (form.password !== form.passwordConfirmation) {
        return { tab: 'main', message: 'The password confirmation does not match.' };
      }
    }
    if (admin && form.devicesLimited && !(Number(form.deviceLimit) >= 0)) {
      return { tab: 'main', message: 'Enter a devices limit of 0 or more.' };
    }
    if (form.expirationEnabled) {
      const expiration = dayjs(form.expiration);
      if (!form.expiration || !expiration.isValid()) {
        return { tab: 'main', message: 'Enter an expiration date.' };
      }
      if (expiration.isAfter(MAX_DATE)) {
        return { tab: 'main', message: 'The expiration date must be before 2038.' };
      }
      if (managerExpiration && expiration.isAfter(managerExpiration)) {
        return {
          tab: 'main',
          message: 'The expiration date can not be after your own expiration.',
        };
      }
    } else if (managerExpiration) {
      return { tab: 'main', message: 'Set an expiration date.' };
    }
    return null;
  };

  const handleSave = useCatch(async () => {
    const problem = validate();
    if (problem) {
      setTab(problem.tab);
      setError(problem.message);
      return;
    }
    setError(null);
    setSaving(true);
    try {
      const role = form.role;
      let password = null;
      if (form.passwordMode === 'auto') {
        password = generatePassword();
      } else if (form.passwordMode === 'manual') {
        password = form.password;
      }

      const attributes = { ...item.attributes };
      CLIENT_FIELDS.forEach((field) => {
        const value = String(client[field] || '').trim();
        if (value) {
          attributes[`client.${field}`] = value;
        } else {
          delete attributes[`client.${field}`];
        }
      });
      const permissions = encodePermissions(matrix, role);
      if (permissions) {
        attributes.permissions = permissions;
      } else {
        delete attributes.permissions;
      }
      attributes.role = role;
      const activeMaps = mapItems.filter((style) => maps.has(style.id)).map((style) => style.id);
      if (activeMaps.length) {
        attributes.activeMapStyles = activeMaps.join(',');
      } else {
        delete attributes.activeMapStyles;
      }
      attributes.objectsList = JSON.stringify(objectsList);
      if (loginPeriods.enabled) {
        attributes.loginPeriods = loginPeriods.days
          .map((mask) => mask.toString(16).padStart(6, '0'))
          .join(',');
      } else {
        delete attributes.loginPeriods;
      }

      const fullName = [client.first_name, client.last_name]
        .map((value) => String(value || '').trim())
        .filter(Boolean)
        .join(' ');
      const email = form.email.trim().toLowerCase();
      const user = {
        ...item,
        email,
        name: fullName || item.name || email.split('@')[0],
        phone: form.phone.trim() || null,
        disabled: !form.active,
        readonly: role === 'demo',
        deviceReadonly: !matrix.devices.includes('e'),
        disableReports: !matrix.reports.includes('v'),
        expirationTime:
          form.expirationEnabled && form.expiration ? dayjs(form.expiration).toISOString() : null,
        attributes,
      };
      if (admin) {
        user.administrator = role === 'admin';
        user.userLimit = role === 'manager' ? (item.userLimit ? item.userLimit : -1) : 0;
        user.deviceLimit = form.devicesLimited
          ? Math.max(0, Math.floor(Number(form.deviceLimit)))
          : -1;
      }
      if (password) {
        user.password = password;
      }

      const response = await fetchOrThrow(
        item.id ? `api/users/${item.id}` : 'api/users',
        jsonRequest(item.id ? 'PUT' : 'POST', user),
      );
      const saved = await response.json();
      await syncLinks(initialDeviceIds, deviceIds, (deviceId) => ({ userId: saved.id, deviceId }));

      let emailError = null;
      if (form.sendEmail) {
        try {
          await fetchOrThrow(`api/users/${saved.id}/welcome`, {
            method: 'POST',
            headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
            body: new URLSearchParams(password ? { password } : {}).toString(),
          });
        } catch (sendError) {
          emailError = sendError.message;
        }
      }
      onSaved?.(saved);
      if (form.passwordMode === 'auto' || emailError) {
        setResult({
          email: saved.email,
          password: form.passwordMode === 'auto' ? password : null,
          emailSent: form.sendEmail && !emailError,
          emailError,
        });
      } else {
        onClose();
      }
    } finally {
      setSaving(false);
    }
  });

  const renderTab = () => {
    switch (tab) {
      case 'permissions':
        return (
          <ClientPermissionsTab
            matrix={matrix}
            setMatrix={setMatrix}
            granted={granted}
            readonlyRole={form.role === 'demo'}
          />
        );
      case 'objects':
        return (
          <Field label="Objects">
            <CheckList
              items={deviceItems}
              groups={deviceSections}
              selected={deviceIds}
              onChange={setDeviceIds}
              emptyText="No objects found."
              maxHeight={360}
            />
            <span className={classes.note} style={{ marginTop: 8 }}>
              {deviceIds.size} of {deviceItems.length} objects selected.
            </span>
          </Field>
        );
      case 'client':
        return <ClientDetailsTab client={client} setClient={setClient} companies={companies} />;
      case 'api':
        return <ClientApiTab userId={item.id} />;
      case 'objects-list':
        return (
          <ClientObjectsListTab
            settings={objectsList}
            setSettings={setObjectsList}
            columns={listColumns}
          />
        );
      case 'login-periods':
        return (
          <ScheduleTab
            schedule={loginPeriods}
            setSchedule={setLoginPeriods}
            timezone={item.attributes?.timezone || timezone}
            title="Login periods"
            note="The client can log in only in the marked hours."
          />
        );
      default:
        return (
          <ClientMainTab
            form={form}
            setForm={setForm}
            onRoleChange={changeRole}
            roles={roles}
            mapItems={mapItems}
            maps={maps}
            setMaps={setMaps}
            admin={admin}
            isNew={!item.id}
            emailEnabled={!!server.emailEnabled}
            maxExpiration={managerExpiration ? toInput(managerExpiration) : null}
          />
        );
    }
  };

  const copy = (text) => navigator.clipboard?.writeText(text);

  return (
    <Dialog
      open
      onClose={(_, reason) => {
        if (reason !== 'backdropClick' && !saving) {
          onClose();
        }
      }}
      fullScreen={fullScreen}
      maxWidth={false}
      slotProps={{
        paper: {
          sx: {
            width: fullScreen ? '100%' : 690,
            maxWidth: '100%',
            borderRadius: fullScreen ? 0 : 3,
            overflow: 'hidden',
            '& .MuiButton-root': { textTransform: 'none', borderRadius: 2 },
          },
        },
      }}
    >
      <Box sx={{ display: 'flex', alignItems: 'center', gap: 1, px: 2, py: 1.5 }}>
        <PeopleIcon sx={{ color: 'primary.main', fontSize: 22 }} />
        <Typography sx={{ fontSize: '1.125rem', fontWeight: 700, flexGrow: 1 }} noWrap>
          Clients
          {item?.id && (
            <Box component="span" sx={{ fontWeight: 400, color: 'text.secondary', ml: 1 }}>
              {item.email}
            </Box>
          )}
        </Typography>
        <IconButton
          size="small"
          onClick={onClose}
          disabled={saving}
          aria-label="Close"
          sx={{ border: '1px solid #dde3e8', borderRadius: 2 }}
        >
          <CloseIcon fontSize="small" />
        </IconButton>
      </Box>
      {!result && (
        <Box
          sx={{
            display: 'grid',
            gridTemplateColumns: { xs: 'repeat(3, 1fr)', sm: 'repeat(6, 1fr)' },
            backgroundColor: '#eef1f5',
            borderTop: '1px solid #dde3e8',
            borderBottom: '1px solid #dde3e8',
          }}
        >
          {tabs.map((entry) => {
            const active = entry.id === tab;
            return (
              <ButtonBase
                key={entry.id}
                disabled={!item}
                onClick={() => setTab(entry.id)}
                sx={{
                  height: 46,
                  fontSize: '0.8125rem',
                  fontWeight: 600,
                  color: active ? 'primary.main' : '#4b5563',
                  backgroundColor: active ? '#ffffff' : 'transparent',
                  borderRight: '1px solid #dde3e8',
                  borderBottom: '1px solid #dde3e8',
                  boxShadow: active ? `inset 0 -3px 0 ${theme.palette.primary.main}` : 'none',
                  '&:hover': { backgroundColor: active ? '#ffffff' : '#e6eaf0' },
                }}
              >
                {entry.label}
              </ButtonBase>
            );
          })}
        </Box>
      )}
      <DialogContent sx={{ px: 2.5, py: 2.5, minHeight: 240 }}>
        {!form && (
          <Box sx={{ display: 'flex', justifyContent: 'center', py: 6 }}>
            <CircularProgress size={28} />
          </Box>
        )}
        {form && result && (
          <div className={classes.stack}>
            <Typography sx={{ fontWeight: 600 }}>The client is saved.</Typography>
            <Typography sx={{ fontSize: '0.875rem' }}>Email: {result.email}</Typography>
            {result.password && (
              <Box sx={{ display: 'flex', alignItems: 'center', gap: 1 }}>
                <Typography sx={{ fontSize: '0.875rem' }}>
                  Password: <strong>{result.password}</strong>
                </Typography>
                <IconButton
                  size="small"
                  onClick={() => copy(result.password)}
                  aria-label="Copy password"
                >
                  <ContentCopyIcon sx={{ fontSize: 16 }} />
                </IconButton>
              </Box>
            )}
            {result.emailSent && (
              <span className={classes.note}>The login details were sent to the client.</span>
            )}
            {result.emailError && (
              <Typography sx={{ fontSize: '0.8125rem', color: 'error.main' }}>
                The e-mail was not sent: {result.emailError}
              </Typography>
            )}
            {result.password && !result.emailSent && (
              <span className={classes.note}>
                Copy the password now and share it with the client, it is not shown again.
              </span>
            )}
          </div>
        )}
        {form && !result && renderTab()}
      </DialogContent>
      <DialogActions
        sx={{ px: 2.5, pb: 2.5, pt: 0, gap: 1, '& .MuiButton-root': { minWidth: 80 } }}
      >
        {result ? (
          <Button variant="contained" onClick={onClose}>
            Done
          </Button>
        ) : (
          <>
            {error && (
              <Typography sx={{ fontSize: '0.8125rem', color: 'error.main', mr: 'auto' }}>
                {error}
              </Typography>
            )}
            <Button variant="outlined" onClick={onClose} disabled={saving}>
              Cancel
            </Button>
            <Button
              variant="contained"
              onClick={handleSave}
              disabled={!form || saving}
              startIcon={saving ? <CircularProgress size={16} color="inherit" /> : null}
            >
              Save
            </Button>
          </>
        )}
      </DialogActions>
    </Dialog>
  );
};

export default ClientDialog;
