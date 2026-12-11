import { useMemo, useState } from 'react';
import { useDispatch, useSelector } from 'react-redux';
import { useNavigate } from 'react-router-dom';
import {
  Avatar,
  Box,
  Button,
  Card,
  CardContent,
  Chip,
  Divider,
  IconButton,
  InputAdornment,
  LinearProgress,
  List,
  ListItemButton,
  ListItemIcon,
  ListItemText,
  OutlinedInput,
  Paper,
  Stack,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TableRow,
  Tooltip,
  Typography,
} from '@mui/material';
import { makeStyles } from 'tss-react/mui';
import AddIcon from '@mui/icons-material/Add';
import ArrowForwardIcon from '@mui/icons-material/ArrowForward';
import AssessmentIcon from '@mui/icons-material/Assessment';
import DirectionsCarIcon from '@mui/icons-material/DirectionsCar';
import DnsIcon from '@mui/icons-material/Dns';
import DrawIcon from '@mui/icons-material/Draw';
import EditIcon from '@mui/icons-material/Edit';
import FolderIcon from '@mui/icons-material/Folder';
import MapIcon from '@mui/icons-material/Map';
import NotificationsActiveIcon from '@mui/icons-material/NotificationsActive';
import PeopleIcon from '@mui/icons-material/People';
import PersonIcon from '@mui/icons-material/Person';
import SearchIcon from '@mui/icons-material/Search';
import SettingsIcon from '@mui/icons-material/Settings';
import SpeedIcon from '@mui/icons-material/Speed';
import WarningAmberIcon from '@mui/icons-material/WarningAmber';
import PageLayout from '../common/components/PageLayout';
import { useTranslation } from '../common/components/LocalizationProvider';
import { devicesActions } from '../store';
import {
  formatAddress,
  formatNotificationTitle,
  formatSpeed,
  formatStatus,
  formatTime,
} from '../common/util/formatter';
import { useAttributePreference, usePreference } from '../common/util/preferences';
import { useManager, useRestriction } from '../common/util/permissions';
import useFeatures from '../common/util/useFeatures';
import { useObjectDialog } from './objects/ObjectDialogContext';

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
    display: 'flex',
    alignItems: 'center',
    justifyContent: 'space-between',
    flexWrap: 'wrap',
    gap: theme.spacing(2),
  },
  headerTitle: {
    display: 'flex',
    flexDirection: 'column',
  },
  live: {
    display: 'inline-flex',
    alignItems: 'center',
    gap: theme.spacing(0.75),
    color: theme.palette.success.main,
  },
  liveDot: {
    width: 8,
    height: 8,
    borderRadius: '50%',
    backgroundColor: theme.palette.success.main,
    boxShadow: `0 0 0 4px ${theme.palette.success.main}22`,
  },
  metrics: {
    display: 'grid',
    gridTemplateColumns: 'repeat(2, minmax(0, 1fr))',
    gap: theme.spacing(2),
    [theme.breakpoints.up('lg')]: {
      gridTemplateColumns: 'repeat(4, minmax(0, 1fr))',
    },
  },
  metricCard: {
    position: 'relative',
    overflow: 'hidden',
  },
  metricContent: {
    display: 'flex',
    alignItems: 'center',
    gap: theme.spacing(2),
  },
  metricIcon: {
    width: 52,
    height: 52,
    color: theme.palette.common.white,
  },
  metricValue: {
    lineHeight: 1.1,
    fontWeight: 700,
  },
  metricDetail: {
    marginTop: theme.spacing(0.5),
  },
  dashboardGrid: {
    display: 'grid',
    gridTemplateColumns: 'minmax(0, 1fr)',
    gap: theme.spacing(2),
    alignItems: 'start',
    [theme.breakpoints.up('xl')]: {
      gridTemplateColumns: 'minmax(0, 2.2fr) minmax(300px, 0.8fr)',
    },
  },
  section: {
    minWidth: 0,
  },
  sectionHeader: {
    display: 'flex',
    alignItems: 'center',
    justifyContent: 'space-between',
    gap: theme.spacing(2),
    padding: theme.spacing(2),
  },
  search: {
    minWidth: 180,
    maxWidth: 280,
  },
  tableContainer: {
    overflowX: 'auto',
  },
  objectName: {
    fontWeight: 600,
  },
  objectMeta: {
    color: theme.palette.text.secondary,
    fontSize: '0.75rem',
  },
  online: {
    color: theme.palette.success.main,
  },
  offline: {
    color: theme.palette.error.main,
  },
  unknown: {
    color: theme.palette.text.secondary,
  },
  statusRow: {
    display: 'grid',
    gridTemplateColumns: '110px minmax(0, 1fr) 32px',
    alignItems: 'center',
    gap: theme.spacing(1),
    marginBottom: theme.spacing(1.5),
  },
  statusTrack: {
    height: 8,
    borderRadius: 4,
    backgroundColor: theme.palette.action.hover,
    overflow: 'hidden',
  },
  statusBar: {
    height: '100%',
    borderRadius: 4,
    transition: 'width 300ms ease',
  },
  quickList: {
    padding: 0,
  },
  quickItem: {
    borderRadius: theme.shape.borderRadius,
    marginBottom: theme.spacing(0.5),
  },
  alertItem: {
    alignItems: 'flex-start',
  },
  alertIcon: {
    minWidth: 36,
    marginTop: theme.spacing(0.5),
    color: theme.palette.warning.main,
  },
  empty: {
    padding: theme.spacing(4, 2),
    textAlign: 'center',
    color: theme.palette.text.secondary,
  },
  tableAction: {
    whiteSpace: 'nowrap',
  },
}));

