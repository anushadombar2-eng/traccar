import { useEffect, useMemo, useState } from 'react';
import {
  AppBar,
  Avatar,
  Box,
  Chip,
  Divider,
  Drawer,
  IconButton,
  ListItemButton,
  ListItemIcon,
  ListItemText,
  Menu,
  MenuItem as MuiMenuItem,
  Toolbar,
  Tooltip,
  Typography,
  useMediaQuery,
} from '@mui/material';
import { makeStyles } from 'tss-react/mui';
import { useLocation, useNavigate } from 'react-router-dom';
import { useDispatch, useSelector } from 'react-redux';
import AdminPanelSettingsIcon from '@mui/icons-material/AdminPanelSettings';
import AssessmentIcon from '@mui/icons-material/Assessment';
import BuildIcon from '@mui/icons-material/Build';
import ChatIcon from '@mui/icons-material/Chat';
import DashboardIcon from '@mui/icons-material/Dashboard';
import DirectionsCarIcon from '@mui/icons-material/DirectionsCar';
import DrawIcon from '@mui/icons-material/Draw';
import FolderIcon from '@mui/icons-material/Folder';
import GpsFixedIcon from '@mui/icons-material/GpsFixed';
import HistoryIcon from '@mui/icons-material/History';
import HomeIcon from '@mui/icons-material/Home';
import LanguageIcon from '@mui/icons-material/Language';
import LocalGasStationIcon from '@mui/icons-material/LocalGasStation';
import LogoutIcon from '@mui/icons-material/Logout';
import MapIcon from '@mui/icons-material/Map';
import MenuIcon from '@mui/icons-material/Menu';
import NotesIcon from '@mui/icons-material/Notes';
import SensorsIcon from '@mui/icons-material/Sensors';
import NotificationsActiveIcon from '@mui/icons-material/NotificationsActive';
import PeopleIcon from '@mui/icons-material/People';
import PersonIcon from '@mui/icons-material/Person';
import PlaceIcon from '@mui/icons-material/Place';
import ReceiptLongIcon from '@mui/icons-material/ReceiptLong';
import RouteIcon from '@mui/icons-material/Route';
import SendIcon from '@mui/icons-material/Send';
import SettingsIcon from '@mui/icons-material/Settings';
import ShareIcon from '@mui/icons-material/Share';
import TaskAltIcon from '@mui/icons-material/TaskAlt';
import VideocamIcon from '@mui/icons-material/Videocam';
import { sessionActions } from '../store';
import {
  useAdministrator,
  useManager,
  usePermissionCheck,
  useRestriction,
} from '../common/util/permissions';
import useFeatures from '../common/util/useFeatures';
import { nativePostMessage } from '../common/components/NativeInterface';
import { GpswoxLayoutContext } from './GpswoxLayoutContext';
import { useTranslation } from '../common/components/LocalizationProvider';

export const gpswoxTopbarHeight = 44;

const expandedWidth = 248;
const collapsedWidth = 72;

