import { useMemo, useState } from 'react';
import { useDispatch, useSelector } from 'react-redux';
import { useNavigate } from 'react-router-dom';
import dayjs from 'dayjs';
import {
  Box,
  Button,
  Card,
  CardActions,
  CardContent,
  Chip,
  Divider,
  IconButton,
  InputAdornment,
  List,
  ListItemButton,
  ListItemText,
  OutlinedInput,
  Paper,
  Tooltip,
  Typography,
} from '@mui/material';
import { makeStyles } from 'tss-react/mui';
import CallIcon from '@mui/icons-material/Call';
import DirectionsIcon from '@mui/icons-material/Directions';
import HistoryIcon from '@mui/icons-material/History';
import LocalGasStationIcon from '@mui/icons-material/LocalGasStation';
import MapIcon from '@mui/icons-material/Map';
import RefreshIcon from '@mui/icons-material/Refresh';
import SearchIcon from '@mui/icons-material/Search';
import PageLayout from '../common/components/PageLayout';
import { useTranslation } from '../common/components/LocalizationProvider';
import { devicesActions } from '../store';
import { useAsyncTask } from '../reactHelper';
import fetchOrThrow from '../common/util/fetchOrThrow';
import { formatDistance, formatSpeed, formatTime } from '../common/util/formatter';
import { prefixString } from '../common/util/stringUtils';
import { useAttributePreference } from '../common/util/preferences';
import {
  alertEventTypes,
  driverName,
  driverPhone,
  fuelReading,
  fuelText,
  todayRange,
  vehicleState,
  vehicleStateColors,
  vehicleStateKeys,
} from './fleetStatus';

const useStyles = makeStyles()((theme) => ({
  content: {
    display: 'flex',
    flexDirection: 'column',
    gap: theme.spacing(2),
    padding: theme.spacing(2),
    paddingBottom: theme.spacing(4),
    [theme.breakpoints.up('md')]: {
      padding: theme.spacing(3),
    },
  },
  header: {
    padding: theme.spacing(2.5, 3),
    borderRadius: 20,
    color: theme.palette.common.white,
    background: `linear-gradient(135deg, ${theme.palette.primary.main}, ${theme.palette.primary.dark})`,
  },
  headerTop: {
    display: 'flex',
    alignItems: 'center',
    gap: theme.spacing(1),
  },
  liveDot: {
    display: 'inline-block',
    width: 8,
    height: 8,
    borderRadius: '50%',
    marginRight: theme.spacing(0.75),
  },
  headerStats: {
    display: 'grid',
    gridTemplateColumns: 'repeat(3, minmax(0, 1fr))',
    gap: theme.spacing(2),
    marginTop: theme.spacing(2),
  },
  tiles: {
    display: 'grid',
    gridTemplateColumns: 'repeat(5, minmax(0, 1fr))',
    gap: theme.spacing(1),
  },
  tile: {
    cursor: 'pointer',
    textAlign: 'center',
    padding: theme.spacing(1.25, 0.5),
    borderRadius: 14,
    border: `1px solid ${theme.palette.divider}`,
    backgroundColor: theme.palette.background.paper,
    transition: 'background-color 120ms',
  },
  main: {
    display: 'grid',
    gap: theme.spacing(2),
    gridTemplateColumns: 'minmax(0, 1fr)',
    [theme.breakpoints.up('lg')]: {
      gridTemplateColumns: 'minmax(0, 1fr) 340px',
      alignItems: 'start',
    },
  },
  cards: {
    display: 'grid',
    gap: theme.spacing(1.5),
    gridTemplateColumns: 'repeat(auto-fill, minmax(300px, 1fr))',
  },
  card: {
    borderLeft: '5px solid',
    cursor: 'pointer',
    display: 'flex',
    flexDirection: 'column',
  },
  cardStats: {
    display: 'grid',
    gridTemplateColumns: 'repeat(3, minmax(0, 1fr))',
    gap: theme.spacing(1),
    marginTop: theme.spacing(1.5),
  },
  address: {
    marginTop: theme.spacing(1),
    display: '-webkit-box',
    WebkitLineClamp: 2,
    WebkitBoxOrient: 'vertical',
    overflow: 'hidden',
  },
  actions: {
    marginTop: 'auto',
    justifyContent: 'space-around',
  },
}));

