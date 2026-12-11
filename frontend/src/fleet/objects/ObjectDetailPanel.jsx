import { useState } from 'react';
import { useSelector } from 'react-redux';
import { useNavigate } from 'react-router-dom';
import { Box, IconButton, Paper, Tooltip, Typography } from '@mui/material';
import { makeStyles } from 'tss-react/mui';
import CloseIcon from '@mui/icons-material/Close';
import ExpandLessIcon from '@mui/icons-material/ExpandLess';
import ExpandMoreIcon from '@mui/icons-material/ExpandMore';
import NavigationIcon from '@mui/icons-material/Navigation';
import SensorsIcon from '@mui/icons-material/Sensors';
import BuildIcon from '@mui/icons-material/Build';
import VideocamIcon from '@mui/icons-material/Videocam';
import HistoryIcon from '@mui/icons-material/History';
import SendIcon from '@mui/icons-material/Send';
import EditIcon from '@mui/icons-material/Edit';
import ShareIcon from '@mui/icons-material/Share';
import MapIcon from '@mui/icons-material/Map';
import dayjs from 'dayjs';
import duration from 'dayjs/plugin/duration';
import { useAsyncTask } from '../../reactHelper';
import fetchOrThrow from '../../common/util/fetchOrThrow';
import PositionValue from '../../common/components/PositionValue';
import AddressValue from '../../common/components/AddressValue';
import usePositionAttributes from '../../common/attributes/usePositionAttributes';
import { useTranslation } from '../../common/components/LocalizationProvider';
import { formatTime } from '../../common/util/formatter';
import { useDeviceReadonly, useFeature, useRestriction } from '../../common/util/permissions';
import { useObjectDialog } from './ObjectDialogContext';

dayjs.extend(duration);

const sensorKeys = [
  'speed',
  'totalDistance',
  'odometer',
  'ignition',
  'motion',
  'batteryLevel',
  'battery',
  'power',
  'rssi',
  'sat',
  'fuel',
  'temp1',
  'hours',
];

const useStyles = makeStyles()((theme, { left }) => ({
  root: {
    position: 'fixed',
    left: left + 12,
    right: 12,
    bottom: 12,
    zIndex: 5,
    pointerEvents: 'auto',
    borderRadius: 12,
    border: '1px solid #dde3e8',
    overflow: 'hidden',
    [theme.breakpoints.down('md')]: {
      left: 8,
      right: 8,
      bottom: 8,
    },
  },
  widgets: {
    display: 'flex',
    gap: theme.spacing(1),
    padding: theme.spacing(1),
    overflowX: 'auto',
  },
  widget: {
    flex: '0 0 auto',
    minWidth: 280,
    maxWidth: 380,
    border: '1px solid #e5eaf0',
    borderRadius: 10,
    backgroundColor: '#ffffff',
  },
  widgetHeader: {
    display: 'flex',
    alignItems: 'center',
    gap: theme.spacing(1),
    padding: theme.spacing(1, 1.5),
    borderBottom: '1px solid #eef2f6',
    '& svg': {
      fontSize: 16,
      color: '#2563eb',
    },
  },
  widgetTitle: {
    fontWeight: 600,
    fontSize: '0.875rem',
    flexGrow: 1,
  },
  widgetBody: {
    padding: theme.spacing(1, 1.5),
    maxHeight: 150,
    overflowY: 'auto',
  },
  row: {
    display: 'grid',
    gridTemplateColumns: '110px minmax(0, 1fr)',
    gap: theme.spacing(1),
    padding: theme.spacing(0.5, 0),
    borderBottom: '1px solid #f3f5f8',
    fontSize: '0.8125rem',
    '&:last-child': {
      borderBottom: 'none',
    },
  },
  label: {
    color: '#4c4e61',
    fontWeight: 500,
  },
  value: {
    color: '#30313d',
    overflow: 'hidden',
    textOverflow: 'ellipsis',
  },
  actions: {
    display: 'flex',
    flexDirection: 'column',
    justifyContent: 'flex-start',
    gap: theme.spacing(0.5),
    padding: theme.spacing(1, 0.5),
    borderLeft: '1px solid #eef2f6',
  },
  statusDot: {
    width: 8,
    height: 8,
    borderRadius: '50%',
  },
}));

const Row = ({ label, children }) => {
  const { classes } = useStyles({ left: 0 });
  return (
    <div className={classes.row}>
      <span className={classes.label}>{label}</span>
      <span className={classes.value}>{children}</span>
    </div>
  );
};

