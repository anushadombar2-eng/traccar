import { IconButton, Paper, Tooltip } from '@mui/material';
import { makeStyles } from 'tss-react/mui';
import FullscreenIcon from '@mui/icons-material/Fullscreen';
import FullscreenExitIcon from '@mui/icons-material/FullscreenExit';
import DirectionsCarIcon from '@mui/icons-material/DirectionsCar';
import LabelIcon from '@mui/icons-material/Label';
import DrawIcon from '@mui/icons-material/Draw';
import PlaceIcon from '@mui/icons-material/Place';
import RouteIcon from '@mui/icons-material/Route';
import AltRouteIcon from '@mui/icons-material/AltRoute';
import BubbleChartIcon from '@mui/icons-material/BubbleChart';
import CenterFocusStrongIcon from '@mui/icons-material/CenterFocusStrong';
import { useEffect, useState } from 'react';

const useStyles = makeStyles()((theme, { top }) => ({
  root: {
    position: 'fixed',
    top: top + 12,
    right: 56,
    zIndex: 4,
    display: 'flex',
    flexDirection: 'column',
    gap: theme.spacing(1),
    pointerEvents: 'auto',
    [theme.breakpoints.down('md')]: {
      display: 'none',
    },
  },
  group: {
    display: 'flex',
    flexDirection: 'column',
    borderRadius: 10,
    overflow: 'hidden',
    border: '1px solid #dde3e8',
  },
  button: {
    width: 36,
    height: 36,
    borderRadius: 0,
    color: '#ffffff',
    backgroundColor: '#1d9bd1',
    '&:hover': {
      backgroundColor: '#1789bb',
    },
    '& svg': {
      fontSize: 18,
    },
  },
  off: {
    color: '#4c4e61',
    backgroundColor: '#ffffff',
    '&:hover': {
      backgroundColor: '#f1f5f9',
    },
  },
}));

const ToolButton = ({ title, active = true, onClick, children }) => {
  const { classes, cx } = useStyles({ top: 0 });
  return (
    <Tooltip title={title} placement="left">
      <IconButton className={cx(classes.button, !active && classes.off)} onClick={onClick}>
        {children}
      </IconButton>
    </Tooltip>
  );
};

const MapToolbar = ({ top, layers, setLayers, onFitAll }) => {
  const { classes } = useStyles({ top });
  const [fullscreen, setFullscreen] = useState(Boolean(document.fullscreenElement));

  useEffect(() => {
    const listener = () => setFullscreen(Boolean(document.fullscreenElement));
    document.addEventListener('fullscreenchange', listener);
    return () => document.removeEventListener('fullscreenchange', listener);
  }, []);

  // Layers missing from older saved settings (routes) count as shown.
  const shown = (key) => layers[key] !== false && (key === 'routes' || !!layers[key]);
  const toggle = (key) => setLayers({ ...layers, [key]: !shown(key) });

  return (
    <div className={classes.root}>
      <Paper elevation={1} className={classes.group}>
        <ToolButton
          title={fullscreen ? 'Exit fullscreen' : 'Fullscreen'}
          active={false}
          onClick={() =>
            fullscreen ? document.exitFullscreen() : document.documentElement.requestFullscreen()
          }
        >
          {fullscreen ? <FullscreenExitIcon /> : <FullscreenIcon />}
        </ToolButton>
        <ToolButton title="Fit all objects" active={false} onClick={onFitAll}>
          <CenterFocusStrongIcon />
        </ToolButton>
      </Paper>
      <Paper elevation={1} className={classes.group}>
        <ToolButton title="Objects" active={layers.objects} onClick={() => toggle('objects')}>
          <DirectionsCarIcon />
        </ToolButton>
        <ToolButton title="Object names" active={layers.names} onClick={() => toggle('names')}>
          <LabelIcon />
        </ToolButton>
        <ToolButton title="Clustering" active={layers.cluster} onClick={() => toggle('cluster')}>
          <BubbleChartIcon />
        </ToolButton>
        <ToolButton title="Live tails" active={layers.tails} onClick={() => toggle('tails')}>
          <RouteIcon />
        </ToolButton>
        <ToolButton title="Geofences" active={layers.geofences} onClick={() => toggle('geofences')}>
          <DrawIcon />
        </ToolButton>
        <ToolButton title="Routes" active={shown('routes')} onClick={() => toggle('routes')}>
          <AltRouteIcon />
        </ToolButton>
        <ToolButton title="POI" active={layers.poi} onClick={() => toggle('poi')}>
          <PlaceIcon />
        </ToolButton>
      </Paper>
    </div>
  );
};

export default MapToolbar;
