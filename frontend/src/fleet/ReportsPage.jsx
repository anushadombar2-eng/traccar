import { useMemo, useReducer, useState } from 'react';
import { useSelector } from 'react-redux';
import { useNavigate } from 'react-router-dom';
import {
  Alert,
  Autocomplete,
  Box,
  Button,
  IconButton,
  MenuItem,
  Paper,
  Tab,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TableRow,
  Tabs,
  TextField,
  Typography,
} from '@mui/material';
import DeleteIcon from '@mui/icons-material/Delete';
import TableChartIcon from '@mui/icons-material/TableChart';
import PictureAsPdfIcon from '@mui/icons-material/PictureAsPdf';
import dayjs from 'dayjs';
import FleetPage from './FleetPage';
import { useAsyncTask, useCatch } from '../reactHelper';
import fetchOrThrow from '../common/util/fetchOrThrow';
import useReportExport from '../reports/common/useReportExport';
import scheduleReport from '../reports/common/scheduleReport';
import {
  formatDistance,
  formatNotificationTitle,
  formatNumericHours,
  formatSpeed,
  formatTime,
  formatVolume,
} from '../common/util/formatter';
import { useAttributePreference } from '../common/util/preferences';
import { useTranslation } from '../common/components/LocalizationProvider';
import { useRestriction } from '../common/util/permissions';

const presets = {
  today: ['Today', () => [dayjs().startOf('day'), dayjs()]],
  yesterday: [
    'Yesterday',
    () => [dayjs().subtract(1, 'day').startOf('day'), dayjs().startOf('day')],
  ],
  thisWeek: ['This week', () => [dayjs().startOf('week'), dayjs()]],
  lastWeek: [
    'Last week',
    () => [dayjs().subtract(1, 'week').startOf('week'), dayjs().startOf('week')],
  ],
  thisMonth: ['This month', () => [dayjs().startOf('month'), dayjs()]],
  lastMonth: [
    'Last month',
    () => [dayjs().subtract(1, 'month').startOf('month'), dayjs().startOf('month')],
  ],
  custom: ['Custom', null],
};

// Each GPSWox-style report type maps to a Traccar report endpoint.
const reportTypes = {
  general: { label: 'General information', endpoint: 'summary', schedule: 'summary' },
  generalDaily: {
    label: 'General information (daily)',
    endpoint: 'summary',
    params: { daily: true },
    schedule: 'summary',
  },
  drivesStops: { label: 'Drives and stops', endpoint: 'drivesStops', schedule: 'trips' },
  travelSheet: { label: 'Travel sheet', endpoint: 'trips', schedule: 'trips' },
  stops: { label: 'Stops', endpoint: 'stops', schedule: 'stops' },
  overspeeds: {
    label: 'Overspeeds',
    endpoint: 'events',
    eventTypes: ['deviceOverspeed'],
    schedule: 'events',
  },
  ignition: {
    label: 'Ignition on/off',
    endpoint: 'events',
    eventTypes: ['ignitionOn', 'ignitionOff'],
    schedule: 'events',
  },
  events: { label: 'Events', endpoint: 'events', eventTypes: [], schedule: 'events' },
  geofences: { label: 'Geofence in/out', endpoint: 'geofences', schedule: null },
  route: { label: 'Route (positions)', endpoint: 'route', schedule: 'route' },
};

