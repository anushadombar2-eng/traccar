import { useMemo, useState } from 'react';
import { useSelector } from 'react-redux';
import { useNavigate, useSearchParams } from 'react-router-dom';
import dayjs from 'dayjs';
import {
  Box,
  Card,
  CardContent,
  Chip,
  CircularProgress,
  FormControl,
  InputLabel,
  List,
  ListItemButton,
  ListItemText,
  MenuItem,
  Paper,
  Select,
  Stack,
  Typography,
} from '@mui/material';
import { useTheme } from '@mui/material/styles';
import { makeStyles } from 'tss-react/mui';
import LocalGasStationIcon from '@mui/icons-material/LocalGasStation';
import {
  CartesianGrid,
  Line,
  LineChart,
  ReferenceDot,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts';
import PageLayout from '../common/components/PageLayout';
import { useTranslation } from '../common/components/LocalizationProvider';
import { useAsyncTask } from '../reactHelper';
import fetchOrThrow from '../common/util/fetchOrThrow';
import { formatDistance, formatTime } from '../common/util/formatter';
import { useAttributePreference } from '../common/util/preferences';
import { dayRange, detectFuelChanges, fuelReading, fuelText } from './fleetStatus';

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
  stats: {
    display: 'grid',
    gap: theme.spacing(2),
    gridTemplateColumns: 'repeat(auto-fill, minmax(150px, 1fr))',
  },
  chart: {
    height: 320,
  },
}));

const periods = [
  { key: 'today', label: 'fleetToday', range: () => dayRange(0) },
  { key: 'yesterday', label: 'fleetYesterday', range: () => dayRange(1) },
  { key: 'week', label: 'fleetLast7Days', range: () => ({ from: dayRange(6).from, to: dayjs() }) },
];

const StatCard = ({ label, value, color }) => (
  <Card variant="outlined">
    <CardContent>
      <Typography variant="body2" color="text.secondary">
        {label}
      </Typography>
      <Typography variant="h6" sx={{ fontWeight: 700, color }}>
        {value}
      </Typography>
    </CardContent>
  </Card>
);

