import { useState } from 'react';
import { useDispatch, useSelector } from 'react-redux';
import { useNavigate } from 'react-router-dom';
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
import NavigationIcon from '@mui/icons-material/Navigation';
import CloseIcon from '@mui/icons-material/Close';
import { useAsyncTask, useCatch } from '../../../reactHelper';
import fetchOrThrow from '../../../common/util/fetchOrThrow';
import { useAdministrator, useManager, usePermissionCheck } from '../../../common/util/permissions';
import { devicesActions } from '../../../store';
import MainTab from './MainTab';
import UsersTab from './UsersTab';
import IconsTab from './IconsTab';
import AdvancedTab from './AdvancedTab';
import SensorsTab from './SensorsTab';
import ServicesTab from './ServicesTab';
import AccuracyTab from './AccuracyTab';
import TailTab from './TailTab';
import CamerasTab from './CamerasTab';
import ActivationView from './ActivationView';

const knotsToKmh = (value) => Math.round(value * 1.852 * 10) / 10;
const kmhToKnots = (value) => value / 1.852;

// Defaults for new objects, matching the usual GPSWOX setup.
const newObject = (uniqueId) => ({
  name: '',
  uniqueId: uniqueId || '',
  disabled: false,
  category: 'car',
  groupId: 0,
  phone: '',
  model: '',
  contact: '',
  expirationTime: null,
  attributes: {
    iconType: 'arrow',
    iconColorMoving: 'green',
    iconColorStopped: 'yellow',
    iconColorOffline: 'red',
    iconColorIdle: 'yellow',
    'web.reportColor': '#33CC33',
    tailLength: '5',
    fuelMeasurement: 'l/100km',
    fuelIncreaseThreshold: '10',
    fuelDropThreshold: '10',
  },
});

const numericAttributes = [
  'tailLength',
  'fuelRate',
  'fuelCost',
  'fuelEmissions',
  'fuelIncreaseThreshold',
  'fuelDropThreshold',
  'cameraChannels',
  'timeAdjustment',
];

const emptyActivation = {
  enabled: false,
  manufacturer: '',
  protocol: '',
  apnPreset: '',
  apn: '',
  apnUser: '',
  apnPassword: '',
};

const fetchJson = async (url, signal) => {
  const response = await fetchOrThrow(url, { signal });
  return response.json();
};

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

