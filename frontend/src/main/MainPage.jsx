import { lazy, Suspense, useState, useCallback, useEffect } from 'react';
import { Paper } from '@mui/material';
import { makeStyles } from 'tss-react/mui';
import { useTheme } from '@mui/material/styles';
import useMediaQuery from '@mui/material/useMediaQuery';
import { useDispatch, useSelector } from 'react-redux';
import { devicesActions } from '../store';
import usePersistedState from '../common/util/usePersistedState';
import EventsDrawer from './EventsDrawer';
import useFilter from './useFilter';
import MainToolbar from './MainToolbar';
import { useAttributePreference } from '../common/util/preferences';
import useFeatures from '../common/util/useFeatures';
import { gpswoxTopbarHeight } from '../fleet/GpswoxLayout';
import { useGpswoxLayout } from '../fleet/GpswoxLayoutContext';
import GroupedObjectList from '../fleet/objects/GroupedObjectList';
import ObjectDetailPanel from '../fleet/objects/ObjectDetailPanel';
import MapToolbar from '../fleet/objects/MapToolbar';
import { map } from '../map/core/MapView';

const MainMap = lazy(() => import('./MainMap'));

const drawerWidth = 340;

const useStyles = makeStyles()((theme, { sidebarOffset, topOffset }) => ({
  root: {
    height: '100%',
  },
  sidebar: {
    pointerEvents: 'none',
    display: 'flex',
    flexDirection: 'column',
    [theme.breakpoints.up('md')]: {
      position: 'fixed',
      left: sidebarOffset + 12,
      top: topOffset + 12,
      height: `calc(100% - ${topOffset + 24}px)`,
      width: drawerWidth,
      zIndex: 3,
    },
    [theme.breakpoints.down('md')]: {
      height: '100%',
      width: '100%',
    },
  },
  panel: {
    pointerEvents: 'auto',
    display: 'flex',
    flexDirection: 'column',
    minHeight: 0,
    maxHeight: '100%',
    borderRadius: 12,
    overflow: 'hidden',
    border: '1px solid #dde3e8',
    [theme.breakpoints.down('md')]: {
      borderRadius: 0,
    },
  },
  header: {
    flexShrink: 0,
    borderBottom: '1px solid #eef2f6',
  },
  middle: {
    flex: 1,
    display: 'grid',
    minHeight: 0,
  },
  contentMap: {
    pointerEvents: 'auto',
    gridArea: '1 / 1',
  },
  contentList: {
    gridArea: '1 / 1',
    zIndex: 4,
    display: 'flex',
    minHeight: 0,
  },
}));

const MainPage = () => {
  const dispatch = useDispatch();
  const theme = useTheme();
  const gpswox = useGpswoxLayout();

  const sidebarOffset = gpswox?.enabled ? gpswox.width : 0;
  const topOffset = gpswox?.enabled ? gpswoxTopbarHeight : 0;
  const { classes } = useStyles({ sidebarOffset, topOffset });

  const features = useFeatures();
  const desktop = useMediaQuery(theme.breakpoints.up('md'));
  const mapOnSelect = useAttributePreference('mapOnSelect', true);

  const selectedDeviceId = useSelector((state) => state.devices.selectedId);
  const positions = useSelector((state) => state.session.positions);
  const [filteredPositions, setFilteredPositions] = useState([]);
  const [filteredDevices, setFilteredDevices] = useState([]);

  const [keyword, setKeyword] = useState('');
  const [filter, setFilter] = usePersistedState('deviceFilter', {
    statuses: [],
    groups: [],
    geofences: [],
  });
  const [filterSort, setFilterSort] = usePersistedState('filterSort', '');
  const [filterMap, setFilterMap] = usePersistedState('filterMap', false);
  const [hiddenIds, setHiddenIds] = usePersistedState('hiddenObjectIds', []);
  const [layers, setLayers] = usePersistedState('mapLayers', {
    objects: true,
    names: true,
    cluster: true,
    tails: false,
    geofences: true,
    routes: true,
    poi: true,
  });

  const [devicesOpen, setDevicesOpen] = useState(desktop);
  const [eventsOpen, setEventsOpen] = useState(false);

  const onEventsClick = useCallback(() => setEventsOpen(true), [setEventsOpen]);

  useEffect(() => {
    if (!desktop && mapOnSelect && selectedDeviceId) {
      setDevicesOpen(false);
    }
  }, [desktop, mapOnSelect, selectedDeviceId]);

  useFilter(
    keyword,
    filter,
    filterSort,
    filterMap && !features.disableDeviceList,
    positions,
    setFilteredDevices,
    setFilteredPositions,
  );

  const hidden = new Set(hiddenIds);
  const mapPositions = filteredPositions.filter((position) => !hidden.has(position.deviceId));
  const selectedPosition = mapPositions.find(
    (position) => selectedDeviceId && position.deviceId === selectedDeviceId,
  );

  const fitAll = () => {
    if (!mapPositions.length) return;
    const lngs = mapPositions.map((p) => p.longitude);
    const lats = mapPositions.map((p) => p.latitude);
    map.fitBounds(
      [
        [Math.min(...lngs), Math.min(...lats)],
        [Math.max(...lngs), Math.max(...lats)],
      ],
      { padding: 80, maxZoom: 15, duration: 500 },
    );
  };

  const mapElement = (
    <Suspense fallback={null}>
      <MainMap
        filteredPositions={mapPositions}
        selectedPosition={selectedPosition}
        onEventsClick={onEventsClick}
        layers={layers}
        paddingStart={drawerWidth + 24}
      />
    </Suspense>
  );

  return (
    <div className={classes.root}>
      {desktop && mapElement}
      {desktop && (
        <MapToolbar top={topOffset} layers={layers} setLayers={setLayers} onFitAll={fitAll} />
      )}
      <div className={classes.sidebar}>
        {!features.disableDeviceList && (
          <Paper elevation={2} className={classes.panel}>
            <div className={classes.header}>
              <MainToolbar
                filteredDevices={filteredDevices}
                devicesOpen={desktop || devicesOpen}
                setDevicesOpen={setDevicesOpen}
                keyword={keyword}
                setKeyword={setKeyword}
                filter={filter}
                setFilter={setFilter}
                filterSort={filterSort}
                setFilterSort={setFilterSort}
                filterMap={filterMap}
                setFilterMap={setFilterMap}
              />
            </div>
            {(desktop || devicesOpen) && (
              <GroupedObjectList
                devices={filteredDevices}
                hiddenIds={hiddenIds}
                setHiddenIds={setHiddenIds}
              />
            )}
          </Paper>
        )}
        {!desktop && !devicesOpen && (
          <div className={classes.middle}>
            <div className={classes.contentMap}>{mapElement}</div>
          </div>
        )}
      </div>
      <EventsDrawer open={eventsOpen} onClose={() => setEventsOpen(false)} />
      {selectedDeviceId && !features.disableStatusCard && (
        <ObjectDetailPanel
          deviceId={selectedDeviceId}
          position={positions[selectedDeviceId]}
          left={desktop ? sidebarOffset + drawerWidth + 12 : 0}
          onClose={() => dispatch(devicesActions.selectId(null))}
        />
      )}
    </div>
  );
};

export default MainPage;