const useStyles = makeStyles()((theme) => ({
  topbar: {
    height: gpswoxTopbarHeight,
    minHeight: gpswoxTopbarHeight,
    backgroundColor: '#ffffff',
    color: '#1f2937',
    zIndex: theme.zIndex.drawer + 3,
    boxShadow: 'none',
    borderBottom: '1px solid #dde3e8',
    '@media print': {
      display: 'none',
    },
  },
  topbarBrand: {
    display: 'flex',
    alignItems: 'center',
    gap: theme.spacing(1),
    flexShrink: 0,
    fontWeight: 700,
    letterSpacing: 0.2,
  },
  topbarTitle: {
    flexGrow: 1,
    fontSize: '0.875rem',
    color: '#4b5563',
    marginLeft: theme.spacing(2),
  },
  liveChip: {
    color: '#065f46',
    borderColor: '#a7f3d0',
    backgroundColor: '#ecfdf5',
    height: 26,
  },
  sidebar: {
    width: expandedWidth,
    flexShrink: 0,
    whiteSpace: 'nowrap',
    boxSizing: 'border-box',
    '@media print': {
      display: 'none',
    },
  },
  sidebarPaper: {
    width: expandedWidth,
    backgroundColor: '#f8fafd',
    borderRight: '1px solid #dde3e8',
    overflowX: 'hidden',
    display: 'flex',
    flexDirection: 'column',
  },
  collapsed: {
    width: collapsedWidth,
    '& $sidebarPaper': {
      width: collapsedWidth,
    },
    '& $link': {
      justifyContent: 'center',
      padding: 0,
    },
    '& $linkIcon': {
      minWidth: 0,
      marginRight: 0,
    },
    '& $adminLink': {
      justifyContent: 'center',
      padding: 0,
    },
  },
  mobilePaper: {
    width: 280,
    backgroundColor: '#f8fafd',
    display: 'flex',
    flexDirection: 'column',
  },
  brand: {
    height: 64,
    display: 'flex',
    alignItems: 'center',
    gap: theme.spacing(1),
    padding: theme.spacing(0, 1.5),
    borderBottom: '1px solid #e5eaf0',
  },
  brandIcon: {
    width: 34,
    height: 34,
    borderRadius: 10,
    backgroundColor: '#2563eb',
    color: '#ffffff',
    display: 'flex',
    alignItems: 'center',
    justifyContent: 'center',
  },
  brandName: {
    fontSize: '0.95rem',
    fontWeight: 700,
    color: '#30313d',
    overflow: 'hidden',
    textOverflow: 'ellipsis',
  },
  nav: {
    flexGrow: 1,
    minHeight: 0,
    overflowY: 'auto',
    overflowX: 'hidden',
    padding: theme.spacing(1),
  },
  adminLink: {
    minHeight: 34,
    margin: theme.spacing(0.25, 0),
    padding: theme.spacing(0, 1.5),
    borderRadius: 10,
    color: '#4c4e61',
    '& .MuiListItemIcon-root': {
      color: '#4c4e61',
    },
    '&.Mui-selected': {
      backgroundColor: '#e7eef8',
      color: '#1d4ed8',
      '& .MuiListItemIcon-root': {
        color: '#1d4ed8',
      },
    },
    '&:hover': {
      backgroundColor: '#edf2f8',
    },
  },
  link: {
    minHeight: 34,
    margin: theme.spacing(0.25, 0),
    padding: theme.spacing(0, 1.5),
    borderRadius: 10,
    color: '#4c4e61',
    '& .MuiListItemIcon-root': {
      color: '#4c4e61',
    },
    '&.Mui-selected': {
      backgroundColor: '#e7eef8',
      color: '#1d4ed8',
      '& .MuiListItemIcon-root': {
        color: '#1d4ed8',
      },
    },
    '&:hover': {
      backgroundColor: '#edf2f8',
    },
  },
  linkIcon: {
    minWidth: 34,
    '& svg': {
      fontSize: 20,
    },
  },
  linkText: {
    '& .MuiListItemText-primary': {
      fontSize: '0.8125rem',
      fontWeight: 600,
    },
  },
  account: {
    margin: theme.spacing(1),
    padding: theme.spacing(1),
    borderTop: '1px solid #dde3e8',
    display: 'flex',
    alignItems: 'center',
    gap: theme.spacing(1),
    minHeight: 58,
    cursor: 'pointer',
    borderRadius: 10,
    '&:hover': {
      backgroundColor: '#edf2f8',
    },
  },
  accountText: {
    minWidth: 0,
    flexGrow: 1,
  },
  accountName: {
    fontSize: '0.75rem',
    color: '#6b7280',
    lineHeight: 1.2,
  },
  accountEmail: {
    fontSize: '0.75rem',
    color: '#30313d',
    fontWeight: 600,
    whiteSpace: 'nowrap',
    overflow: 'hidden',
    textOverflow: 'ellipsis',
  },
  content: {
    flexGrow: 1,
    minWidth: 0,
    minHeight: 0,
    marginLeft: expandedWidth,
    marginTop: gpswoxTopbarHeight,
    height: `calc(100% - ${gpswoxTopbarHeight}px)`,
    transition: theme.transitions.create(['margin-left', 'width'], {
      duration: theme.transitions.duration.shorter,
    }),
  },
  contentCollapsed: {
    marginLeft: collapsedWidth,
  },
  contentMobile: {
    marginLeft: 0,
    marginTop: gpswoxTopbarHeight,
    height: `calc(100% - ${gpswoxTopbarHeight}px)`,
  },
}));