const ObjectDialog = ({ deviceId, initialUniqueId, onClose, onSaved }) => {
  const theme = useTheme();
  const dispatch = useDispatch();
  const navigate = useNavigate();
  const fullScreen = useMediaQuery(theme.breakpoints.down('sm'));

  const admin = useAdministrator();
  const manager = useManager();
  const can = usePermissionCheck();
  const currentUserId = useSelector((state) => state.session.user.id);
  const devices = useSelector((state) => state.devices.items);
  const groups = useSelector((state) => state.groups.items);

  const [tab, setTab] = useState('main');
  const [item, setItem] = useState(null);
  const [form, setForm] = useState({ checkValidity: false, maxSpeed: '', minMovingSpeed: '' });
  const [activation, setActivation] = useState(emptyActivation);
  const [protocols, setProtocols] = useState([]);
  const [users, setUsers] = useState([]);
  const [userIds, setUserIds] = useState(() => new Set());
  const [initialUserIds, setInitialUserIds] = useState(() => new Set());
  const [sensors, setSensors] = useState([]);
  const [sensorGroups, setSensorGroups] = useState([]);
  const [sensorIds, setSensorIds] = useState(() => new Set());
  const [initialSensorIds, setInitialSensorIds] = useState(() => new Set());
  const [services, setServices] = useState([]);
  const [serviceIds, setServiceIds] = useState(() => new Set());
  const [initialServiceIds, setInitialServiceIds] = useState(() => new Set());
  const [saving, setSaving] = useState(false);
  const [savedDevice, setSavedDevice] = useState(null);

  useAsyncTask(
    async ({ signal }) => {
      const device = deviceId
        ? await fetchJson(`api/devices/${deviceId}`, signal)
        : newObject(initialUniqueId);
      device.attributes = device.attributes || {};
      const attributes = device.attributes;
      setForm({
        checkValidity: attributes['filter.maxSpeed'] != null,
        maxSpeed:
          attributes['filter.maxSpeed'] != null
            ? String(knotsToKmh(Number(attributes['filter.maxSpeed'])))
            : '',
        minMovingSpeed: deviceId
          ? attributes['event.motion.speedThreshold'] != null
            ? String(knotsToKmh(Number(attributes['event.motion.speedThreshold'])))
            : ''
          : '6',
      });
      if (attributes.deviceManufacturer) {
        setActivation({
          ...emptyActivation,
          manufacturer: attributes.deviceManufacturer,
          apn: attributes.apn || '',
          apnUser: attributes.apnUser || '',
        });
      }
      setItem(device);

      const [allProtocols, allSensors, linkedSensors, itemGroups] = await Promise.all([
        fetchJson('api/protocols', signal).catch(() => []),
        // Administrators see all sensors, so sensor groups reuse sensors created by other admins.
        fetchJson(admin ? 'api/attributes/computed?all=true' : 'api/attributes/computed', signal),
        deviceId ? fetchJson(`api/attributes/computed?deviceId=${deviceId}`, signal) : [],
        admin ? fetchJson('api/itemgroups?all=true', signal).catch(() => []) : [],
      ]);
      setProtocols(allProtocols.filter((protocol) => protocol.transport !== 'DISABLED'));
      setSensors(allSensors);
      setSensorGroups(
        itemGroups
          .filter((group) => group.type === 'sensor')
          .sort((a, b) => a.name.localeCompare(b.name, undefined, { sensitivity: 'base' })),
      );
      const sensorSet = new Set(linkedSensors.map((sensor) => sensor.id));
      setSensorIds(sensorSet);
      setInitialSensorIds(new Set(sensorSet));

      if (deviceId) {
        const [allServices, linkedServices] = await Promise.all([
          fetchJson('api/maintenance', signal),
          fetchJson(`api/maintenance?deviceId=${deviceId}`, signal),
        ]);
        setServices(allServices);
        const serviceSet = new Set(linkedServices.map((service) => service.id));
        setServiceIds(serviceSet);
        setInitialServiceIds(new Set(serviceSet));
      }

      if (manager) {
        const [allUsers, linkedUsers] = await Promise.all([
          fetchJson('api/users', signal),
          deviceId ? fetchJson(`api/users?deviceId=${deviceId}`, signal) : [],
        ]);
        setUsers(allUsers.filter((user) => !user.temporary));
        // The server links new objects to their creator automatically.
        const userSet = deviceId
          ? new Set(linkedUsers.map((user) => user.id))
          : new Set([currentUserId]);
        setUserIds(userSet);
        setInitialUserIds(new Set(userSet));
      }
    },
    [deviceId, initialUniqueId, manager, admin, currentUserId],
  );

  // Device field permissions of the client dialog: hidden fields are not shown, locked fields
  // keep their value. New objects can fill every visible field.
  const field = (key) => ({
    hidden: !can(`device.${key}`, 'v'),
    locked: !!item?.id && !can(`device.${key}`, 'e'),
  });

  const setAttribute = (key, value) =>
    setItem((previous) => ({
      ...previous,
      attributes: { ...previous.attributes, [key]: value },
    }));

  const buildDevice = () => {
    const attributes = {};
    Object.entries(item.attributes).forEach(([key, value]) => {
      if (value === '' || value === null || value === undefined) {
        return;
      }
      if (numericAttributes.includes(key)) {
        const number = Number(value);
        if (Number.isFinite(number)) {
          attributes[key] = number;
        }
      } else {
        attributes[key] = typeof value === 'string' ? value.trim() : value;
      }
    });
    const maxSpeed = Number(form.maxSpeed);
    if (form.checkValidity && form.maxSpeed !== '' && maxSpeed > 0) {
      attributes['filter.maxSpeed'] = Math.max(1, Math.round(kmhToKnots(maxSpeed)));
    } else {
      delete attributes['filter.maxSpeed'];
    }
    const minMovingSpeed = Number(form.minMovingSpeed);
    if (form.minMovingSpeed !== '' && minMovingSpeed >= 0) {
      attributes['event.motion.speedThreshold'] =
        Math.round(kmhToKnots(minMovingSpeed) * 10000) / 10000;
    } else {
      delete attributes['event.motion.speedThreshold'];
    }
    if (activation.enabled && activation.manufacturer) {
      attributes.deviceManufacturer = activation.manufacturer;
      if (activation.apn) {
        attributes.apn = activation.apn;
      }
      if (activation.apnUser) {
        attributes.apnUser = activation.apnUser;
      }
    }
    return {
      ...item,
      name: item.name.trim(),
      uniqueId: item.uniqueId.trim(),
      attributes,
    };
  };

  const handleSave = useCatch(async () => {
    setSaving(true);
    try {
      const body = buildDevice();
      const response = await fetchOrThrow(
        item.id ? `api/devices/${item.id}` : 'api/devices',
        jsonRequest(item.id ? 'PUT' : 'POST', body),
      );
      const saved = await response.json();
      if (manager) {
        await syncLinks(initialUserIds, userIds, (userId) => ({ userId, deviceId: saved.id }));
      }
      if (admin) {
        await syncLinks(initialSensorIds, sensorIds, (attributeId) => ({
          deviceId: saved.id,
          attributeId,
        }));
      }
      if (item.id) {
        await syncLinks(initialServiceIds, serviceIds, (maintenanceId) => ({
          deviceId: saved.id,
          maintenanceId,
        }));
      }
      dispatch(devicesActions.update([saved]));
      onSaved?.(saved);
      if (activation.enabled) {
        setSavedDevice(saved);
      } else {
        onClose();
      }
    } finally {
      setSaving(false);
    }
  });

  const openPage = (path) => {
    onClose();
    navigate(path);
  };

  const tabs = [
    { id: 'main', label: 'Main' },
    ...(manager ? [{ id: 'users', label: 'Users' }] : []),
    { id: 'icons', label: 'Icons' },
    { id: 'advanced', label: 'Advanced' },
    { id: 'sensors', label: 'Sensors' },
    { id: 'services', label: 'Services', disabled: !item?.id },
    { id: 'accuracy', label: 'Accuracy' },
    { id: 'tail', label: 'Tail' },
    { id: 'cameras', label: 'Cameras' },
  ];

  const valid = item && item.name?.trim() && item.uniqueId?.trim();

  const renderTab = () => {
    const attributes = item.attributes;
    switch (tab) {
      case 'users':
        return (
          <UsersTab
            users={users}
            selected={userIds}
            setSelected={setUserIds}
            currentUserId={currentUserId}
            admin={admin}
          />
        );
      case 'icons':
        return <IconsTab item={item} setItem={setItem} setAttribute={setAttribute} />;
      case 'advanced':
        return (
          <AdvancedTab
            item={item}
            setItem={setItem}
            setAttribute={setAttribute}
            field={field}
            admin={admin}
            groups={Object.values(groups)}
          />
        );
      case 'sensors':
        return (
          <SensorsTab
            item={item}
            sensors={sensors}
            setSensors={setSensors}
            sensorGroups={sensorGroups}
            selected={sensorIds}
            setSelected={setSensorIds}
            devices={devices}
            admin={admin}
            onOpenSensors={() => openPage(`/objects/${item.id}/sensors`)}
          />
        );
      case 'services':
        return (
          <ServicesTab
            services={services}
            setServices={setServices}
            selected={serviceIds}
            setSelected={setServiceIds}
          />
        );
      case 'accuracy':
        return (
          <AccuracyTab
            form={form}
            setForm={setForm}
            field={field}
            attributes={attributes}
            setAttribute={setAttribute}
          />
        );
      case 'tail':
        return <TailTab attributes={attributes} setAttribute={setAttribute} />;
      case 'cameras':
        return (
          <CamerasTab
            item={item}
            attributes={attributes}
            setAttribute={setAttribute}
            onOpenVideo={() => openPage(`/stream?deviceId=${item.id}`)}
          />
        );
      default:
        return (
          <MainTab
            item={item}
            setItem={setItem}
            field={field}
            manager={manager}
            activation={activation}
            setActivation={setActivation}
            protocols={protocols}
          />
        );
    }
  };

  return (
    <Dialog
      open
      onClose={(_, reason) => {
        // Keep edits when the backdrop is clicked by accident; Escape and the X still close.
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
        <NavigationIcon sx={{ color: 'primary.main', transform: 'rotate(45deg)', fontSize: 22 }} />
        <Typography sx={{ fontSize: '1.125rem', fontWeight: 700, flexGrow: 1 }} noWrap>
          Device
          {item?.id && (
            <Box component="span" sx={{ fontWeight: 400, color: 'text.secondary', ml: 1 }}>
              {item.name}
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
      {!savedDevice && (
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
                disabled={entry.disabled || !item}
                onClick={() => setTab(entry.id)}
                sx={{
                  height: 46,
                  fontSize: '0.8125rem',
                  fontWeight: 600,
                  color: entry.disabled ? '#b8c0cc' : active ? 'primary.main' : '#4b5563',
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
        {!item && (
          <Box sx={{ display: 'flex', justifyContent: 'center', py: 6 }}>
            <CircularProgress size={28} />
          </Box>
        )}
        {item && savedDevice && (
          <ActivationView device={savedDevice} activation={activation} protocols={protocols} />
        )}
        {item && !savedDevice && renderTab()}
      </DialogContent>
      <DialogActions
        sx={{
          px: 2.5,
          pb: 2.5,
          pt: 0,
          gap: 1,
          '& .MuiButton-root': { minWidth: 80 },
        }}
      >
        {savedDevice ? (
          <>
            <Button
              variant="outlined"
              onClick={() => {
                dispatch(devicesActions.selectId(savedDevice.id));
                openPage('/');
              }}
            >
              Show on map
            </Button>
            <Button variant="contained" onClick={onClose}>
              Done
            </Button>
          </>
        ) : (
          <>
            {!valid && item && (
              <Typography sx={{ fontSize: '0.8125rem', color: 'text.secondary', mr: 'auto' }}>
                Name and IMEI are required.
              </Typography>
            )}
            <Button variant="outlined" onClick={onClose} disabled={saving}>
              Cancel
            </Button>
            <Button
              variant="contained"
              onClick={handleSave}
              disabled={!valid || saving}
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

export default ObjectDialog;
