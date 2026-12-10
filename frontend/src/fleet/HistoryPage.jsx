import { useEffect, useMemo, useRef, useState } from 'react';
import { useSelector } from 'react-redux';
import { useSearchParams } from 'react-router-dom';
import {
  Box,
  Button,
  IconButton,
  List,
  ListItemButton,
  ListItemText,
  MenuItem,
  Paper,
  Slider,
  Tab,
  Tabs,
  TextField,
  Typography,
} from '@mui/material';
import { makeStyles } from 'tss-react/mui';
import PlayArrowIcon from '@mui/icons-material/PlayArrow';
import PauseIcon from '@mui/icons-material/Pause';
import SkipPreviousIcon from '@mui/icons-material/SkipPrevious';
import SkipNextIcon from '@mui/icons-material/SkipNext';
import DownloadIcon from '@mui/icons-material/Download';
import dayjs from 'dayjs';
import MapView from '../map/core/MapView';
import MapRoutePath from '../map/MapRoutePath';
import MapMarkers from '../map/MapMarkers';
import MapPositionMarkers from '../map/MapPositionMarkers';
import MapCamera from '../map/MapCamera';
import MapGeofence from '../map/MapGeofence';
import MapScale from '../map/MapScale';
import MapPadding from '../map/MapPadding';
import { useCatch } from '../reactHelper';
import fetchOrThrow from '../common/util/fetchOrThrow';
import {
  formatDistance,
  formatNotificationTitle,
  formatNumericHours,
  formatSpeed,
  formatTime,
} from '../common/util/formatter';
import { useAttributePreference } from '../common/util/preferences';
import { useTranslation } from '../common/components/LocalizationProvider';
import { eventIconKey } from '../map/core/preloadImages';
import { gpswoxTopbarHeight } from './GpswoxLayout';
import { useGpswoxLayout } from './GpswoxLayoutContext';

const panelWidth = 360;

const presets = {
  today: () => [dayjs().startOf('day'), dayjs()],
  yesterday: () => [dayjs().subtract(1, 'day').startOf('day'), dayjs().startOf('day')],
  last2: () => [dayjs().subtract(2, 'day').startOf('day'), dayjs()],
  last7: () => [dayjs().subtract(7, 'day').startOf('day'), dayjs()],
};

const useStyles = makeStyles()((theme, { left, top }) => ({
  root: {
    height: '100%',
  },
  panel: {
    position: 'fixed',
    left: left + 12,
    top: top + 12,
    width: panelWidth,
    maxHeight: `calc(100% - ${top + 24}px)`,
    zIndex: 3,
    display: 'flex',
    flexDirection: 'column',
    borderRadius: 12,
    border: '1px solid #dde3e8',
    overflow: 'hidden',
    [theme.breakpoints.down('md')]: {
      left: 8,
      right: 8,
      width: 'auto',
      maxHeight: '55%',
    },
  },
  section: {
    padding: theme.spacing(1.5),
    display: 'flex',
    flexDirection: 'column',
    gap: theme.spacing(1.5),
    borderBottom: '1px solid #eef2f6',
  },
  summary: {
    display: 'grid',
    gridTemplateColumns: '1fr 1fr',
    gap: theme.spacing(1),
  },
  stat: {
    backgroundColor: '#f8fafd',
    borderRadius: 8,
    padding: theme.spacing(1),
  },
  statLabel: {
    fontSize: '0.6875rem',
    color: '#8a8d9f',
    textTransform: 'uppercase',
  },
  statValue: {
    fontSize: '0.9375rem',
    fontWeight: 600,
    color: '#30313d',
  },
  controls: {
    display: 'flex',
    alignItems: 'center',
    gap: theme.spacing(0.5),
  },
  list: {
    overflowY: 'auto',
    flexGrow: 1,
    minHeight: 120,
  },
}));

const Stat = ({ label, value }) => {
  const { classes } = useStyles({ left: 0, top: 0 });
  return (
    <div className={classes.stat}>
      <div className={classes.statLabel}>{label}</div>
      <div className={classes.statValue}>{value}</div>
    </div>
  );
};