const statusColor = (status) => {
  if (status === 'online') return 'success';
  if (status === 'offline') return 'error';
  return 'default';
};

const MetricCard = ({ icon, color, label, value, detail }) => {
  const { classes } = useStyles();
  return (
    <Card className={classes.metricCard} variant="outlined">
      <CardContent className={classes.metricContent}>
        <Avatar className={classes.metricIcon} sx={{ backgroundColor: color }} variant="rounded">
          {icon}
        </Avatar>
        <Box>
          <Typography variant="body2" color="text.secondary">
            {label}
          </Typography>
          <Typography variant="h4" className={classes.metricValue}>
            {value}
          </Typography>
          <Typography variant="caption" color="text.secondary" className={classes.metricDetail}>
            {detail}
          </Typography>
        </Box>
      </CardContent>
    </Card>
  );
};

const DashboardPage = () => {
  const { classes } = useStyles();
  const navigate = useNavigate();
  const { openObjectDialog } = useObjectDialog();
  const dispatch = useDispatch();
  const t = useTranslation();

  const devices = useSelector((state) => state.devices.items);
  const positions = useSelector((state) => state.session.positions);
  const events = useSelector((state) => state.events.items);
  const groups = useSelector((state) => state.groups.items);
  const manager = useManager();
  const readonly = useRestriction('readonly');
  const disableReports = useRestriction('disableReports');
  const features = useFeatures();
  const speedUnit = useAttributePreference('speedUnit');
  const coordinateFormat = usePreference('coordinateFormat');

  const [keyword, setKeyword] = useState('');
  const [statusFilter, setStatusFilter] = useState('all');

  const deviceList = useMemo(() => Object.values(devices), [devices]);

  const stats = useMemo(() => {
    const total = deviceList.length;
    const online = deviceList.filter((device) => device.status === 'online').length;
    const offline = deviceList.filter((device) => device.status === 'offline').length;
    const unknown = total - online - offline;
    const moving = deviceList.filter(
      (device) => device.status === 'online' && (positions[device.id]?.speed || 0) > 1,
    ).length;
    return {
      total,
      online,
      offline,
      unknown,
      moving,
      stopped: Math.max(0, online - moving),
      onlinePercent: total ? Math.round((online / total) * 100) : 0,
    };
  }, [deviceList, positions]);

  const filteredDevices = useMemo(() => {
    const normalizedKeyword = keyword.trim().toLowerCase();
    return deviceList
      .filter((device) => {
        const status = device.status || 'unknown';
        if (statusFilter !== 'all' && status !== statusFilter) return false;
        if (!normalizedKeyword) return true;
        return [device.name, device.uniqueId, device.phone, groups[device.groupId]?.name]
          .filter(Boolean)
          .some((value) => value.toLowerCase().includes(normalizedKeyword));
      })
      .sort((a, b) => {
        const order = { online: 0, offline: 1, unknown: 2 };
        return (order[a.status] ?? 2) - (order[b.status] ?? 2) || a.name.localeCompare(b.name);
      });
  }, [deviceList, groups, keyword, statusFilter]);

  const showOnMap = (deviceId) => {
    dispatch(devicesActions.selectId(deviceId));
    navigate('/map');
  };

  const quickActions = [
    {
      title: t('deviceTitle'),
      subtitle: 'Register and manage objects',
      icon: <DnsIcon />,
      path: '/settings/devices',
      hidden: readonly,
    },
    {
      title: t('sharedGeofences'),
      subtitle: 'Zones, routes and points',
      icon: <DrawIcon />,
      path: '/geofences',
      hidden: readonly,
    },
    {
      title: t('settingsGroups'),
      subtitle: 'Organize your fleet',
      icon: <FolderIcon />,
      path: '/settings/groups',
      hidden: readonly || features.disableGroups,
    },
    {
      title: t('sharedDrivers'),
      subtitle: 'Drivers and assignments',
      icon: <PersonIcon />,
      path: '/settings/drivers',
      hidden: readonly || features.disableDrivers,
    },
    {
      title: t('sharedNotifications'),
      subtitle: 'Alerts and notification rules',
      icon: <NotificationsActiveIcon />,
      path: '/settings/notifications',
      hidden: readonly,
    },
    {
      title: t('reportTitle'),
      subtitle: 'Trips, stops and summaries',
      icon: <AssessmentIcon />,
      path: '/reports/combined',
      hidden: disableReports,
    },
    {
      title: t('settingsUsers'),
      subtitle: 'Users, roles and access',
      icon: <PeopleIcon />,
      path: '/settings/users',
      hidden: !manager,
    },
    {
      title: t('settingsTitle'),
      subtitle: 'Server and account settings',
      icon: <SettingsIcon />,
      path: '/settings/preferences',
      hidden: false,
    },
  ].filter((item) => !item.hidden);

  return (
    <PageLayout menu={null} breadcrumbs={['Fleet Dashboard']} showBack={false}>
      <div className={classes.content}>
        <div className={classes.header}>
          <div className={classes.headerTitle}>
            <Typography variant="h5" sx={{ fontWeight: 700 }}>
              Fleet Dashboard
            </Typography>
            <Typography variant="body2" color="text.secondary">
              Monitor and manage your entire tracking operation
            </Typography>
          </div>
          <Stack direction="row" spacing={1} sx={{ alignItems: 'center' }}>
            <Chip
              icon={<span className={classes.liveDot} />}
              label="Live tracking"
              variant="outlined"
              className={classes.live}
            />
            <Button variant="outlined" startIcon={<MapIcon />} onClick={() => navigate('/map')}>
              {t('mapTitle')}
            </Button>
            {!readonly && (
              <Button
                variant="contained"
                startIcon={<AddIcon />}
                onClick={() => openObjectDialog()}
              >
                Add Object
              </Button>
            )}
          </Stack>
        </div>

        <div className={classes.metrics}>
          <MetricCard
            icon={<DirectionsCarIcon />}
            color="#3949ab"
            label="Total Objects"
            value={stats.total}
            detail={`${stats.onlinePercent}% currently online`}
          />
          <MetricCard
            icon={<DnsIcon />}
            color="#2e7d32"
            label={t('deviceStatusOnline')}
            value={stats.online}
            detail={`${stats.stopped} stopped • ${stats.offline} offline`}
          />
          <MetricCard
            icon={<SpeedIcon />}
            color="#0277bd"
            label="Moving Now"
            value={stats.moving}
            detail="Objects reporting motion"
          />
          <MetricCard
            icon={<NotificationsActiveIcon />}
            color="#ed6c02"
            label="Live Alerts"
            value={events.length}
            detail="Events received this session"
          />
        </div>

        <div className={classes.dashboardGrid}>
          <Paper className={classes.section} variant="outlined">
            <div className={classes.sectionHeader}>
              <Box>
                <Typography variant="h6">Live Fleet</Typography>
                <Typography variant="body2" color="text.secondary">
                  {filteredDevices.length} of {deviceList.length} objects
                </Typography>
              </Box>
              <Stack direction="row" spacing={1} useFlexGap sx={{ flexWrap: 'wrap' }}>
                {['all', 'online', 'offline', 'unknown'].map((status) => (
                  <Chip
                    key={status}
                    label={status === 'all' ? 'All' : formatStatus(status, t)}
                    color={statusFilter === status ? 'primary' : 'default'}
                    variant={statusFilter === status ? 'filled' : 'outlined'}
                    onClick={() => setStatusFilter(status)}
                  />
                ))}
                <OutlinedInput
                  className={classes.search}
                  size="small"
                  placeholder="Search objects"
                  value={keyword}
                  onChange={(event) => setKeyword(event.target.value)}
                  startAdornment={
                    <InputAdornment position="start">
                      <SearchIcon fontSize="small" />
                    </InputAdornment>
                  }
                />
              </Stack>
            </div>
            <Divider />
            <TableContainer className={classes.tableContainer}>
              <Table size="small">
                <TableHead>
                  <TableRow>
                    <TableCell>Object</TableCell>
                    <TableCell>Status</TableCell>
                    <TableCell>Speed</TableCell>
                    <TableCell>Last Update</TableCell>
                    <TableCell>Location</TableCell>
                    <TableCell align="right">Actions</TableCell>
                  </TableRow>
                </TableHead>
                <TableBody>
                  {filteredDevices.map((device) => {
                    const position = positions[device.id];
                    const status = device.status || 'unknown';
                    return (
                      <TableRow key={device.id} hover>
                        <TableCell>
                          <Typography variant="body2" className={classes.objectName}>
                            {device.name}
                          </Typography>
                          <Typography className={classes.objectMeta}>
                            {device.uniqueId}
                            {device.groupId && groups[device.groupId]
                              ? ` • ${groups[device.groupId].name}`
                              : ''}
                          </Typography>
                        </TableCell>
                        <TableCell>
                          <Chip
                            size="small"
                            color={statusColor(status)}
                            label={formatStatus(status, t)}
                            variant={status === 'unknown' ? 'outlined' : 'filled'}
                          />
                        </TableCell>
                        <TableCell>
                          {position ? formatSpeed(position.speed || 0, speedUnit, t) : '—'}
                        </TableCell>
                        <TableCell>
                          {formatTime(device.lastUpdate || position?.fixTime, 'minutes') || '—'}
                        </TableCell>
                        <TableCell>
                          <Typography variant="body2" noWrap title={position?.address}>
                            {position
                              ? position.address || formatAddress(position, coordinateFormat)
                              : 'No position'}
                          </Typography>
                        </TableCell>
                        <TableCell align="right" className={classes.tableAction}>
                          <Tooltip title="Show on live map">
                            <span>
                              <IconButton
                                size="small"
                                disabled={!position}
                                onClick={() => showOnMap(device.id)}
                              >
                                <MapIcon fontSize="small" />
                              </IconButton>
                            </span>
                          </Tooltip>
                          {!disableReports && (
                            <Tooltip title={t('reportTitle')}>
                              <IconButton
                                size="small"
                                onClick={() => navigate(`/reports/combined?deviceId=${device.id}`)}
                              >
                                <AssessmentIcon fontSize="small" />
                              </IconButton>
                            </Tooltip>
                          )}
                          {!readonly && (
                            <Tooltip title={t('sharedEdit')}>
                              <IconButton
                                size="small"
                                onClick={() => openObjectDialog({ deviceId: device.id })}
                              >
                                <EditIcon fontSize="small" />
                              </IconButton>
                            </Tooltip>
                          )}
                        </TableCell>
                      </TableRow>
                    );
                  })}
                </TableBody>
              </Table>
              {!filteredDevices.length && (
                <div className={classes.empty}>
                  <DirectionsCarIcon fontSize="large" />
                  <Typography>No objects match the current filter.</Typography>
                </div>
              )}
            </TableContainer>
          </Paper>

          <Stack spacing={2}>
            <Paper className={classes.section} variant="outlined">
              <div className={classes.sectionHeader}>
                <Typography variant="h6">Object Status</Typography>
              </div>
              <Divider />
              <Box sx={{ padding: 2 }}>
                {[
                  { label: 'Online', value: stats.online, color: '#2e7d32' },
                  { label: 'Offline', value: stats.offline, color: '#d32f2f' },
                  { label: 'Unknown', value: stats.unknown, color: '#9e9e9e' },
                ].map((item) => (
                  <div className={classes.statusRow} key={item.label}>
                    <Typography variant="body2">{item.label}</Typography>
                    <div className={classes.statusTrack}>
                      <div
                        className={classes.statusBar}
                        style={{
                          width: `${stats.total ? (item.value / stats.total) * 100 : 0}%`,
                          backgroundColor: item.color,
                        }}
                      />
                    </div>
                    <Typography variant="body2" align="right">
                      {item.value}
                    </Typography>
                  </div>
                ))}
                <Divider sx={{ my: 2 }} />
                <Stack direction="row" sx={{ justifyContent: 'space-between' }}>
                  <Typography variant="body2" color="text.secondary">
                    Fleet availability
                  </Typography>
                  <Typography variant="body2" sx={{ fontWeight: 700 }}>
                    {stats.onlinePercent}%
                  </Typography>
                </Stack>
                <LinearProgress
                  variant="determinate"
                  value={stats.onlinePercent}
                  sx={{ mt: 1, height: 8, borderRadius: 4 }}
                />
              </Box>
            </Paper>

            <Paper className={classes.section} variant="outlined">
              <div className={classes.sectionHeader}>
                <Typography variant="h6">Quick Management</Typography>
              </div>
              <Divider />
              <List className={classes.quickList} dense>
                {quickActions.map((action) => (
                  <ListItemButton
                    key={action.path}
                    className={classes.quickItem}
                    onClick={() => navigate(action.path)}
                  >
                    <ListItemIcon>{action.icon}</ListItemIcon>
                    <ListItemText primary={action.title} secondary={action.subtitle} />
                    <ArrowForwardIcon fontSize="small" color="action" />
                  </ListItemButton>
                ))}
              </List>
            </Paper>
          </Stack>
        </div>

        <Paper variant="outlined">
          <div className={classes.sectionHeader}>
            <Box>
              <Typography variant="h6">Recent Alerts & Events</Typography>
              <Typography variant="body2" color="text.secondary">
                Real-time events received from your objects
              </Typography>
            </Box>
            {!disableReports && (
              <Button endIcon={<ArrowForwardIcon />} onClick={() => navigate('/reports/events')}>
                View Reports
              </Button>
            )}
          </div>
          <Divider />
          <List dense>
            {events.slice(0, 6).map((event) => (
              <ListItemButton
                key={`${event.id}-${event.eventTime}`}
                className={classes.alertItem}
                onClick={() => event.id && navigate(`/event/${event.id}`)}
              >
                <ListItemIcon className={classes.alertIcon}>
                  <WarningAmberIcon />
                </ListItemIcon>
                <ListItemText
                  primary={`${devices[event.deviceId]?.name || 'Object'} • ${formatNotificationTitle(
                    t,
                    {
                      type: event.type,
                      attributes: { alarms: event.attributes?.alarm },
                    },
                  )}`}
                  secondary={formatTime(event.eventTime, 'seconds')}
                />
              </ListItemButton>
            ))}
            {!events.length && (
              <div className={classes.empty}>
                <Typography>No live alerts in this session.</Typography>
              </div>
            )}
          </List>
        </Paper>
      </div>
    </PageLayout>
  );
};

export default DashboardPage;