const GpswoxLayout = ({ children }) => {
  const { classes, cx } = useStyles();
  const navigate = useNavigate();
  const location = useLocation();
  const dispatch = useDispatch();

  const desktop = useMediaQuery((theme) => theme.breakpoints.up('md'));
  const manager = useManager();
  const readonly = useRestriction('readonly');
  const disableReports = useRestriction('disableReports');
  const features = useFeatures();
  const can = usePermissionCheck();
  const admin = useAdministrator();
  const t = useTranslation();

  const user = useSelector((state) => state.session.user);
  const socket = useSelector((state) => state.session.socket);
  const serverTitle = useSelector((state) => state.session.server?.attributes?.title);

  const [mobileOpen, setMobileOpen] = useState(false);
  const [accountAnchor, setAccountAnchor] = useState(null);
  const [collapsed, setCollapsed] = useState(
    () => window.localStorage.getItem('gpswoxSidebarCollapsed') === 'true',
  );
  const [adminContext, setAdminContext] = useState(
    () => window.sessionStorage.getItem('gpswoxAdminContext') === 'true',
  );

  const toggleCollapsed = () => {
    const next = !collapsed;
    setCollapsed(next);
    window.localStorage.setItem('gpswoxSidebarCollapsed', String(next));
  };

  const navItems = useMemo(
    () =>
      [
        {
          label: t('fleetNavHome'),
          icon: <HomeIcon />,
          path: '/home',
          matches: ['/home'],
        },
        {
          label: t('fleetNavObjects'),
          icon: <DirectionsCarIcon />,
          path: '/',
          matches: ['/', '/map', '/objects'],
        },
        {
          label: t('fleetNavAlerts'),
          icon: <NotificationsActiveIcon />,
          path: '/alerts',
          matches: ['/alerts', '/event'],
          hidden: !can('alerts'),
        },
        {
          label: t('fleetNavHistory'),
          icon: <HistoryIcon />,
          path: '/history',
          matches: ['/history', '/replay'],
          hidden: !can('history'),
        },
        {
          label: t('fleetNavReports'),
          icon: <AssessmentIcon />,
          path: '/reports',
          matches: ['/reports'],
          hidden: disableReports || !can('reports'),
        },
        {
          label: t('fleetNavFuel'),
          icon: <LocalGasStationIcon />,
          path: '/fuel',
          matches: ['/fuel'],
          hidden: !can('history'),
        },
        {
          label: t('fleetNavSendCommand'),
          icon: <SendIcon />,
          path: '/send-command',
          matches: ['/send-command'],
          hidden: readonly || !can('send_command'),
        },
        {
          label: t('fleetNavCameras'),
          icon: <VideocamIcon />,
          path: '/cameras',
          matches: ['/cameras', '/stream'],
          hidden: !can('camera'),
        },
        {
          label: t('fleetNavSharing'),
          icon: <ShareIcon />,
          path: '/sharing',
          matches: ['/sharing'],
          hidden: readonly || !can('sharing'),
        },
        {
          label: t('fleetNavGpsActivation'),
          icon: <GpsFixedIcon />,
          path: '/gps-activation',
          matches: ['/gps-activation', '/settings/device'],
          hidden: readonly || !can('gps_device_activation'),
        },
        {
          label: t('fleetNavMaintenance'),
          icon: <BuildIcon />,
          path: '/settings/maintenances',
          matches: ['/settings/maintenance'],
          hidden: readonly || features.disableMaintenance || !can('maintenance'),
        },
        {
          label: t('fleetNavExpenses'),
          icon: <ReceiptLongIcon />,
          path: '/expenses',
          matches: ['/expenses'],
          hidden: !can('device_expenses'),
        },
        {
          label: t('fleetNavTasks'),
          icon: <TaskAltIcon />,
          path: '/tasks',
          matches: ['/tasks'],
          hidden: !can('tasks'),
        },
        {
          label: t('fleetNavDrivers'),
          icon: <PersonIcon />,
          path: '/settings/drivers',
          matches: ['/settings/driver'],
          hidden: readonly || features.disableDrivers || !can('drivers'),
        },
        {
          label: t('fleetNavChat'),
          icon: <ChatIcon />,
          path: '/chat',
          matches: ['/chat'],
          hidden: !can('chat'),
        },
        {
          label: t('fleetNavGeofencing'),
          icon: <DrawIcon />,
          path: '/geofences',
          matches: ['/geofences', '/settings/geofence'],
          hidden: !can('geofences'),
        },
        {
          label: t('fleetNavRoutes'),
          icon: <RouteIcon />,
          path: '/routes',
          matches: ['/routes'],
          hidden: !can('routes'),
        },
        {
          label: t('fleetNavPoi'),
          icon: <PlaceIcon />,
          path: '/points',
          matches: ['/points', '/settings/point'],
          hidden: !can('poi'),
        },
        {
          label: t('fleetNavOverview'),
          icon: <DashboardIcon />,
          path: '/overview',
          matches: ['/overview', '/dashboard'],
        },
      ].filter((item) => !item.hidden),
    [can, disableReports, features.disableDrivers, features.disableMaintenance, readonly, t],
  );

  // Admin menu stays active on /admin pages and on the settings editors opened from them.
  const inAdmin =
    location.pathname.startsWith('/admin') ||
    (adminContext && location.pathname.startsWith('/settings'));

  useEffect(() => {
    const path = location.pathname;
    let next = null;
    if (path.startsWith('/admin')) {
      next = true;
    } else if (!path.startsWith('/settings')) {
      next = false;
    }
    if (next !== null) {
      setAdminContext(next);
      window.sessionStorage.setItem('gpswoxAdminContext', String(next));
    }
  }, [location.pathname]);

  useEffect(() => {
    if (inAdmin && !manager) {
      setAdminContext(false);
      window.sessionStorage.setItem('gpswoxAdminContext', 'false');
      navigate('/', { replace: true });
    }
  }, [inAdmin, manager, navigate]);

  const adminItems = [
    {
      label: t('fleetNavClients'),
      icon: <PeopleIcon />,
      path: '/admin/clients',
      matches: ['/admin/clients'],
    },
    {
      label: t('fleetNavObjects'),
      icon: <DirectionsCarIcon />,
      path: '/admin/objects',
      matches: ['/admin/objects'],
    },
    {
      label: t('fleetNavSettings'),
      icon: <SettingsIcon />,
      path: '/admin/settings',
      matches: ['/admin/settings'],
    },
    {
      label: t('fleetNavManagement'),
      icon: <FolderIcon />,
      path: '/admin/management',
      matches: ['/admin/management'],
    },
    ...(admin
      ? [
          {
            label: t('fleetNavSensorGroups'),
            icon: <SensorsIcon />,
            path: '/admin/sensor-groups',
            matches: ['/admin/sensor-groups'],
          },
        ]
      : []),
    {
      label: t('fleetNavLogs'),
      icon: <NotesIcon />,
      path: '/admin/logs',
      matches: ['/admin/logs'],
    },
  ];

  const activeItem = [...(inAdmin ? adminItems : navItems)]
    .filter((item) =>
      item.matches.some((path) =>
        path === '/'
          ? location.pathname === '/' || location.pathname === '/map'
          : location.pathname.startsWith(path),
      ),
    )
    .sort((a, b) => b.matches[0].length - a.matches[0].length)[0];

  const handleNavigate = (path) => {
    setMobileOpen(false);
    const admin = path.startsWith('/admin');
    setAdminContext(admin);
    window.sessionStorage.setItem('gpswoxAdminContext', String(admin));
    navigate(path);
  };

  const handleLogout = async () => {
    setAccountAnchor(null);
    window.sessionStorage.setItem('gpswoxAdminContext', 'false');
    await fetch('api/session', { method: 'DELETE' });
    nativePostMessage('logout');
    dispatch(sessionActions.updateUser(null));
    navigate('/login');
  };

  const renderNavItem = (item, mobile = false) => {
    const selected = activeItem?.path === item.path;
    const compact = collapsed && !mobile;
    return (
      <Tooltip key={item.path} title={compact ? item.label : ''} placement="right">
        <ListItemButton
          className={classes.link}
          selected={selected}
          onClick={() => handleNavigate(item.path)}
          sx={compact ? { justifyContent: 'center', padding: 0 } : undefined}
        >
          <ListItemIcon className={classes.linkIcon} sx={compact ? { minWidth: 0 } : undefined}>
            {item.icon}
          </ListItemIcon>
          {!compact && <ListItemText className={classes.linkText} primary={item.label} />}
        </ListItemButton>
      </Tooltip>
    );
  };

  const sidebarContent = (mobile = false) => {
    const compact = collapsed && !mobile;
    return (
      <>
        <div className={classes.brand}>
          <div className={classes.brandIcon}>
            <DirectionsCarIcon fontSize="small" />
          </div>
          {!compact && (
            <Typography className={classes.brandName}>{serverTitle || 'Fleet Manager'}</Typography>
          )}
          {!mobile && (
            <IconButton
              size="small"
              onClick={toggleCollapsed}
              sx={{ marginLeft: compact ? 0 : 'auto' }}
            >
              <MenuIcon fontSize="small" />
            </IconButton>
          )}
        </div>
        <div className={classes.nav}>
          {inAdmin ? (
            <>
              <ListItemButton className={classes.link} onClick={() => handleNavigate('/')}>
                <ListItemIcon className={classes.linkIcon}>
                  <MapIcon />
                </ListItemIcon>
                {!compact && <ListItemText className={classes.linkText} primary={t('mapTitle')} />}
              </ListItemButton>
              <Divider sx={{ my: 0.5 }} />
              {adminItems.map((item) => renderNavItem(item, mobile))}
            </>
          ) : (
            <>
              {manager && (
                <>
                  <ListItemButton
                    className={classes.adminLink}
                    selected={location.pathname.startsWith('/admin')}
                    onClick={() => handleNavigate('/admin/clients')}
                    sx={compact ? { justifyContent: 'center', padding: 0 } : undefined}
                  >
                    <ListItemIcon
                      className={classes.linkIcon}
                      sx={compact ? { minWidth: 0 } : undefined}
                    >
                      <AdminPanelSettingsIcon />
                    </ListItemIcon>
                    {!compact && <ListItemText className={classes.linkText} primary="Admin" />}
                  </ListItemButton>
                  <Divider sx={{ my: 0.5 }} />
                </>
              )}
              {navItems.map((item) => renderNavItem(item, mobile))}
            </>
          )}
        </div>
        <Divider />
        <div
          className={classes.account}
          onClick={(event) => setAccountAnchor(event.currentTarget)}
          sx={compact ? { justifyContent: 'center', margin: 0.5, padding: 0.5 } : undefined}
        >
          <Tooltip title="Language">
            <IconButton
              size="small"
              onClick={(event) => {
                event.stopPropagation();
                handleNavigate('/settings/preferences');
              }}
            >
              <LanguageIcon fontSize="small" />
            </IconButton>
          </Tooltip>
          {!compact && (
            <>
              <div className={classes.accountText}>
                <Typography className={classes.accountName}>account</Typography>
                <Typography className={classes.accountEmail}>{user?.email}</Typography>
              </div>
              <Avatar sx={{ width: 28, height: 28 }}>
                <PersonIcon fontSize="small" />
              </Avatar>
            </>
          )}
        </div>
        <Menu
          anchorEl={accountAnchor}
          open={Boolean(accountAnchor)}
          onClose={() => setAccountAnchor(null)}
        >
          <MuiMenuItem
            onClick={() => {
              setAccountAnchor(null);
              handleNavigate(`/settings/user/${user.id}`);
            }}
          >
            Account settings
          </MuiMenuItem>
          <MuiMenuItem onClick={handleLogout}>
            <ListItemIcon>
              <LogoutIcon fontSize="small" />
            </ListItemIcon>
            Logout
          </MuiMenuItem>
        </Menu>
      </>
    );
  };

  const width = collapsed ? collapsedWidth : expandedWidth;
  const contextValue = { enabled: true, collapsed, width };
  const sectionTitle = inAdmin
    ? activeItem?.label || 'Admin'
    : activeItem?.label || 'Fleet Management';

  return (
    <GpswoxLayoutContext value={contextValue}>
      <AppBar position="fixed" className={classes.topbar}>
        <Toolbar variant="dense" sx={{ minHeight: gpswoxTopbarHeight, gap: 1 }}>
          {!desktop && (
            <IconButton color="inherit" edge="start" onClick={() => setMobileOpen(true)}>
              <MenuIcon />
            </IconButton>
          )}
          <div className={classes.topbarBrand} style={{ width: desktop ? width : 'auto' }}>
            <MapIcon fontSize="small" />
            {(!desktop || !collapsed) && <span>Fleet Console</span>}
          </div>
          <Typography className={classes.topbarTitle} noWrap>
            {sectionTitle}
          </Typography>
          <Chip
            className={classes.liveChip}
            size="small"
            variant="outlined"
            label={socket === true ? 'Live' : socket === false ? 'Reconnecting' : 'Connecting'}
          />
        </Toolbar>
      </AppBar>

      {desktop ? (
        <Drawer
          variant="permanent"
          className={cx(classes.sidebar, collapsed && classes.collapsed)}
          classes={{ paper: classes.sidebarPaper }}
          sx={{
            width,
            '& .MuiDrawer-paper': {
              width,
              top: gpswoxTopbarHeight,
              height: `calc(100% - ${gpswoxTopbarHeight}px)`,
            },
          }}
        >
          {sidebarContent()}
        </Drawer>
      ) : (
        <Drawer
          variant="temporary"
          open={mobileOpen}
          onClose={() => setMobileOpen(false)}
          classes={{ paper: classes.mobilePaper }}
          ModalProps={{ keepMounted: true }}
        >
          {sidebarContent(true)}
        </Drawer>
      )}

      <Box
        className={cx(
          classes.content,
          collapsed && desktop && classes.contentCollapsed,
          !desktop && classes.contentMobile,
        )}
        sx={{ width: desktop ? `calc(100% - ${width}px)` : '100%' }}
      >
        {children}
      </Box>
    </GpswoxLayoutContext>
  );
};

export default GpswoxLayout;
