import { useCallback, useEffect } from 'react';
import { useSelector } from 'react-redux';
import { map } from './core/MapView';
import MapMarkers from './MapMarkers';
import { formatTime, getStatusColor } from '../common/util/formatter';
import { mapIconKey } from './core/preloadImages';
import { useAttributePreference } from '../common/util/preferences';
import { fromMapCoordinates } from './core/mapUtil';
import useDeviceIcons from './core/useDeviceIcons';
import { getIconColor, getMotionState } from '../common/util/objectIcons';

const MapPositionMarkers = ({
  positions,
  onMapClick,
  onMarkerClick,
  showStatus,
  selectedPosition,
  titleField,
  disabled,
  showTitles = true,
  cluster,
}) => {
  const devices = useSelector((state) => state.devices.items);
  const deviceIcons = useDeviceIcons();
  const selectedDeviceId = useSelector((state) => state.devices.selectedId);

  const mapClusterPreference = useAttributePreference('mapCluster', true);
  const mapCluster = cluster ?? mapClusterPreference;
  const directionType = useAttributePreference('mapDirection', 'selected');

  const onMapClickCallback = useCallback(
    (event) => {
      if (!event.defaultPrevented && onMapClick) {
        const [longitude, latitude] = fromMapCoordinates(event.lngLat.lng, event.lngLat.lat);
        onMapClick(latitude, longitude);
      }
    },
    [onMapClick],
  );

  useEffect(() => {
    map.on('click', onMapClickCallback);
    return () => map.off('click', onMapClickCallback);
  }, [onMapClickCallback]);

  const buildMarker = (position) => {
    const device = devices[position.deviceId];
    let showDirection;
    switch (directionType) {
      case 'none':
        showDirection = false;
        break;
      case 'all':
        showDirection = position.course > 0;
        break;
      default:
        showDirection = selectedPosition?.id === position.id && position.course > 0;
        break;
    }
    const titles = { name: device.name, fixTime: formatTime(position.fixTime, 'seconds') };
    let image;
    let rotate = false;
    const iconType = device.attributes?.iconType;
    if (iconType && !deviceIcons[device.id]) {
      // Icon type and status colors set in the object dialog (Icons tab).
      const colorName = getIconColor(
        device,
        showStatus ? getMotionState(device, position) : 'moving',
      );
      rotate = iconType === 'arrow' || iconType === 'rotating';
      image =
        iconType === 'arrow' ? `arrow-${colorName}` : `${mapIconKey(device.category)}-${colorName}`;
    } else {
      const color = showStatus
        ? position.attributes.color || getStatusColor(device.status)
        : 'neutral';
      image = deviceIcons[device.id] || `${mapIconKey(device.category)}-${color}`;
    }
    return {
      id: position.id,
      deviceId: position.deviceId,
      latitude: position.latitude,
      longitude: position.longitude,
      image,
      title: titles[titleField || 'name'],
      rotation: position.course,
      rotate,
      direction: showDirection && !rotate,
    };
  };

  const markers = positions.filter((it) => devices.hasOwnProperty(it.deviceId)).map(buildMarker);

  const onClick = useCallback(
    (properties) => onMarkerClick?.(properties.id, properties.deviceId),
    [onMarkerClick],
  );

  return (
    <>
      <MapMarkers
        markers={markers.filter((it) => it.deviceId !== selectedDeviceId)}
        showTitles={showTitles}
        direction
        cluster={mapCluster}
        onClick={onClick}
        disabled={disabled}
      />
      <MapMarkers
        markers={markers.filter((it) => it.deviceId === selectedDeviceId)}
        showTitles={showTitles}
        direction
        onClick={onClick}
        disabled={disabled}
      />
    </>
  );
};

export default MapPositionMarkers;