const Widget = ({ icon, title, action, children }) => {
  const { classes } = useStyles({ left: 0 });
  return (
    <div className={classes.widget}>
      <div className={classes.widgetHeader}>
        {icon}
        <Typography className={classes.widgetTitle}>{title}</Typography>
        {action}
      </div>
      <div className={classes.widgetBody}>{children}</div>
    </div>
  );
};

const statusColor = { online: '#22c55e', offline: '#ef4444', unknown: '#9ca3af' };

const ObjectDetailPanel = ({ deviceId, position, left, onClose }) => {
  const imeiVisible = useFeature('device.imei');
  const { classes } = useStyles({ left });
  const navigate = useNavigate();
  const { openObjectDialog } = useObjectDialog();
  const t = useTranslation();
  const positionAttributes = usePositionAttributes(t);
  const readonly = useRestriction('readonly');
  const deviceReadonly = useDeviceReadonly();

  const device = useSelector((state) => state.devices.items[deviceId]);
  const drivers = useSelector((state) => state.drivers.items);

  const [expanded, setExpanded] = useState(true);
  const [stoppedSince, setStoppedSince] = useState(null);
  const [maintenances, setMaintenances] = useState([]);
  const [customSensors, setCustomSensors] = useState([]);

  useAsyncTask(
    async ({ signal }) => {
      setStoppedSince(null);
      const to = dayjs();
      const query = new URLSearchParams({
        deviceId,
        from: to.subtract(7, 'day').toISOString(),
        to: to.toISOString(),
      });
      query.append('type', 'deviceMoving');
      query.append('type', 'deviceStopped');
      const response = await fetchOrThrow(`api/reports/events?${query.toString()}`, {
        headers: { Accept: 'application/json' },
        signal,
      });
      const events = await response.json();
      const last = events[events.length - 1];
      if (last?.type === 'deviceStopped') {
        setStoppedSince(last.eventTime);
      }
    },
    [deviceId],
  );

  useAsyncTask(
    async ({ signal }) => {
      const response = await fetchOrThrow(`api/maintenance?deviceId=${deviceId}`, { signal });
      setMaintenances(await response.json());
    },
    [deviceId],
  );

  useAsyncTask(
    async ({ signal }) => {
      const response = await fetchOrThrow(`api/attributes/computed?deviceId=${deviceId}`, {
        signal,
      });
      setCustomSensors(await response.json());
    },
    [deviceId],
  );

  if (!device) return null;

  const driverId = position?.attributes?.driverUniqueId;
  const driverName = driverId ? drivers[driverId]?.name || driverId : '—';
  const moving = position && position.speed > 1;
  const stopDuration =
    !moving && stoppedSince
      ? (() => {
          const d = dayjs.duration(dayjs().diff(dayjs(stoppedSince)));
          const hours = Math.floor(d.asHours());
          return `${hours}h ${d.minutes()}min ${d.seconds()}s`;
        })()
      : moving
        ? 'Moving'
        : '—';

  const customLabels = Object.fromEntries(
    customSensors.map((item) => [item.attribute, item.description]),
  );
  const sensors = position
    ? [...new Set([...sensorKeys, ...Object.keys(customLabels)])].filter(
        (key) => position.hasOwnProperty(key) || position.attributes.hasOwnProperty(key),
      )
    : [];

  const serviceRemaining = (item) => {
    if (!position) return '—';
    const current = item.type?.endsWith('Time')
      ? Date.now()
      : (position.attributes[item.type] ?? position[item.type]);
    if (current == null || !item.period) return '—';
    const next = item.start + Math.ceil((current - item.start) / item.period) * item.period;
    const remaining = next - current;
    if (item.type?.endsWith('Time')) {
      return `${Math.max(0, Math.round(remaining / 86400000))} days`;
    }
    if (item.type === 'totalDistance' || item.type === 'odometer') {
      return `${Math.max(0, Math.round(remaining / 1000))} km`;
    }
    if (item.type === 'hours') {
      return `${Math.max(0, Math.round(remaining / 3600000))} h`;
    }
    return Math.max(0, Math.round(remaining));
  };

  return (
    <Paper elevation={3} className={classes.root}>
      <Box sx={{ display: 'flex' }}>
        {expanded && (
          <div className={classes.widgets} style={{ flexGrow: 1 }}>
            <Widget
              icon={<NavigationIcon />}
              title={device.name}
              action={
                <span
                  className={classes.statusDot}
                  style={{ backgroundColor: statusColor[device.status] || statusColor.unknown }}
                />
              }
            >
              <Row label="Address">
                {position ? (
                  <AddressValue
                    latitude={position.latitude}
                    longitude={position.longitude}
                    originalAddress={position.address}
                  />
                ) : (
                  '—'
                )}
              </Row>
              <Row label="Time">{formatTime(position?.fixTime, 'seconds') || '—'}</Row>
              <Row label="Stop duration">{stopDuration}</Row>
              <Row label="Driver">{driverName}</Row>
              {imeiVisible && <Row label="IMEI">{device.uniqueId}</Row>}
            </Widget>
            <Widget
              icon={<SensorsIcon />}
              title="Sensors"
              action={
                <Tooltip title="Configure sensors">
                  <IconButton size="small" onClick={() => navigate(`/objects/${deviceId}/sensors`)}>
                    <EditIcon fontSize="small" />
                  </IconButton>
                </Tooltip>
              }
            >
              {sensors.length ? (
                sensors.map((key) => (
                  <Row key={key} label={customLabels[key] || positionAttributes[key]?.name || key}>
                    <PositionValue
                      position={position}
                      property={position.hasOwnProperty(key) ? key : null}
                      attribute={position.hasOwnProperty(key) ? null : key}
                    />
                  </Row>
                ))
              ) : (
                <Typography variant="body2" color="text.secondary">
                  No sensor data
                </Typography>
              )}
            </Widget>
            <Widget
              icon={<BuildIcon />}
              title="Services"
              action={
                !readonly && (
                  <Tooltip title="Manage services">
                    <IconButton size="small" onClick={() => navigate('/settings/maintenances')}>
                      <EditIcon fontSize="small" />
                    </IconButton>
                  </Tooltip>
                )
              }
            >
              {maintenances.length ? (
                maintenances.map((item) => (
                  <Row key={item.id} label={item.name}>
                    {serviceRemaining(item)}
                  </Row>
                ))
              ) : (
                <Typography variant="body2" color="text.secondary">
                  No services
                </Typography>
              )}
            </Widget>
            <Widget icon={<VideocamIcon />} title="Cameras">
              {position?.protocol === 'jt808' ? (
                <Typography
                  variant="body2"
                  sx={{ cursor: 'pointer', color: '#2563eb' }}
                  onClick={() => navigate(`/stream?deviceId=${deviceId}`)}
                >
                  Open live video
                </Typography>
              ) : (
                <Typography variant="body2" color="text.secondary">
                  No camera for this object
                </Typography>
              )}
            </Widget>
          </div>
        )}
        {!expanded && (
          <Box sx={{ flexGrow: 1, display: 'flex', alignItems: 'center', px: 2 }}>
            <Typography sx={{ fontWeight: 600 }}>{device.name}</Typography>
          </Box>
        )}
        <div className={classes.actions}>
          <Tooltip title={expanded ? 'Collapse' : 'Expand'} placement="left">
            <IconButton size="small" onClick={() => setExpanded(!expanded)}>
              {expanded ? <ExpandMoreIcon fontSize="small" /> : <ExpandLessIcon fontSize="small" />}
            </IconButton>
          </Tooltip>
          <Tooltip title="History" placement="left">
            <IconButton size="small" onClick={() => navigate(`/history?deviceId=${deviceId}`)}>
              <HistoryIcon fontSize="small" />
            </IconButton>
          </Tooltip>
          {!readonly && (
            <Tooltip title="Send command" placement="left">
              <IconButton
                size="small"
                onClick={() => navigate(`/settings/device/${deviceId}/command`)}
              >
                <SendIcon fontSize="small" />
              </IconButton>
            </Tooltip>
          )}
          {!deviceReadonly && (
            <Tooltip title="Edit object" placement="left">
              <IconButton size="small" onClick={() => openObjectDialog({ deviceId })}>
                <EditIcon fontSize="small" />
              </IconButton>
            </Tooltip>
          )}
          {!readonly && (
            <Tooltip title="Share" placement="left">
              <IconButton
                size="small"
                onClick={() => navigate(`/settings/device/${deviceId}/share`)}
              >
                <ShareIcon fontSize="small" />
              </IconButton>
            </Tooltip>
          )}
          {position && (
            <Tooltip title="Street view" placement="left">
              <IconButton
                size="small"
                component="a"
                target="_blank"
                href={`https://www.google.com/maps/@?api=1&map_action=pano&viewpoint=${position.latitude}%2C${position.longitude}`}
              >
                <MapIcon fontSize="small" />
              </IconButton>
            </Tooltip>
          )}
          <Tooltip title="Close" placement="left">
            <IconButton size="small" onClick={onClose}>
              <CloseIcon fontSize="small" />
            </IconButton>
          </Tooltip>
        </div>
      </Box>
    </Paper>
  );
};

export default ObjectDetailPanel;
