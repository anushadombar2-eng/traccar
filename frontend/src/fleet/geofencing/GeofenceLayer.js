import { useRef } from 'react';
import { useTranslation } from '../../common/components/LocalizationProvider';
import { map } from '../../map/core/MapView';
import useMapLayer from '../../map/core/useMapLayer';
import { findFonts } from '../../map/core/mapUtil';
import { defaultColor, defaultRouteColor, isRouteArea, validColor } from './geofenceUtil';
import { areaToMapGeometry } from './geofenceMap';

// Geofences shown on the geofencing map, filled with their background color. Routes are drawn as
// thicker lines with the name along the line.
const GeofenceLayer = ({ geofences, selectedId, onClick }) => {
  const t = useTranslation();
  const onClickRef = useRef(onClick);
  onClickRef.current = onClick;

  const features = geofences
    .map((geofence) => {
      const geometry = areaToMapGeometry(geofence.area);
      const color = geofence.attributes?.color;
      const route = isRouteArea(geofence.area);
      const width = route ? 4 : 2;
      let fallback = defaultColor;
      if (route) fallback = defaultRouteColor;
      return geometry
        ? {
            type: 'Feature',
            id: geofence.id,
            geometry,
            properties: {
              id: geofence.id,
              name: geofence.name,
              color: validColor(color) ? color : fallback,
              width: geofence.id === selectedId ? width + 2 : width,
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
        layout: { 'line-join': 'round', 'line-cap': 'round' },
        paint: { 'line-color': ['get', 'color'], 'line-width': ['get', 'width'] },
        on: { click },
      },
      {
        key: 'title',
        type: 'symbol',
        filter: ['all', ['==', '$type', 'Polygon']],
        metadata: { 'traccar:title': t('sharedGeofences') },
        layout: { 'text-field': '{name}', 'text-font': findFonts(map), 'text-size': 12 },
        paint: { 'text-halo-color': 'white', 'text-halo-width': 1 },
      },
      {
        key: 'title-line',
        type: 'symbol',
        filter: ['all', ['==', '$type', 'LineString']],
        metadata: { 'traccar:title': t('sharedGeofences') },
        layout: {
          'symbol-placement': 'line',
          'text-field': '{name}',
          'text-font': findFonts(map),
          'text-size': 12,
          'text-offset': [0, -0.9],
        },
        paint: { 'text-halo-color': 'white', 'text-halo-width': 1.5 },
      },
    ],
    layersDeps: [t],
    data: { type: 'FeatureCollection', features },
    dataDeps: [geofences, selectedId],
  });

  return null;
};

export default GeofenceLayer;
