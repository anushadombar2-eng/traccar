import { useRef } from 'react';
import { useTranslation } from '../../common/components/LocalizationProvider';
import { map } from '../../map/core/MapView';
import useMapLayer from '../../map/core/useMapLayer';
import { findFonts } from '../../map/core/mapUtil';
import { defaultColor, validColor } from './geofenceUtil';
import { areaToMapGeometry } from './geofenceMap';

// Geofences shown on the geofencing map, filled with their background color.
const GeofenceLayer = ({ geofences, selectedId, onClick }) => {
  const t = useTranslation();
  const onClickRef = useRef(onClick);
  onClickRef.current = onClick;

  const features = geofences
    .map((geofence) => {
      const geometry = areaToMapGeometry(geofence.area);
      const color = geofence.attributes?.color;
      return geometry
        ? {
            type: 'Feature',
            id: geofence.id,
            geometry,
            properties: {
              id: geofence.id,
              name: geofence.name,
              color: validColor(color) ? color : defaultColor,
              width: geofence.id === selectedId ? 4 : 2,
              opacity: geofence.id === selectedId ? 0.4 : 0.25,
            },
          }
        : null;
    })
    .filter(Boolean);

  const click = (event) => {
    const id = event.features?.[0]?.properties?.id;
    if (id && onClickRef.current) onClickRef.current(id);
  };

  useMapLayer({
    layers: [
      {
        key: 'fill',
        type: 'fill',
        filter: ['all', ['==', '$type', 'Polygon']],
        metadata: { 'traccar:title': t('sharedGeofences') },
        paint: { 'fill-color': ['get', 'color'], 'fill-opacity': ['get', 'opacity'] },
        on: { click },
      },
      {
        key: 'line',
        type: 'line',
        metadata: { 'traccar:title': t('sharedGeofences') },
        paint: { 'line-color': ['get', 'color'], 'line-width': ['get', 'width'] },
        on: { click },
      },
      {
        key: 'title',
        type: 'symbol',
        metadata: { 'traccar:title': t('sharedGeofences') },
        layout: { 'text-field': '{name}', 'text-font': findFonts(map), 'text-size': 12 },
        paint: { 'text-halo-color': 'white', 'text-halo-width': 1 },
      },
    ],
    layersDeps: [t],
    data: { type: 'FeatureCollection', features },
    dataDeps: [geofences, selectedId],
  });

  return null;
};

export default GeofenceLayer;
