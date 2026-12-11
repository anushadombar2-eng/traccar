import { useState } from 'react';
import { useSelector } from 'react-redux';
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
import NotificationsIcon from '@mui/icons-material/Notifications';
import CloseIcon from '@mui/icons-material/Close';
import { useAsyncTask, useCatch } from '../../reactHelper';
import fetchOrThrow from '../../common/util/fetchOrThrow';
import { useRestriction } from '../../common/util/permissions';
import { useAttributePreference } from '../../common/util/preferences';
import DevicesTab from './DevicesTab';
import TypeTab from './TypeTab';
import GeofencingTab from './GeofencingTab';
import ScheduleTab from './ScheduleTab';
import NotificationsTab from './NotificationsTab';
import CommandTab from './CommandTab';
import { detectAlertType, detectState, findAlertType } from './alertTypes';

const tabs = [
  { id: 'devices', label: 'Devices' },
  { id: 'type', label: 'Type' },
  { id: 'geofencing', label: 'Geofencing' },
  { id: 'schedule', label: 'Schedule' },
  { id: 'notifications', label: 'Notifications' },
  { id: 'command', label: 'Command' },
];

// Attributes owned by the dialog; anything else stored on the notification is kept.
const managedKeys = [
  'alertType',
  'speedLimit',
  'duration',
  'minParking',
  'state',
  'driverIds',
  'authorized',
  'geofenceIds',
  'alarms',
  'distanceLimit',
  'period',
  'tolerance',
  'pointIds',
  'taskStatuses',
  'expirationCase',
  'days',
  'zoneIn',
  'zoneOut',
  'zoneIds',
  'scheduleEnabled',
  'schedule',
  'timezone',
  'color',
  'ignoreRepeatMinutes',
  'sound',
  'popup',
  'emails',
  'webhookUrl',
  'shareEmails',
];

const defaultChannels = {
  color: '',
  ignoreRepeatMinutes: '',
  soundEnabled: true,
  sound: 'hint',
  popupEnabled: true,
  popup: '10',
  push: true,
  emailEnabled: false,
  emails: '',
  webhookEnabled: false,
  webhookUrl: '',
  shareEnabled: false,
  shareEmails: '',
};

const jsonRequest = (method, body) => ({
  method,
  headers: { 'Content-Type': 'application/json' },
  body: JSON.stringify(body),
});

const fetchJson = async (url, signal) => {
  const response = await fetchOrThrow(url, { signal });
  return response.json();
};

const toSet = (value) => new Set((value || '').split(',').filter(Boolean));

