import { useCallback, useState } from 'react';
import { useTheme } from '@mui/material/styles';
import useMediaQuery from '@mui/material/useMediaQuery';
import { useDispatch, useSelector } from 'react-redux';
import MapView from '../map/core/MapView';
import MapSelectedDevice from '../map/main/MapSelectedDevice';
import MapAccuracy from '../map/main/MapAccuracy';
import MapGeofence from '../map/MapGeofence';
import MapCurrentLocation from '../map/MapCurrentLocation';
import PoiMap from '../map/main/PoiMap';
import MapPadding from '../map/MapPadding';
import { devicesActions } from '../store';
import MapDefaultCamera from '../map/main/MapDefaultCamera';
import MapLiveRoutes from '../map/main/MapLiveRoutes';
import MapPositionMarkers from '../map/MapPositionMarkers';
import MapOverlay from '../map/overlay/MapOverlay';
import MapGeocoder from '../map/control/MapGeocoder';
import MapScale from '../map/MapScale';
import MapRuler from '../map/control/MapRuler';
import MapNotification from '../map/control/MapNotification';
import useFeatures from '../common/util/useFeatures';

const defaultLayers = {
  objects: true,
  names: true,
  cluster: true,
  tails: false,
  geofences: true,
  routes: true,
  poi: true,
};

const MainMap = ({
  filteredPositions,
  selectedPosition,
  onEventsClick,
  layers = defaultLayers,
  paddingStart,
}) => {
  const theme = useTheme();
  const dispatch = useDispatch();

  const desktop = useMediaQuery(theme.breakpoints.up('md'));

  const eventsAvailable = useSelector((state) => !!state.events.items.length);

  const features = useFeatures();

  const [rulerActive, setRulerActive] = useState(false);

  const onMarkerClick = useCallback(
    (_, deviceId) => {
      dispatch(devicesActions.selectId(deviceId));
    },
    [dispatch],
  );

  const visiblePositions = layers.objects ? filteredPositions : [];

  return (
    <>
      <MapView>
        <MapOverlay />
        {layers.geofences && <MapGeofence show="zones" />}
        {layers.routes !== false && <MapGeofence show="routes" />}
        <MapAccuracy positions={visiblePositions} />
        <MapLiveRoutes
          deviceIds={visiblePositions.map((p) => p.deviceId)}
          forceType={layers.tails ? 'all' : undefined}
        />
        {layers.poi && <PoiMap />}
        <MapPositionMarkers
          positions={visiblePositions}
          onMarkerClick={onMarkerClick}
          selectedPosition={selectedPosition}
          showStatus
          showTitles={layers.names}
          cluster={layers.cluster}
          disabled={rulerActive}
        />
        <MapDefaultCamera filteredPositions={filteredPositions} />
        <MapSelectedDevice />
        <MapRuler positions={visiblePositions} onActiveChange={setRulerActive} />
        {!features.disableEvents && (
          <MapNotification enabled={eventsAvailable} onClick={onEventsClick} />
        )}
      </MapView>
      <MapScale />
      <MapCurrentLocation />
      <MapGeocoder />
      {desktop && !features.disableDeviceList && (
        <MapPadding
          start={
            paddingStart ??
            parseInt(theme.dimensions.drawerWidthDesktop, 10) + parseInt(theme.spacing(1.5), 10)
          }
        />
      )}
    </>
  );
};

export default MainMap;