const HistoryPage = () => {
  const t = useTranslation();
  const gpswox = useGpswoxLayout();
  const left = gpswox?.enabled ? gpswox.width : 0;
  const top = gpswox?.enabled ? gpswoxTopbarHeight : 0;
  const { classes } = useStyles({ left, top });
  const [searchParams] = useSearchParams();

  const devices = useSelector((state) => state.devices.items);
  const selectedId = useSelector((state) => state.devices.selectedId);
  const distanceUnit = useAttributePreference('distanceUnit');
  const speedUnit = useAttributePreference('speedUnit');

  const deviceList = useMemo(
    () => Object.values(devices).sort((a, b) => a.name.localeCompare(b.name)),
    [devices],
  );

  const [deviceId, setDeviceId] = useState(searchParams.get('deviceId') || selectedId || '');
  const [preset, setPreset] = useState('today');
  const [customFrom, setCustomFrom] = useState(() =>
    dayjs().startOf('day').format('YYYY-MM-DDTHH:mm'),
  );
  const [customTo, setCustomTo] = useState(() => dayjs().format('YYYY-MM-DDTHH:mm'));
  const [loading, setLoading] = useState(false);
  const [range, setRange] = useState(null);

  const [positions, setPositions] = useState([]);
  const [stops, setStops] = useState([]);
  const [events, setEvents] = useState([]);
  const [summary, setSummary] = useState(null);

  const [index, setIndex] = useState(0);
  const [playing, setPlaying] = useState(false);
  const [speed, setSpeed] = useState(1);
  const [tab, setTab] = useState('stops');
  const [focus, setFocus] = useState(null);
  const timerRef = useRef();

  useEffect(() => {
    if (playing && positions.length) {
      timerRef.current = setInterval(() => {
        setIndex((value) => {
          if (value >= positions.length - 1) {
            setPlaying(false);
            return value;
          }
          return value + 1;
        });
      }, 500 / speed);
    }
    return () => clearInterval(timerRef.current);
  }, [playing, positions, speed]);

  const show = useCatch(async () => {
    if (!deviceId) return;
    const [from, to] =
      preset === 'custom' ? [dayjs(customFrom), dayjs(customTo)] : presets[preset]();
    const query = new URLSearchParams({
      deviceId,
      from: from.toISOString(),
      to: to.toISOString(),
    });
    const headers = { Accept: 'application/json' };
    setLoading(true);
    setPlaying(false);
    try {
      const [positionsResponse, stopsResponse, eventsResponse, summaryResponse] = await Promise.all(
        [
          fetchOrThrow(`api/positions?${query.toString()}`),
          fetchOrThrow(`api/reports/stops?${query.toString()}`, { headers }),
          fetchOrThrow(`api/reports/events?${query.toString()}`, { headers }),
          fetchOrThrow(`api/reports/summary?${query.toString()}`, { headers }),
        ],
      );
      setPositions(await positionsResponse.json());
      setStops(await stopsResponse.json());
      setEvents(await eventsResponse.json());
      const summaries = await summaryResponse.json();
      setSummary(summaries[0] || null);
      setIndex(0);
      setFocus(null);
      setRange({ from, to });
    } finally {
      setLoading(false);
    }
  });

  const download = () => {
    const query = new URLSearchParams({
      deviceId,
      from: range.from.toISOString(),
      to: range.to.toISOString(),
    });
    window.location.assign(`api/positions/kml?${query.toString()}`);
  };

  const stopMarkers = stops.map((stop, i) => ({
    id: `stop-${i}`,
    latitude: stop.latitude,
    longitude: stop.longitude,
    image: 'finish-error',
    title: `P${i + 1}`,
  }));

  const endpoints = positions.length
    ? [
        {
          id: 'start',
          latitude: positions[0].latitude,
          longitude: positions[0].longitude,
          image: 'start-success',
        },
        {
          id: 'end',
          latitude: positions[positions.length - 1].latitude,
          longitude: positions[positions.length - 1].longitude,
          image: 'finish-info',
        },
      ]
    : [];

  const eventMarkers = events
    .map((event) => {
      const position = positions.find((p) => p.id === event.positionId);
      return position
        ? {
            id: `event-${event.id}`,
            latitude: position.latitude,
            longitude: position.longitude,
            image: eventIconKey(event.type),
          }
        : null;
    })
    .filter(Boolean);

  const current = positions[index];
  const stopDuration = stops.reduce((sum, stop) => sum + (stop.duration || 0), 0);
  // Time between consecutive points where the object was moving (speed above ~1 knot).
  const moveDuration = positions.reduce((sum, position, i) => {
    if (i === 0 || positions[i - 1].speed <= 1) return sum;
    return sum + (new Date(position.fixTime) - new Date(positions[i - 1].fixTime));
  }, 0);

  return (
    <div className={classes.root}>
      <MapView>
        <MapGeofence />
        <MapRoutePath positions={positions} />
        <MapMarkers markers={[...endpoints, ...stopMarkers, ...eventMarkers]} showTitles />
        {current && <MapPositionMarkers positions={[current]} titleField="fixTime" />}
      </MapView>
      <MapScale />
      {positions.length > 0 && !focus && <MapCamera positions={positions} />}
      {focus && <MapCamera latitude={focus.latitude} longitude={focus.longitude} />}
      <MapPadding start={panelWidth + 24} />

      <Paper elevation={2} className={classes.panel}>
        <div className={classes.section}>
          <Typography variant="subtitle1" sx={{ fontWeight: 700 }}>
            History
          </Typography>
          <TextField
            select
            size="small"
            label="Object"
            value={deviceId}
            onChange={(event) => setDeviceId(event.target.value)}
          >
            {deviceList.map((device) => (
              <MenuItem key={device.id} value={device.id}>
                {device.name}
              </MenuItem>
            ))}
          </TextField>
          <TextField
            select
            size="small"
            label="Period"
            value={preset}
            onChange={(event) => setPreset(event.target.value)}
          >
            <MenuItem value="today">Today</MenuItem>
            <MenuItem value="yesterday">Yesterday</MenuItem>
            <MenuItem value="last2">Last 2 days</MenuItem>
            <MenuItem value="last7">Last 7 days</MenuItem>
            <MenuItem value="custom">Custom</MenuItem>
          </TextField>
          {preset === 'custom' && (
            <Box sx={{ display: 'flex', gap: 1 }}>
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
            </Box>
          )}
          <Box sx={{ display: 'flex', gap: 1 }}>
            <Button variant="contained" fullWidth disabled={!deviceId || loading} onClick={show}>
              {loading ? 'Loading…' : 'Show'}
            </Button>
            {range && positions.length > 0 && (
              <IconButton onClick={download} title="Download KML">
                <DownloadIcon />
              </IconButton>
            )}
          </Box>
        </div>

        {range && (
          <div className={classes.section}>
            <div className={classes.summary}>
              <Stat
                label="Distance"
                value={summary ? formatDistance(summary.distance, distanceUnit, t) : '—'}
              />
              <Stat
                label="Top speed"
                value={summary ? formatSpeed(summary.maxSpeed, speedUnit, t) : '—'}
              />
              <Stat label="Move duration" value={formatNumericHours(moveDuration, t)} />
              <Stat label="Stop duration" value={formatNumericHours(stopDuration, t)} />
            </div>
            {positions.length > 0 ? (
              <>
                <Slider
                  size="small"
                  min={0}
                  max={positions.length - 1}
                  value={index}
                  onChange={(_, value) => setIndex(value)}
                />
                <div className={classes.controls}>
                  <IconButton
                    size="small"
                    onClick={() => setIndex(Math.max(0, index - 1))}
                    disabled={playing}
                  >
                    <SkipPreviousIcon />
                  </IconButton>
                  <IconButton size="small" onClick={() => setPlaying(!playing)}>
                    {playing ? <PauseIcon /> : <PlayArrowIcon />}
                  </IconButton>
                  <IconButton
                    size="small"
                    onClick={() => setIndex(Math.min(positions.length - 1, index + 1))}
                    disabled={playing}
                  >
                    <SkipNextIcon />
                  </IconButton>
                  <TextField
                    select
                    size="small"
                    value={speed}
                    onChange={(event) => setSpeed(event.target.value)}
                    sx={{ width: 80 }}
                  >
                    {[1, 2, 5, 10].map((value) => (
                      <MenuItem key={value} value={value}>
                        {value}x
                      </MenuItem>
                    ))}
                  </TextField>
                  <Typography variant="caption" sx={{ marginLeft: 'auto', textAlign: 'right' }}>
                    {formatTime(current?.fixTime, 'seconds')}
                    <br />
                    {current ? formatSpeed(current.speed, speedUnit, t) : ''}
                  </Typography>
                </div>
              </>
            ) : (
              <Typography variant="body2" color="text.secondary">
                No positions in this period.
              </Typography>
            )}
          </div>
        )}

        {range && (
          <>
            <Tabs value={tab} onChange={(_, value) => setTab(value)} variant="fullWidth">
              <Tab value="stops" label={`Stops (${stops.length})`} />
              <Tab value="events" label={`Events (${events.length})`} />
            </Tabs>
            <List dense className={classes.list}>
              {tab === 'stops' &&
                stops.map((stop, i) => (
                  <ListItemButton
                    key={stop.startTime}
                    onClick={() => setFocus({ latitude: stop.latitude, longitude: stop.longitude })}
                  >
                    <ListItemText
                      primary={`P${i + 1} · ${formatNumericHours(stop.duration, t)}`}
                      secondary={`${formatTime(stop.startTime, 'minutes')} – ${formatTime(stop.endTime, 'minutes')}${stop.address ? ` · ${stop.address}` : ''}`}
                    />
                  </ListItemButton>
                ))}
              {tab === 'events' &&
                events.map((event) => {
                  const position = positions.find((p) => p.id === event.positionId);
                  return (
                    <ListItemButton
                      key={event.id}
                      disabled={!position}
                      onClick={() =>
                        position &&
                        setFocus({ latitude: position.latitude, longitude: position.longitude })
                      }
                    >
                      <ListItemText
                        primary={formatNotificationTitle(t, {
                          type: event.type,
                          attributes: { alarms: event.attributes?.alarm },
                        })}
                        secondary={formatTime(event.eventTime, 'seconds')}
                      />
                    </ListItemButton>
                  );
                })}
            </List>
          </>
        )}
      </Paper>
    </div>
  );
};

export default HistoryPage;