const ReportsPage = () => {
  const navigate = useNavigate();
  const t = useTranslation();
  const exportReport = useReportExport();
  const readonly = useRestriction('readonly');

  const devices = useSelector((state) => state.devices.items);
  const groups = useSelector((state) => state.groups.items);
  const geofences = useSelector((state) => state.geofences.items);
  const calendars = useSelector((state) => state.calendars.items);

  const distanceUnit = useAttributePreference('distanceUnit');
  const speedUnit = useAttributePreference('speedUnit');
  const volumeUnit = useAttributePreference('volumeUnit');

  const deviceOptions = useMemo(
    () => Object.values(devices).sort((a, b) => a.name.localeCompare(b.name)),
    [devices],
  );
  const groupOptions = useMemo(() => Object.values(groups), [groups]);

  const [tab, setTab] = useState('generate');
  const [type, setType] = useState('general');
  const [selectedDevices, setSelectedDevices] = useState([]);
  const [selectedGroups, setSelectedGroups] = useState([]);
  const [preset, setPreset] = useState('today');
  const [customFrom, setCustomFrom] = useState(() =>
    dayjs().startOf('day').format('YYYY-MM-DDTHH:mm'),
  );
  const [customTo, setCustomTo] = useState(() => dayjs().format('YYYY-MM-DDTHH:mm'));
  const [speedLimit, setSpeedLimit] = useState('');
  const [loading, setLoading] = useState(false);
  const [result, setResult] = useState(null);

  const [description, setDescription] = useState('');
  const [calendarId, setCalendarId] = useState('');
  const [scheduledKey, reloadScheduled] = useReducer((value) => value + 1, 0);
  const [scheduled, setScheduled] = useState([]);

  const definition = reportTypes[type];

  const range = () =>
    preset === 'custom' ? [dayjs(customFrom), dayjs(customTo)] : presets[preset][1]();

  const query = (extra = {}) => {
    const [from, to] = range();
    const params = new URLSearchParams({ from: from.toISOString(), to: to.toISOString() });
    selectedDevices.forEach((device) => params.append('deviceId', device.id));
    selectedGroups.forEach((group) => params.append('groupId', group.id));
    Object.entries({ ...definition.params, ...extra }).forEach(([key, value]) =>
      params.append(key, value),
    );
    (definition.eventTypes || []).forEach((eventType) => params.append('type', eventType));
    if (definition.endpoint === 'events' && !definition.eventTypes?.length) {
      params.append('type', 'allEvents');
    }
    if (definition.endpoint === 'geofences') {
      // The server only reports geofences that are listed explicitly.
      Object.keys(geofences).forEach((id) => params.append('geofenceId', id));
    }
    return params.toString();
  };

  const fetchReport = async (endpoint) => {
    const response = await fetchOrThrow(`api/reports/${endpoint}?${query()}`, {
      headers: { Accept: 'application/json' },
    });
    return response.json();
  };

  const name = (item) => devices[item.deviceId]?.name || item.deviceName || item.deviceId;

  // Builds rows keyed by column title, used for both the on-screen table and exports.
  const buildRows = async () => {
    switch (type) {
      case 'general':
      case 'generalDaily':
        return (await fetchReport('summary')).map((item) => ({
          Object: name(item),
          ...(type === 'generalDaily' ? { Date: formatTime(item.startTime, 'date') } : {}),
          Distance: formatDistance(item.distance, distanceUnit, t),
          'Top speed': formatSpeed(item.maxSpeed, speedUnit, t),
          'Average speed': formatSpeed(item.averageSpeed, speedUnit, t),
          'Engine hours': formatNumericHours(item.engineHours, t),
          'Fuel spent': formatVolume(item.spentFuel, volumeUnit, t),
          'Start odometer': formatDistance(item.startOdometer, distanceUnit, t),
          'End odometer': formatDistance(item.endOdometer, distanceUnit, t),
        }));
      case 'travelSheet':
        return (await fetchReport('trips')).map((item) => ({
          Object: name(item),
          'Start time': formatTime(item.startTime, 'minutes'),
          'Start address': item.startAddress || '',
          'End time': formatTime(item.endTime, 'minutes'),
          'End address': item.endAddress || '',
          Duration: formatNumericHours(item.duration, t),
          Distance: formatDistance(item.distance, distanceUnit, t),
          'Top speed': formatSpeed(item.maxSpeed, speedUnit, t),
          Driver: item.driverName || '',
        }));
      case 'stops':
        return (await fetchReport('stops')).map((item) => ({
          Object: name(item),
          'Start time': formatTime(item.startTime, 'minutes'),
          'End time': formatTime(item.endTime, 'minutes'),
          Duration: formatNumericHours(item.duration, t),
          Address: item.address || `${item.latitude.toFixed(5)}, ${item.longitude.toFixed(5)}`,
          'Engine hours': formatNumericHours(item.engineHours, t),
        }));
      case 'drivesStops': {
        const [trips, stops] = await Promise.all([fetchReport('trips'), fetchReport('stops')]);
        return [
          ...trips.map((item) => ({ kind: 'Drive', item })),
          ...stops.map((item) => ({ kind: 'Stop', item })),
        ]
          .sort(
            (a, b) =>
              name(a.item).localeCompare(name(b.item)) ||
              new Date(a.item.startTime) - new Date(b.item.startTime),
          )
          .map(({ kind, item }) => ({
            Object: name(item),
            Status: kind,
            'Start time': formatTime(item.startTime, 'minutes'),
            'End time': formatTime(item.endTime, 'minutes'),
            Duration: formatNumericHours(item.duration, t),
            Distance: kind === 'Drive' ? formatDistance(item.distance, distanceUnit, t) : '',
            'Top speed': kind === 'Drive' ? formatSpeed(item.maxSpeed, speedUnit, t) : '',
            Location:
              kind === 'Drive'
                ? `${item.startAddress || ''} to ${item.endAddress || ''}`
                : item.address || '',
          }));
      }
      case 'overspeeds':
      case 'ignition':
      case 'events': {
        let events = await fetchReport('events');
        if (type === 'overspeeds' && speedLimit) {
          // Optional extra threshold on top of the server's overspeed events.
          const factor = { kmh: 1.852, mph: 1.15078 }[speedUnit] || 1;
          const limit = Number(speedLimit) / factor;
          events = events.filter((event) => (event.attributes?.speed || 0) >= limit);
        }
        return events.map((event) => ({
          Object: name(event),
          Time: formatTime(event.eventTime, 'seconds'),
          Event: formatNotificationTitle(t, {
            type: event.type,
            attributes: { alarms: event.attributes?.alarm },
          }),
          ...(type === 'overspeeds'
            ? {
                Speed: event.attributes?.speed
                  ? formatSpeed(event.attributes.speed, speedUnit, t)
                  : '',
              }
            : {}),
          Geofence: event.geofenceId ? geofences[event.geofenceId]?.name || '' : '',
        }));
      }
      case 'geofences':
        return (await fetchReport('geofences')).map((item) => ({
          Object: name(item),
          Geofence: geofences[item.geofenceId]?.name || item.geofenceId,
          'Entered at': formatTime(item.startTime, 'seconds'),
          'Left at': formatTime(item.endTime, 'seconds'),
          Duration:
            item.startTime && item.endTime
              ? formatNumericHours(new Date(item.endTime) - new Date(item.startTime), t)
              : '',
        }));
      case 'route':
        return (await fetchReport('route')).map((position) => ({
          Object: name(position),
          Time: formatTime(position.fixTime, 'seconds'),
          Latitude: position.latitude.toFixed(6),
          Longitude: position.longitude.toFixed(6),
          Speed: formatSpeed(position.speed, speedUnit, t),
          Address: position.address || '',
        }));
      default:
        return [];
    }
  };

  const generate = useCatch(async () => {
    setLoading(true);
    try {
      const rows = await buildRows();
      const [from, to] = range();
      setResult({ rows, title: definition.label, from, to });
    } finally {
      setLoading(false);
    }
  });

  const exportAs = useCatch(async (format) => {
    const sheets = new Map();
    // One sheet per object, like GPSWox's per-object sections.
    result.rows.forEach((row) => {
      const key = String(row.Object);
      if (!sheets.has(key)) sheets.set(key, []);
      sheets.get(key).push(row);
    });
    const title = `${result.title}: ${result.from.format('YYYY-MM-DD HH:mm')} – ${result.to.format('YYYY-MM-DD HH:mm')}`;
    await exportReport(title, `report-${type}-${result.from.format('YYYYMMDD')}`, sheets, {
      format,
    });
  });

  useAsyncTask(
    async ({ signal }) => {
      void scheduledKey;
      const response = await fetchOrThrow('api/reports', { signal });
      setScheduled(await response.json());
    },
    [scheduledKey],
  );

  const saveSchedule = useCatch(async () => {
    await scheduleReport(
      selectedDevices.map((device) => device.id),
      selectedGroups.map((group) => group.id),
      {
        type: definition.schedule,
        description: description || definition.label,
        calendarId: Number(calendarId),
        attributes: definition.params?.daily ? { daily: true } : {},
      },
    );
    setDescription('');
    reloadScheduled();
    setTab('scheduled');
  });

  const removeSchedule = useCatch(async (id) => {
    if (!window.confirm('Delete this scheduled report?')) return;
    await fetchOrThrow(`api/reports/${id}`, { method: 'DELETE' });
    reloadScheduled();
  });

  const hasTargets = selectedDevices.length > 0 || selectedGroups.length > 0;
  const headers = result?.rows.length ? Object.keys(result.rows[0]) : [];

  return (
    <FleetPage title="Reports" subtitle="Generate, export and schedule fleet reports">
      <Tabs value={tab} onChange={(_, value) => setTab(value)} sx={{ mb: 2 }}>
        <Tab value="generate" label="Generate" />
        <Tab value="scheduled" label={`Scheduled (${scheduled.length})`} />
        <Tab value="advanced" label="Advanced reports" />
      </Tabs>

      {tab === 'generate' && (
        <>
          <Box
            sx={{
              display: 'grid',
              gridTemplateColumns: { xs: '1fr', md: 'repeat(3, minmax(0, 1fr))' },
              gap: 2,
              mb: 2,
            }}
          >
            <TextField
              select
              size="small"
              label="Report type"
              value={type}
              onChange={(event) => {
                setType(event.target.value);
                setResult(null);
              }}
            >
              {Object.entries(reportTypes).map(([key, value]) => (
                <MenuItem key={key} value={key}>
                  {value.label}
                </MenuItem>
              ))}
            </TextField>
            <Autocomplete
              multiple
              size="small"
              options={deviceOptions}
              getOptionLabel={(device) => device.name}
              value={selectedDevices}
              onChange={(_, value) => setSelectedDevices(value)}
              renderInput={(params) => <TextField {...params} label="Objects" />}
            />
            <Autocomplete
              multiple
              size="small"
              options={groupOptions}
              getOptionLabel={(group) => group.name}
              value={selectedGroups}
              onChange={(_, value) => setSelectedGroups(value)}
              renderInput={(params) => <TextField {...params} label="Groups" />}
            />
            <TextField
              select
              size="small"
              label="Period"
              value={preset}
              onChange={(event) => setPreset(event.target.value)}
            >
              {Object.entries(presets).map(([key, [label]]) => (
                <MenuItem key={key} value={key}>
                  {label}
                </MenuItem>
              ))}
            </TextField>
            {preset === 'custom' && (
              <>
                <TextField
                  size="small"
                  type="datetime-local"
                  label="From"
                  value={customFrom}
                  onChange={(event) => setCustomFrom(event.target.value)}
                  slotProps={{ inputLabel: { shrink: true } }}
                />
                <TextField
                  size="small"
                  type="datetime-local"
                  label="To"
                  value={customTo}
                  onChange={(event) => setCustomTo(event.target.value)}
                  slotProps={{ inputLabel: { shrink: true } }}
                />
              </>
            )}
            {type === 'overspeeds' && (
              <TextField
                size="small"
                type="number"
                label="Minimum speed (optional)"
                helperText="Overspeed events come from each object's speed limit setting"
                value={speedLimit}
                onChange={(event) => setSpeedLimit(event.target.value)}
              />
            )}
          </Box>
          <Box sx={{ display: 'flex', gap: 1, flexWrap: 'wrap', mb: 2 }}>
            <Button variant="contained" disabled={!hasTargets || loading} onClick={generate}>
              {loading ? 'Generating…' : 'Generate'}
            </Button>
            <Button
              variant="outlined"
              startIcon={<TableChartIcon />}
              disabled={!result?.rows.length}
              onClick={() => exportAs('xlsx')}
            >
              Excel
            </Button>
            <Button
              variant="outlined"
              startIcon={<PictureAsPdfIcon />}
              disabled={!result?.rows.length}
              onClick={() => exportAs('pdf')}
            >
              PDF
            </Button>
          </Box>
          {!hasTargets && (
            <Alert severity="info" sx={{ mb: 2 }}>
              Select at least one object or group.
            </Alert>
          )}

          {result && (
            <Paper variant="outlined">
              <Box sx={{ p: 1.5, borderBottom: '1px solid #eef2f6' }}>
                <Typography sx={{ fontWeight: 600 }}>{result.title}</Typography>
                <Typography variant="body2" color="text.secondary">
                  {result.from.format('YYYY-MM-DD HH:mm')} – {result.to.format('YYYY-MM-DD HH:mm')}{' '}
                  · {result.rows.length} rows
                </Typography>
              </Box>
              <TableContainer sx={{ maxHeight: 520 }}>
                <Table size="small" stickyHeader>
                  <TableHead>
                    <TableRow>
                      {headers.map((header) => (
                        <TableCell key={header}>{header}</TableCell>
                      ))}
                    </TableRow>
                  </TableHead>
                  <TableBody>
                    {result.rows.slice(0, 1000).map((row, index) => (
                      <TableRow key={index} hover>
                        {headers.map((header) => (
                          <TableCell key={header}>{row[header]}</TableCell>
                        ))}
                      </TableRow>
                    ))}
                  </TableBody>
                </Table>
              </TableContainer>
              {!result.rows.length && (
                <Typography color="text.secondary" align="center" sx={{ py: 4 }}>
                  No data for this period.
                </Typography>
              )}
              {result.rows.length > 1000 && (
                <Typography variant="body2" color="text.secondary" sx={{ p: 1.5 }}>
                  Showing the first 1000 rows. Export to see all {result.rows.length}.
                </Typography>
              )}
            </Paper>
          )}

          {!readonly && definition.schedule && (
            <Paper variant="outlined" sx={{ p: 2, mt: 2 }}>
              <Typography sx={{ fontWeight: 600, mb: 1 }}>Send this report by email</Typography>
              <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>
                The server emails a link to the report on the days set in the calendar. Email must
                be configured under Admin, Settings.
              </Typography>
              <Box sx={{ display: 'flex', gap: 1, flexWrap: 'wrap', alignItems: 'center' }}>
                <TextField
                  size="small"
                  label="Name"
                  value={description}
                  onChange={(event) => setDescription(event.target.value)}
                />
                <TextField
                  select
                  size="small"
                  label="Calendar"
                  value={calendarId}
                  onChange={(event) => setCalendarId(event.target.value)}
                  sx={{ minWidth: 200 }}
                >
                  {Object.values(calendars).map((calendar) => (
                    <MenuItem key={calendar.id} value={calendar.id}>
                      {calendar.name}
                    </MenuItem>
                  ))}
                </TextField>
                <Button
                  variant="outlined"
                  disabled={!hasTargets || !calendarId}
                  onClick={saveSchedule}
                >
                  Schedule
                </Button>
                {!Object.keys(calendars).length && (
                  <Button onClick={() => navigate('/settings/calendar')}>Create a calendar</Button>
                )}
              </Box>
            </Paper>
          )}
        </>
      )}

      {tab === 'scheduled' && (
        <TableContainer>
          <Table size="small">
            <TableHead>
              <TableRow>
                <TableCell>Name</TableCell>
                <TableCell>Type</TableCell>
                <TableCell>Calendar</TableCell>
                <TableCell align="right">Actions</TableCell>
              </TableRow>
            </TableHead>
            <TableBody>
              {scheduled.map((item) => (
                <TableRow key={item.id} hover>
                  <TableCell>{item.description}</TableCell>
                  <TableCell>{item.type}</TableCell>
                  <TableCell>{calendars[item.calendarId]?.name || '—'}</TableCell>
                  <TableCell align="right">
                    <IconButton
                      size="small"
                      color="error"
                      disabled={readonly}
                      onClick={() => removeSchedule(item.id)}
                    >
                      <DeleteIcon fontSize="small" />
                    </IconButton>
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
          {!scheduled.length && (
            <Typography color="text.secondary" align="center" sx={{ py: 4 }}>
              No scheduled reports.
            </Typography>
          )}
        </TableContainer>
      )}

      {tab === 'advanced' && (
        <Box sx={{ display: 'flex', flexDirection: 'column', gap: 1, alignItems: 'flex-start' }}>
          <Typography variant="body2" color="text.secondary">
            Detailed Traccar reports with maps, charts and column selection:
          </Typography>
          {[
            ['Combined', '/reports/combined'],
            ['Trips', '/reports/trips'],
            ['Stops', '/reports/stops'],
            ['Summary', '/reports/summary'],
            ['Events', '/reports/events'],
            ['Geofences', '/reports/geofences'],
            ['Chart', '/reports/chart'],
            ['Positions', '/reports/route'],
          ].map(([label, path]) => (
            <Button key={path} onClick={() => navigate(path)}>
              {label}
            </Button>
          ))}
        </Box>
      )}
    </FleetPage>
  );
};

export default ReportsPage;