const StateBadge = ({ state, t }) => (
  <Chip
    size="small"
    label={t(vehicleStateKeys[state])}
    sx={{
      fontWeight: 700,
      color: vehicleStateColors[state],
      backgroundColor: `${vehicleStateColors[state]}22`,
    }}
  />
);

const Stat = ({ label, value }) => (
  <Box sx={{ minWidth: 0 }}>
    <Typography variant="caption" color="text.secondary" noWrap component="div">
      {label}
    </Typography>
    <Typography variant="subtitle2" sx={{ fontWeight: 700 }} noWrap>
      {value}
    </Typography>
  </Box>
);

const HomePage = () => {
  const { classes } = useStyles();
  const navigate = useNavigate();
  const dispatch = useDispatch();
  const t = useTranslation();

  const user = useSelector((state) => state.session.user);
  const socket = useSelector((state) => state.session.socket);
  const devices = useSelector((state) => state.devices.items);
  const positions = useSelector((state) => state.session.positions);
  const drivers = useSelector((state) => state.drivers.items);
  const speedUnit = useAttributePreference('speedUnit');
  const distanceUnit = useAttributePreference('distanceUnit');

  const [filter, setFilter] = useState(null);
  const [keyword, setKeyword] = useState('');
  const [summary, setSummary] = useState({});
  const [alerts, setAlerts] = useState([]);
  const [reload, setReload] = useState(0);

  const deviceIds = useMemo(() => Object.keys(devices).sort().join(','), [devices]);

  useAsyncTask(
    async ({ signal }) => {
      if (!deviceIds) return;
      const { from, to } = todayRange();
      const query = new URLSearchParams({ from: from.toISOString(), to: to.toISOString() });
      deviceIds.split(',').forEach((id) => query.append('deviceId', id));
      const headers = { Accept: 'application/json' };
      const summaryResponse = await fetchOrThrow(`api/reports/summary?${query}`, {
        headers,
        signal,
      });
      const items = await summaryResponse.json();
      setSummary(Object.fromEntries(items.map((item) => [item.deviceId, item])));
      alertEventTypes.forEach((type) => query.append('type', type));
      const eventsResponse = await fetchOrThrow(`api/reports/events?${query}`, {
        headers,
        signal,
      });
      const events = await eventsResponse.json();
      setAlerts(events.sort((a, b) => dayjs(b.eventTime).valueOf() - dayjs(a.eventTime).valueOf()));
    },
    // `reload` is bumped by the refresh button to fetch today's data again.
    // eslint-disable-next-line @eslint-react/exhaustive-deps
    [deviceIds, reload],
  );

  const states = useMemo(
    () =>
      Object.fromEntries(
        Object.values(devices).map((device) => [
          device.id,
          vehicleState(device, positions[device.id]),
        ]),
      ),
    [devices, positions],
  );

  const counts = useMemo(() => {
    const result = { running: 0, idle: 0, stopped: 0, offline: 0, noData: 0 };
    Object.values(states).forEach((state) => {
      result[state] += 1;
    });
    return result;
  }, [states]);

  const list = useMemo(() => {
    const order = { running: 0, idle: 1, stopped: 2, offline: 3, noData: 4 };
    const search = keyword.trim().toLowerCase();
    return Object.values(devices)
      .filter((device) => !filter || states[device.id] === filter)
      .filter(
        (device) =>
          !search ||
          device.name.toLowerCase().includes(search) ||
          device.uniqueId.toLowerCase().includes(search),
      )
      .sort((a, b) => order[states[a.id]] - order[states[b.id]] || a.name.localeCompare(b.name));
  }, [devices, filter, keyword, states]);

  const totalDistance = Object.values(summary).reduce((sum, item) => sum + item.distance, 0);

  const showOnMap = (deviceId) => {
    dispatch(devicesActions.selectId(deviceId));
    navigate('/map');
  };

  const tiles = [
    { key: null, label: t('fleetAll'), count: Object.keys(devices).length, color: '#1d4ed8' },
    ...['running', 'idle', 'stopped', 'offline'].map((state) => ({
      key: state,
      label: t(vehicleStateKeys[state]),
      count: counts[state],
      color: vehicleStateColors[state],
    })),
  ];

  return (
    <PageLayout menu={null} breadcrumbs={['fleetNavHome']} showBack={false}>
      <div className={classes.content}>
        <Paper className={classes.header} elevation={0}>
          <div className={classes.headerTop}>
            <Box sx={{ flex: 1 }}>
              <Typography variant="h5" sx={{ fontWeight: 700 }}>
                {t('fleetHello')}
                {user?.name ? `, ${user.name}` : ''}
              </Typography>
              <Typography variant="body2" sx={{ opacity: 0.85 }}>
                <span
                  className={classes.liveDot}
                  style={{ backgroundColor: socket ? '#86efac' : '#fca5a5' }}
                />
                {socket ? t('fleetLiveOn') : t('fleetReconnecting')}
              </Typography>
            </Box>
            <Tooltip title={t('fleetRefresh')}>
              <IconButton color="inherit" onClick={() => setReload((value) => value + 1)}>
                <RefreshIcon />
              </IconButton>
            </Tooltip>
          </div>
          <div className={classes.headerStats}>
            {[
              [t('fleetVehicles'), Object.keys(devices).length],
              [t('fleetDistanceToday'), formatDistance(totalDistance, distanceUnit, t)],
              [t('fleetAlertsToday'), alerts.length],
            ].map(([label, value]) => (
              <Box key={label}>
                <Typography variant="h5" sx={{ fontWeight: 700 }}>
                  {value}
                </Typography>
                <Typography variant="caption" sx={{ opacity: 0.85 }}>
                  {label}
                </Typography>
              </Box>
            ))}
          </div>
        </Paper>

        <div className={classes.tiles}>
          {tiles.map((tile) => {
            const selected = filter === tile.key;
            return (
              <div
                key={tile.label}
                role="button"
                tabIndex={0}
                className={classes.tile}
                onClick={() => setFilter(selected && tile.key ? null : tile.key)}
                onKeyDown={(event) => {
                  if (event.key === 'Enter') setFilter(selected && tile.key ? null : tile.key);
                }}
                style={{
                  borderColor: selected ? tile.color : undefined,
                  borderWidth: selected ? 2 : 1,
                  backgroundColor: selected ? `${tile.color}1f` : undefined,
                }}
              >
                <Typography variant="h5" sx={{ fontWeight: 700, color: tile.color }}>
                  {tile.count}
                </Typography>
                <Typography variant="caption" color="text.secondary" noWrap component="div">
                  {tile.label}
                </Typography>
              </div>
            );
          })}
        </div>

        <OutlinedInput
          value={keyword}
          onChange={(event) => setKeyword(event.target.value)}
          placeholder={t('fleetSearchVehicle')}
          size="small"
          sx={{ borderRadius: 6, backgroundColor: 'background.paper' }}
          startAdornment={
            <InputAdornment position="start">
              <SearchIcon />
            </InputAdornment>
          }
        />

        <div className={classes.main}>
          <Box>
            <Typography variant="h6" sx={{ mb: 1 }}>
              {filter ? t(vehicleStateKeys[filter]) : t('fleetMyVehicles')} ({list.length})
            </Typography>
            {list.length === 0 && (
              <Typography color="text.secondary">{t('fleetNoVehicles')}</Typography>
            )}
            <div className={classes.cards}>
              {list.map((device) => {
                const position = positions[device.id];
                const state = states[device.id];
                const today = summary[device.id];
                const fuel = fuelReading(position);
                const phone = driverPhone(device, position, drivers);
                const driver = driverName(position, drivers);
                const updated = device.lastUpdate || position?.fixTime;
                return (
                  <Card
                    key={device.id}
                    variant="outlined"
                    className={classes.card}
                    style={{ borderLeftColor: vehicleStateColors[state] }}
                    onClick={() => showOnMap(device.id)}
                  >
                    <CardContent sx={{ pb: 0 }}>
                      <Box sx={{ display: 'flex', alignItems: 'flex-start', gap: 1 }}>
                        <Box sx={{ flex: 1, minWidth: 0 }}>
                          <Typography variant="subtitle1" sx={{ fontWeight: 700 }} noWrap>
                            {device.name}
                          </Typography>
                          <Typography
                            variant="caption"
                            color="text.secondary"
                            noWrap
                            component="div"
                          >
                            {[driver, updated ? dayjs(updated).fromNow() : null]
                              .filter(Boolean)
                              .join(' · ')}
                          </Typography>
                        </Box>
                        <StateBadge state={state} t={t} />
                      </Box>
                      <div className={classes.cardStats}>
                        <Stat
                          label={t('positionSpeed')}
                          value={position ? formatSpeed(position.speed, speedUnit, t) : '—'}
                        />
                        <Stat
                          label={t('fleetToday')}
                          value={today ? formatDistance(today.distance, distanceUnit, t) : '—'}
                        />
                        {fuel ? (
                          <Stat label={t('fleetFuel')} value={fuelText(fuel)} />
                        ) : (
                          <Stat
                            label={t('fleetTopSpeed')}
                            value={today ? formatSpeed(today.maxSpeed, speedUnit, t) : '—'}
                          />
                        )}
                      </div>
                      {position?.address && (
                        <Typography
                          variant="caption"
                          color="text.secondary"
                          className={classes.address}
                        >
                          {position.address}
                        </Typography>
                      )}
                    </CardContent>
                    <Divider sx={{ mt: 1 }} />
                    <CardActions
                      className={classes.actions}
                      onClick={(event) => event.stopPropagation()}
                    >
                      <Tooltip title={t('mapTitle')}>
                        <IconButton color="primary" onClick={() => showOnMap(device.id)}>
                          <MapIcon />
                        </IconButton>
                      </Tooltip>
                      <Tooltip title={t('fleetHistory')}>
                        <IconButton
                          color="primary"
                          onClick={() => navigate(`/history?deviceId=${device.id}`)}
                        >
                          <HistoryIcon />
                        </IconButton>
                      </Tooltip>
                      <Tooltip title={t('fleetFuel')}>
                        <IconButton
                          color="primary"
                          onClick={() => navigate(`/fuel?deviceId=${device.id}`)}
                        >
                          <LocalGasStationIcon />
                        </IconButton>
                      </Tooltip>
                      <Tooltip title={t('fleetNavigate')}>
                        <span>
                          <IconButton
                            color="primary"
                            disabled={!position}
                            component="a"
                            target="_blank"
                            rel="noopener noreferrer"
                            href={
                              position
                                ? `https://www.google.com/maps/dir/?api=1&destination=${position.latitude},${position.longitude}`
                                : undefined
                            }
                          >
                            <DirectionsIcon />
                          </IconButton>
                        </span>
                      </Tooltip>
                      {phone && (
                        <Tooltip title={`${t('fleetCallDriver')} ${phone}`}>
                          <IconButton
                            color="success"
                            component="a"
                            href={`tel:${encodeURIComponent(phone)}`}
                          >
                            <CallIcon />
                          </IconButton>
                        </Tooltip>
                      )}
                    </CardActions>
                  </Card>
                );
              })}
            </div>
          </Box>

          <Paper variant="outlined" sx={{ p: 1.5 }}>
            <Box sx={{ display: 'flex', alignItems: 'center' }}>
              <Typography variant="subtitle1" sx={{ fontWeight: 700, flex: 1 }}>
                {t('fleetTodaysAlerts')}
              </Typography>
              <Button size="small" onClick={() => navigate('/alerts')}>
                {t('fleetSeeAll')}
              </Button>
            </Box>
            {alerts.length === 0 ? (
              <Typography variant="body2" color="text.secondary" sx={{ py: 2 }}>
                {t('fleetNoAlertsToday')}
              </Typography>
            ) : (
              <List dense disablePadding>
                {alerts.slice(0, 15).map((event) => (
                  <ListItemButton key={event.id} onClick={() => navigate(`/event/${event.id}`)}>
                    <ListItemText
                      primary={t(prefixString('event', event.type)) || event.type}
                      secondary={devices[event.deviceId]?.name}
                    />
                    <Typography variant="caption" color="text.secondary">
                      {formatTime(event.eventTime, 'time')}
                    </Typography>
                  </ListItemButton>
                ))}
              </List>
            )}
          </Paper>
        </div>
      </div>
    </PageLayout>
  );
};

export default HomePage;