const AlertDialog = ({ notificationId, onClose, onSaved }) => {
  const theme = useTheme();
  const fullScreen = useMediaQuery(theme.breakpoints.down('sm'));
  const limitCommands = useRestriction('limitCommands');
  const emailEnabled = useSelector((state) => !!state.session.server.emailEnabled);
  const timezonePreference = useAttributePreference('timezone');
  const timezone = timezonePreference || Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC';

  const [tab, setTab] = useState('devices');
  const [loaded, setLoaded] = useState(false);
  const [notification, setNotification] = useState(null);
  const [name, setName] = useState('');
  const [deviceIds, setDeviceIds] = useState(() => new Set());
  const [always, setAlways] = useState(false);
  const [initialDeviceIds, setInitialDeviceIds] = useState(() => new Set());
  const [typeId, setTypeId] = useState(null);
  const [params, setParams] = useState({});
  const [zone, setZone] = useState(() => ({ zoneIn: false, zoneOut: false, zoneIds: new Set() }));
  const [schedule, setSchedule] = useState(() => ({
    enabled: false,
    days: Array(7).fill(0xffffff),
  }));
  const [channels, setChannels] = useState(defaultChannels);
  const [commandActive, setCommandActive] = useState(false);
  const [command, setCommand] = useState({ attributes: {} });
  const [notificators, setNotificators] = useState([]);
  const [points, setPoints] = useState([]);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState(null);

  useAsyncTask(
    async ({ signal }) => {
      const [available, pointList] = await Promise.all([
        fetchJson('api/notifications/notificators', signal).catch(() => []),
        fetchJson('api/points', signal).catch(() => []),
      ]);
      setNotificators(available.map((item) => item.type));
      setPoints(pointList);
      if (notificationId) {
        const [item, linked] = await Promise.all([
          fetchJson(`api/notifications/${notificationId}`, signal),
          fetchJson(`api/devices?all=true&notificationId=${notificationId}`, signal),
        ]);
        const attributes = item.attributes || {};
        const detected = detectAlertType(item);
        setNotification(item);
        setName(item.description || '');
        setAlways(!!item.always);
        const linkedIds = new Set(linked.map((device) => device.id));
        setDeviceIds(linkedIds);
        setInitialDeviceIds(new Set(linkedIds));
        setTypeId(detected);
        setParams({ ...attributes, state: detectState(item) });
        setZone({
          zoneIn: !!attributes.zoneIn,
          zoneOut: !!attributes.zoneOut,
          zoneIds: toSet(attributes.zoneIds),
        });
        if (attributes.schedule) {
          const days = attributes.schedule.split(',').map((value) => parseInt(value, 16) || 0);
          setSchedule({
            enabled: !!attributes.scheduleEnabled,
            days: days.length === 7 ? days : Array(7).fill(0xffffff),
          });
        }
        const types = (item.notificators || '').split(',').map((value) => value.trim());
        setChannels({
          color: attributes.color || '',
          ignoreRepeatMinutes: attributes.ignoreRepeatMinutes ?? '',
          soundEnabled: !!attributes.sound,
          sound: attributes.sound || 'hint',
          popupEnabled: attributes.popup ? attributes.popup !== 'none' : types.includes('web'),
          popup: attributes.popup && attributes.popup !== 'none' ? attributes.popup : '10',
          push: types.includes('firebase') || types.includes('traccar'),
          emailEnabled: !!attributes.emails,
          emails: attributes.emails || '',
          webhookEnabled: !!attributes.webhookUrl,
          webhookUrl: attributes.webhookUrl || '',
          shareEnabled: !!attributes.shareEmails,
          shareEmails: attributes.shareEmails || '',
        });
        if (item.commandId) {
          const saved = await fetchJson(`api/commands/${item.commandId}`, signal).catch(() => null);
          if (saved) {
            setCommand(saved);
            setCommandActive(types.includes('command'));
          }
        }
      }
      setLoaded(true);
    },
    [notificationId],
  );

  const alertType = findAlertType(typeId);

  const validate = () => {
    if (!name.trim()) {
      return { tab: 'devices', message: 'Insert a name.' };
    }
    if (!always && !deviceIds.size) {
      return { tab: 'devices', message: 'Select at least one object.' };
    }
    if (!alertType) {
      return { tab: 'type', message: 'Select a type.' };
    }
    const missing = alertType.fields.find((field) => {
      if (!field.required || (field.visible && !field.visible(params))) {
        return false;
      }
      const value = params[field.key] ?? field.defaultValue ?? '';
      if (field.kind === 'number') {
        return value === '' || Number(value) < (field.min ?? 0);
      }
      return !String(value).trim();
    });
    if (missing) {
      return { tab: 'type', message: `Fill in ${missing.label}.` };
    }
    if (commandActive && !command.type && !limitCommands) {
      return { tab: 'command', message: 'Select a command type or turn the command off.' };
    }
    if (channels.webhookEnabled && !/^https?:\/\/\S+$/i.test(channels.webhookUrl)) {
      return {
        tab: 'notifications',
        message: 'Insert a webhook URL starting with http:// or https://',
      };
    }
    return null;
  };

  const buildAttributes = () => {
    const attributes = { ...(notification?.attributes || {}) };
    managedKeys.forEach((key) => delete attributes[key]);
    const setValue = (key, value) => {
      if (value !== '' && value !== null && value !== undefined && value !== false) {
        attributes[key] = value;
      }
    };
    setValue('alertType', alertType.id);
    alertType.fields.forEach((field) => {
      if (field.visible && !field.visible(params)) {
        return;
      }
      const value = params[field.key] ?? field.defaultValue ?? '';
      setValue(field.key, field.kind === 'number' && value !== '' ? Number(value) : value);
    });
    Object.entries(alertType.fixed || {}).forEach(([key, value]) => setValue(key, value));
    if ((zone.zoneIn || zone.zoneOut) && zone.zoneIds.size) {
      setValue('zoneIn', zone.zoneIn);
      setValue('zoneOut', zone.zoneOut);
      setValue('zoneIds', [...zone.zoneIds].join(','));
    }
    setValue('scheduleEnabled', schedule.enabled);
    if (schedule.enabled) {
      setValue(
        'schedule',
        schedule.days.map((mask) => mask.toString(16).padStart(6, '0')).join(','),
      );
    }
    setValue('timezone', timezone);
    setValue('color', channels.color);
    setValue(
      'ignoreRepeatMinutes',
      channels.ignoreRepeatMinutes !== '' ? Number(channels.ignoreRepeatMinutes) : '',
    );
    if (channels.soundEnabled) {
      setValue('sound', channels.sound);
    }
    setValue('popup', channels.popupEnabled ? channels.popup : 'none');
    if (channels.emailEnabled) {
      setValue('emails', channels.emails.trim());
    }
    if (channels.webhookEnabled) {
      setValue('webhookUrl', channels.webhookUrl.trim());
    }
    if (channels.shareEnabled) {
      setValue('shareEmails', channels.shareEmails.trim());
    }
    return attributes;
  };

  const handleSave = useCatch(async () => {
    const problem = validate();
    if (problem) {
      setError(problem.message);
      setTab(problem.tab);
      return;
    }
    setError(null);
    setSaving(true);
    try {
      let commandId = notification?.commandId || 0;
      const useCommand = commandActive && !limitCommands && command.type;
      if (useCommand) {
        const body = {
          ...command,
          id: commandId || undefined,
          deviceId: 0,
          description: `Alert: ${name.trim()}`,
        };
        const response = await fetchOrThrow(
          commandId ? `api/commands/${commandId}` : 'api/commands',
          jsonRequest(commandId ? 'PUT' : 'POST', body),
        );
        commandId = (await response.json()).id;
      }

      const channelTypes = [];
      if (channels.soundEnabled || channels.popupEnabled) {
        channelTypes.push('web');
      }
      if (channels.push) {
        const push = ['firebase', 'traccar'].find((type) => notificators.includes(type));
        if (push) {
          channelTypes.push(push);
        }
      }
      if (useCommand) {
        channelTypes.push('command');
      }

      const body = {
        ...(notification || {}),
        type: alertType.notificationType ? alertType.notificationType(params) : alertType.type,
        description: name.trim(),
        always,
        notificators: channelTypes.length ? channelTypes.join(',') : null,
        commandId: useCommand ? commandId : 0,
        attributes: buildAttributes(),
      };
      const response = await fetchOrThrow(
        notification ? `api/notifications/${notification.id}` : 'api/notifications',
        jsonRequest(notification ? 'PUT' : 'POST', body),
      );
      const saved = await response.json();

      const added = [...deviceIds].filter((id) => !initialDeviceIds.has(id));
      const removed = [...initialDeviceIds].filter((id) => !deviceIds.has(id));
      if (added.length) {
        await fetchOrThrow(
          'api/permissions/bulk',
          jsonRequest(
            'POST',
            added.map((deviceId) => ({ deviceId, notificationId: saved.id })),
          ),
        );
      }
      if (removed.length) {
        await fetchOrThrow(
          'api/permissions/bulk',
          jsonRequest(
            'DELETE',
            removed.map((deviceId) => ({ deviceId, notificationId: saved.id })),
          ),
        );
      }
      onSaved?.(saved);
      onClose();
    } finally {
      setSaving(false);
    }
  });

  const renderTab = () => {
    switch (tab) {
      case 'type':
        return (
          <TypeTab
            typeId={typeId}
            setTypeId={(value) => {
              setTypeId(value);
              // the state options differ between types (ignition on/off, fuel fill/theft)
              setParams((previous) => {
                const next = { ...previous };
                delete next.state;
                return next;
              });
            }}
            params={params}
            setParams={setParams}
            points={points}
          />
        );
      case 'geofencing':
        return <GeofencingTab zone={zone} setZone={setZone} />;
      case 'schedule':
        return <ScheduleTab schedule={schedule} setSchedule={setSchedule} timezone={timezone} />;
      case 'notifications':
        return (
          <NotificationsTab
            channels={channels}
            setChannels={setChannels}
            pushAvailable={notificators.includes('firebase') || notificators.includes('traccar')}
            emailEnabled={emailEnabled}
          />
        );
      case 'command':
        return (
          <CommandTab
            command={command}
            setCommand={setCommand}
            active={commandActive}
            setActive={setCommandActive}
            limitCommands={limitCommands}
          />
        );
      default:
        return (
          <DevicesTab
            name={name}
            setName={setName}
            deviceIds={deviceIds}
            setDeviceIds={setDeviceIds}
            always={always}
            setAlways={setAlways}
          />
        );
    }
  };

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
        <NotificationsIcon sx={{ color: 'primary.main', fontSize: 22 }} />
        <Typography sx={{ fontSize: '1.125rem', fontWeight: 700, flexGrow: 1 }} noWrap>
          Alert
          {notification && (
            <Box component="span" sx={{ fontWeight: 400, color: 'text.secondary', ml: 1 }}>
              {notification.description}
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
              disabled={!loaded}
              onClick={() => setTab(entry.id)}
              sx={{
                height: 46,
                fontSize: '0.8125rem',
                fontWeight: 600,
                color: active ? 'primary.main' : '#4b5563',
                backgroundColor: active ? '#ffffff' : 'transparent',
                borderRight: '1px solid #dde3e8',
                boxShadow: active ? `inset 0 -3px 0 ${theme.palette.primary.main}` : 'none',
                '&:hover': { backgroundColor: active ? '#ffffff' : '#e6eaf0' },
              }}
            >
              {entry.label}
            </ButtonBase>
          );
        })}
      </Box>
      <DialogContent sx={{ px: 2.5, py: 2.5, minHeight: 260 }}>
        {loaded ? (
          renderTab()
        ) : (
          <Box sx={{ display: 'flex', justifyContent: 'center', py: 6 }}>
            <CircularProgress size={28} />
          </Box>
        )}
      </DialogContent>
      <DialogActions
        sx={{ px: 2.5, pb: 2.5, pt: 0, gap: 1, '& .MuiButton-root': { minWidth: 80 } }}
      >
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
          disabled={!loaded || saving}
          startIcon={saving ? <CircularProgress size={16} color="inherit" /> : null}
        >
          Save
        </Button>
      </DialogActions>
    </Dialog>
  );
};

export default AlertDialog;
