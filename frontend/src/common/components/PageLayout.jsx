import { useState } from 'react';
import {
  AppBar,
  Breadcrumbs,
  Divider,
  Drawer,
  IconButton,
  Paper,
  Toolbar,
  Typography,
  useMediaQuery,
  useTheme,
} from '@mui/material';
import { makeStyles } from 'tss-react/mui';
import ChevronLeftIcon from '@mui/icons-material/ChevronLeft';
import ChevronRightIcon from '@mui/icons-material/ChevronRight';
import MenuIcon from '@mui/icons-material/Menu';
import { useNavigate, useSearchParams, useLocation } from 'react-router-dom';
import { useTranslation } from './LocalizationProvider';
import BackIcon from './BackIcon';
import { useGpswoxLayout } from '../../fleet/GpswoxLayoutContext';

const useStyles = makeStyles()((theme, { miniVariant }) => ({
  root: {
    height: '100%',
    display: 'flex',
    [theme.breakpoints.down('md')]: {
      flexDirection: 'column',
    },
  },
  gpswoxRoot: {
    flexDirection: 'column',
  },
  subMenuBar: {
    display: 'flex',
    alignItems: 'center',
    gap: theme.spacing(1),
    padding: theme.spacing(0.5, 2),
    borderBottom: '1px solid #dde3e8',
    backgroundColor: '#ffffff',
    minHeight: 52,
    '@media print': {
      display: 'none',
    },
  },
  horizontalMenu: {
    display: 'flex',
    alignItems: 'center',
    overflowX: 'auto',
    flexGrow: 1,
    '& .MuiList-root': {
      display: 'flex',
      flexDirection: 'row',
      padding: 0,
    },
    '& .MuiListItemButton-root': {
      flexShrink: 0,
      width: 'auto',
      minHeight: 40,
      borderRadius: 8,
      marginRight: theme.spacing(0.5),
    },
    '& .MuiListItemText-primary': {
      fontSize: '0.8rem',
    },
    '& .MuiDivider-root': {
      display: 'none',
    },
  },
  desktopDrawer: {
    width: miniVariant ? theme.spacing(7) : theme.dimensions.drawerWidthDesktop,
    overflowX: 'hidden',
    transition: theme.transitions.create('width', {
      easing: theme.transitions.easing.sharp,
      duration: theme.transitions.duration.enteringScreen,
    }),
    ...(miniVariant && {
      '& .MuiListItemButton-root': {
        minHeight: 48,
      },
      '& .MuiListItemText-root': {
        display: 'none',
      },
    }),
    '@media print': {
      display: 'none',
    },
  },
  mobileDrawer: {
    width: theme.dimensions.drawerWidthTablet,
    '@media print': {
      display: 'none',
    },
  },
  mobileToolbar: {
    zIndex: 1,
    '@media print': {
      display: 'none',
    },
  },
  content: {
    flexGrow: 1,
    alignItems: 'stretch',
    display: 'flex',
    flexDirection: 'column',
    overflowY: 'auto',
  },
}));

const PageTitle = ({ breadcrumbs }) => {
  const theme = useTheme();
  const t = useTranslation();

  const desktop = useMediaQuery(theme.breakpoints.up('md'));

  const title = (key) => t(key) || key;

  if (desktop) {
    return (
      <Typography variant="h6" noWrap>
        {title(breadcrumbs[breadcrumbs.length - 1])}
      </Typography>
    );
  }
  return (
    <Breadcrumbs>
      {breadcrumbs.slice(0, -1).map((breadcrumb) => (
        <Typography variant="h6" color="inherit" key={breadcrumb}>
          {title(breadcrumb)}
        </Typography>
      ))}
      <Typography variant="h6" color="textPrimary">
        {title(breadcrumbs[breadcrumbs.length - 1])}
      </Typography>
    </Breadcrumbs>
  );
};

const PageLayout = ({ menu, breadcrumbs, children, showBack = true }) => {
  const [miniVariant, setMiniVariant] = useState(false);
  const { classes, cx } = useStyles({ miniVariant });
  const theme = useTheme();
  const navigate = useNavigate();
  const location = useLocation();
  const gpswox = useGpswoxLayout();

  const desktop = useMediaQuery(theme.breakpoints.up('md'));

  const [searchParams] = useSearchParams();

  const [openDrawer, setOpenDrawer] = useState(!desktop && searchParams.has('menu'));

  const toggleDrawer = () => setMiniVariant(!miniVariant);

  if (gpswox?.enabled && !menu && !showBack) {
    return (
      <div className={cx(classes.root, classes.gpswoxRoot)}>
        <div className={classes.content}>{children}</div>
      </div>
    );
  }

  return (
    <div className={cx(classes.root, gpswox?.enabled && classes.gpswoxRoot)}>
      {desktop && gpswox?.enabled ? (
        <Paper square elevation={0} className={classes.subMenuBar}>
          {showBack && (
            <IconButton edge="start" onClick={() => navigate(-1)}>
              <BackIcon />
            </IconButton>
          )}
          <PageTitle breadcrumbs={breadcrumbs} />
          {!location.pathname.startsWith('/admin') && (
            <div className={classes.horizontalMenu}>{menu}</div>
          )}
        </Paper>
      ) : desktop ? (
        <Drawer
          variant="permanent"
          className={classes.desktopDrawer}
          slotProps={{ paper: { className: classes.desktopDrawer } }}
        >
          <Toolbar>
            {!miniVariant && (
              <>
                <IconButton
                  color="inherit"
                  edge="start"
                  sx={{ mr: 2 }}
                  onClick={() => navigate('/')}
                >
                  <BackIcon />
                </IconButton>
                <PageTitle breadcrumbs={breadcrumbs} />
              </>
            )}
            <IconButton
              color="inherit"
              edge="start"
              sx={{ ml: miniVariant ? -2 : 'auto' }}
              onClick={toggleDrawer}
            >
              {miniVariant !== (theme.direction === 'rtl') ? (
                <ChevronRightIcon />
              ) : (
                <ChevronLeftIcon />
              )}
            </IconButton>
          </Toolbar>
          <Divider />
          {menu}
        </Drawer>
      ) : (
        <Drawer
          variant="temporary"
          open={openDrawer}
          onClose={() => setOpenDrawer(false)}
          slotProps={{ paper: { className: classes.mobileDrawer } }}
        >
          {menu}
        </Drawer>
      )}
      {!desktop && (
        <AppBar className={classes.mobileToolbar} position="static" color="inherit">
          <Toolbar>
            <IconButton
              color="inherit"
              edge="start"
              sx={{ mr: 2 }}
              onClick={() => setOpenDrawer(true)}
            >
              <MenuIcon />
            </IconButton>
            <PageTitle breadcrumbs={breadcrumbs} />
          </Toolbar>
        </AppBar>
      )}
      <div className={classes.content}>{children}</div>
    </div>
  );
};

export default PageLayout;