const FuelPage = () => {
  const { classes } = useStyles();
  const theme = useTheme();
  const t = useTranslation();
  const navigate = useNavigate();
  const [searchParams, setSearchParams] = useSearchParams();

  const devices = useSelector((state) => state.devices.items);
  const positions = useSelector((state) => state.session.positions);
  const distanceUnit = useAttributePreference('distanceUnit');

  const deviceId = searchParams.get('deviceId') || '';
  const device = devices[deviceId];
  const [period, setPeriod] = useState('today');
  const [loading, setLoading] = useState(false);
  const [data, setData] = useState(null);

  useAsyncTask(
    async ({ signal }) => {
      setData(null);
      if (!deviceId) return;
      setLoading(true);
      try {
        const { from, to } = periods.find((item) => item.key === period).range();
        const query = new URLSearchParams({
          deviceId,
          from: from.toISOString(),
          to: to.toISOString(),
        });
        const headers = { Accept: 'application/json' };
        const routeResponse = await fetchOrThrow(`api/reports/route?${query}`, { headers, signal });
        const route = await routeResponse.json();
        const summaryResponse = await fetchOrThrow(`api/reports/summary?${query}`, {
          headers,
          signal,
        });
        const [summary] = await summaryResponse.json();
        setData({ route, summary, changes: detectFuelChanges(route, 5) });
      } finally {
        setLoading(false);
      }
    },
    [deviceId, period],
  );

  const chartData = useMemo(() => {
    if (!data) return [];
    const readings = data.route
      .map((position) => ({ position, reading: fuelReading(position) }))
      .filter((item) => item.reading);
    // Sample long periods down to about 600 points to keep the chart fast.
    const step = Math.max(1, Math.floor(readings.length / 600));
    return readings
      .filter((_, index) => index % step === 0)
      .map(({ position, reading }) => ({
        time: dayjs(position.fixTime).valueOf(),
        fuel: reading.value,
      }));
  }, [data]);

  const unit = data && data.route.map(fuelReading).find(Boolean)?.unit;
  const refills = data?.changes.filter((change) => change.refill) || [];
  const drops = data?.changes.filter((change) => !change.refill) || [];
  const used = data?.summary?.spentFuel > 0 ? data.summary.spentFuel : null;
  const distance = data?.summary?.distance || 0;
  const mileage =
    used && unit === 'L' && distance > 0 ? `${(distance / 1000 / used).toFixed(1)} km/L` : '—';
  const sum = (items) => items.reduce((total, item) => total + item.amount, 0);

  const sortedDevices = useMemo(
    () => Object.values(devices).sort((a, b) => a.name.localeCompare(b.name)),
    [devices],
  );

  const selectDevice = (id) => setSearchParams(id ? { deviceId: String(id) } : {});

  return (
    <PageLayout menu={null} breadcrumbs={['fleetNavFuel']} showBack={false}>
      <div className={classes.content}>
        <Box>
          <Typography variant="h5" sx={{ fontWeight: 700 }}>
            {t('fleetNavFuel')}
          </Typography>
          <Typography variant="body2" color="text.secondary">
            {t('fleetFuelSubtitle')}
          </Typography>
        </Box>

        <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} sx={{ alignItems: 'center' }}>
          <FormControl size="small" sx={{ minWidth: 260 }}>
            <InputLabel>{t('fleetSelectVehicle')}</InputLabel>
            <Select
              label={t('fleetSelectVehicle')}
              value={device ? deviceId : ''}
              onChange={(event) => selectDevice(event.target.value)}
            >
              {sortedDevices.map((item) => (
                <MenuItem key={item.id} value={String(item.id)}>
                  {item.name}
                </MenuItem>
              ))}
            </Select>
          </FormControl>
          {device && (
            <Stack direction="row" spacing={1}>
              {periods.map((item) => (
                <Chip
                  key={item.key}
                  label={t(item.label)}
                  color={period === item.key ? 'primary' : 'default'}
                  variant={period === item.key ? 'filled' : 'outlined'}
                  onClick={() => setPeriod(item.key)}
                />
              ))}
            </Stack>
          )}
        </Stack>

        {!device && (
          <Paper variant="outlined">
            <Typography variant="body2" color="text.secondary" sx={{ p: 2, pb: 0 }}>
              {t('fleetTapVehicle')}
            </Typography>
            <List>
              {sortedDevices.map((item) => {
                const reading = fuelReading(positions[item.id]);
                return (
                  <ListItemButton key={item.id} onClick={() => selectDevice(item.id)}>
                    <ListItemText
                      primary={item.name}
                      secondary={reading ? null : t('fleetNoFuelSensor')}
                    />
                    <Typography sx={{ fontWeight: 700 }} color="primary">
                      {fuelText(reading)}
                    </Typography>
                  </ListItemButton>
                );
              })}
            </List>
          </Paper>
        )}

        {device && (
          <>
            <div className={classes.stats}>
              <StatCard
                label={t('fleetCurrentFuel')}
                value={fuelText(fuelReading(positions[deviceId]))}
                color={theme.palette.primary.main}
              />
              <StatCard
                label={t('fleetFuelUsed')}
                value={used ? `${used.toFixed(1)} ${unit || 'L'}` : '—'}
              />
              <StatCard
                label={t('fleetDistance')}
                value={formatDistance(distance, distanceUnit, t)}
              />
              <StatCard label={t('fleetMileage')} value={mileage} />
              <StatCard
                label={t('fleetRefills')}
                value={`${refills.length} · ${sum(refills).toFixed(1)} ${unit || ''}`}
                color="#16a34a"
              />
              <StatCard
                label={t('fleetDrops')}
                value={`${drops.length} · ${(-sum(drops)).toFixed(1)} ${unit || ''}`}
                color="#dc2626"
              />
            </div>

            {loading && (
              <Box sx={{ display: 'flex', justifyContent: 'center', p: 4 }}>
                <CircularProgress />
              </Box>
            )}

            {!loading && data && chartData.length === 0 && (
              <Paper variant="outlined" sx={{ p: 4, textAlign: 'center' }}>
                <LocalGasStationIcon color="disabled" sx={{ fontSize: 48 }} />
                <Typography variant="h6">{t('fleetNoFuelData')}</Typography>
                <Typography variant="body2" color="text.secondary">
                  {t('fleetNoFuelDataBody')}
                </Typography>
              </Paper>
            )}

            {!loading && chartData.length > 0 && (
              <>
                <Paper variant="outlined" sx={{ p: 2 }}>
                  <Typography variant="subtitle1" sx={{ fontWeight: 700, mb: 1 }}>
                    {t('fleetFuelLevel')} ({unit})
                  </Typography>
                  <div className={classes.chart}>
                    <ResponsiveContainer>
                      <LineChart
                        data={chartData}
                        margin={{ top: 10, right: 20, left: 0, bottom: 0 }}
                      >
                        <XAxis
                          dataKey="time"
                          type="number"
                          scale="time"
                          domain={['dataMin', 'dataMax']}
                          tickFormatter={(value) =>
                            formatTime(value, period === 'week' ? 'minutes' : 'time')
                          }
                          stroke={theme.palette.text.secondary}
                        />
                        <YAxis width="auto" stroke={theme.palette.text.secondary} />
                        <CartesianGrid stroke={theme.palette.divider} strokeDasharray="3 3" />
                        <Tooltip
                          labelFormatter={(value) => formatTime(value, 'minutes')}
                          formatter={(value) => [`${value} ${unit}`, t('fleetFuel')]}
                          contentStyle={{
                            backgroundColor: theme.palette.background.paper,
                            color: theme.palette.text.primary,
                          }}
                        />
                        <Line
                          type="monotone"
                          dataKey="fuel"
                          stroke={theme.palette.primary.main}
                          strokeWidth={2}
                          dot={false}
                          isAnimationActive={false}
                        />
                        {data.changes.map((change) => (
                          <ReferenceDot
                            key={change.time}
                            x={dayjs(change.time).valueOf()}
                            y={change.after}
                            r={6}
                            fill={change.refill ? '#16a34a' : '#dc2626'}
                            stroke="none"
                          />
                        ))}
                      </LineChart>
                    </ResponsiveContainer>
                  </div>
                </Paper>

                <Paper variant="outlined">
                  <Typography variant="subtitle1" sx={{ fontWeight: 700, p: 2, pb: 0 }}>
                    {t('fleetRefillsAndDrops')}
                  </Typography>
                  {data.changes.length === 0 ? (
                    <Typography variant="body2" color="text.secondary" sx={{ p: 2 }}>
                      {t('fleetNoChanges')}
                    </Typography>
                  ) : (
                    <List>
                      {[...data.changes].reverse().map((change) => (
                        <ListItemButton
                          key={change.time}
                          onClick={() => navigate(`/position/${change.position.id}`)}
                        >
                          <ListItemText
                            primary={change.refill ? t('fleetRefill') : t('fleetFuelDrop')}
                            secondary={`${change.before.toFixed(1)} → ${change.after.toFixed(1)} ${change.unit}${
                              change.position.address ? ` · ${change.position.address}` : ''
                            }`}
                            slotProps={{
                              primary: {
                                sx: {
                                  fontWeight: 700,
                                  color: change.refill ? '#16a34a' : '#dc2626',
                                },
                              },
                            }}
                          />
                          <Box sx={{ textAlign: 'right', ml: 2 }}>
                            <Typography
                              sx={{ fontWeight: 700, color: change.refill ? '#16a34a' : '#dc2626' }}
                            >
                              {change.amount > 0 ? '+' : ''}
                              {change.amount.toFixed(1)} {change.unit}
                            </Typography>
                            <Typography variant="caption" color="text.secondary">
                              {formatTime(change.time, 'minutes')}
                            </Typography>
                          </Box>
                        </ListItemButton>
                      ))}
                    </List>
                  )}
                </Paper>
              </>
            )}
          </>
        )}
      </div>
    </PageLayout>
  );
};

export default FuelPage;
