import { parse, stringify } from 'wellknown';
import turfCircle from '@turf/circle';

// Traccar stores geofence areas as WKT with latitude first. The helpers here convert them to and
// from WGS84 GeoJSON geometry (longitude first).

export const defaultColor = '#7D7D7D';

export const validColor = (value) => /^#[0-9a-f]{6}$/i.test(value || '');

export const geofenceType = (area = '') => {
  if (area.startsWith('CIRCLE')) return 'circle';
  if (area.startsWith('LINESTRING')) return 'route';
  return 'polygon';
};

export const typeLabels = { polygon: 'Polygon', circle: 'Circle', route: 'Route' };

export const parseCircle = (area) => {
  const values = area
    .replace(/CIRCLE|\(|\)|,/g, ' ')
    .trim()
    .split(/ +/)
    .map(Number);
  return { latitude: values[0], longitude: values[1], radius: values[2] };
};

export const circleArea = ({ latitude, longitude, radius }) =>
  `CIRCLE (${latitude.toFixed(6)} ${longitude.toFixed(6)}, ${Math.round(radius)})`;

const swap = (coordinates) => {
  if (typeof coordinates[0] === 'number') return [coordinates[1], coordinates[0]];
  return coordinates.map(swap);
};

export const areaToGeometry = (area) => {
  if (!area) return null;
  if (geofenceType(area) === 'circle') {
    const { latitude, longitude, radius } = parseCircle(area);
    return turfCircle([longitude, latitude], radius, { steps: 48, units: 'meters' }).geometry;
  }
  const geometry = parse(area);
  return geometry ? { ...geometry, coordinates: swap(geometry.coordinates) } : null;
};

export const geometryToWkt = (geometry) =>
  stringify({ ...geometry, coordinates: swap(geometry.coordinates) });

// Bounding box [[west, south], [east, north]] of one or more geometries.
export const geometryBounds = (...geometries) => {
  const points = [];
  const collect = (coordinates) => {
    if (typeof coordinates[0] === 'number') points.push(coordinates);
    else coordinates.forEach(collect);
  };
  geometries.forEach((geometry) => collect(geometry.coordinates));
  const lngs = points.map((point) => point[0]);
  const lats = points.map((point) => point[1]);
  return [
    [Math.min(...lngs), Math.min(...lats)],
    [Math.max(...lngs), Math.max(...lats)],
  ];
};

export const distanceMeters = ([lng1, lat1], [lng2, lat2]) => {
  const toRad = (value) => (value * Math.PI) / 180;
  const dLat = toRad(lat2 - lat1);
  const dLng = toRad(lng2 - lng1);
  const a =
    Math.sin(dLat / 2) ** 2 +
    Math.cos(toRad(lat1)) * Math.cos(toRad(lat2)) * Math.sin(dLng / 2) ** 2;
  return 6371000 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
};

// KML colors are aabbggrr
const kmlToHex = (value) => {
  const color = (value || '').trim();
  return color.length === 8
    ? `#${color.slice(6, 8)}${color.slice(4, 6)}${color.slice(2, 4)}`
    : null;
};
const hexToKml = (hex, alpha = 'ff') =>
  `${alpha}${hex.slice(5, 7)}${hex.slice(3, 5)}${hex.slice(1, 3)}`.toLowerCase();

const kmlCoordinates = (text) =>
  text
    .trim()
    .split(/\s+/)
    .map((tuple) => tuple.split(',').map(Number))
    .filter((point) => point.length >= 2 && !Number.isNaN(point[0]) && !Number.isNaN(point[1]))
    .map(([lng, lat]) => [lng, lat]);

const parseKml = (text) => {
  const xml = new DOMParser().parseFromString(text, 'text/xml');
  const styles = {};
  Array.from(xml.getElementsByTagName('Style')).forEach((style) => {
    const color = style.getElementsByTagName('PolyStyle')[0]?.getElementsByTagName('color')[0];
    if (style.getAttribute('id') && color)
      styles[`#${style.getAttribute('id')}`] = kmlToHex(color.textContent);
  });
  return Array.from(xml.getElementsByTagName('Placemark'))
    .map((placemark) => {
      const name = placemark.getElementsByTagName('name')[0]?.textContent?.trim() || 'Geofence';
      const styleUrl = placemark.getElementsByTagName('styleUrl')[0]?.textContent?.trim();
      const inlineColor = placemark
        .getElementsByTagName('PolyStyle')[0]
        ?.getElementsByTagName('color')[0];
      const color = (inlineColor && kmlToHex(inlineColor.textContent)) || styles[styleUrl];
      const polygon = placemark.getElementsByTagName('Polygon')[0];
      const line = placemark.getElementsByTagName('LineString')[0];
      let geometry = null;
      if (polygon) {
        const ring = polygon.getElementsByTagName('outerBoundaryIs')[0] || polygon;
        const coordinates = kmlCoordinates(
          ring.getElementsByTagName('coordinates')[0]?.textContent || '',
        );
        if (coordinates.length >= 3) geometry = { type: 'Polygon', coordinates: [coordinates] };
      } else if (line) {
        const coordinates = kmlCoordinates(
          line.getElementsByTagName('coordinates')[0]?.textContent || '',
        );
        if (coordinates.length >= 2) geometry = { type: 'LineString', coordinates };
      }
      return geometry ? { name, area: geometryToWkt(geometry), color } : null;
    })
    .filter(Boolean);
};

const parseGeoJson = (text) => {
  const data = JSON.parse(text);
  const features = data.type === 'FeatureCollection' ? data.features : [data];
  return features
    .map((feature) => {
      const geometry = feature.geometry || feature;
      const properties = feature.properties || {};
      const name = properties.name || 'Geofence';
      const color = validColor(properties.color) ? properties.color : null;
      if (geometry.type === 'Point' && Number(properties.radius) > 0) {
        const [longitude, latitude] = geometry.coordinates;
        return {
          name,
          area: circleArea({ latitude, longitude, radius: Number(properties.radius) }),
          color,
        };
      }
      if (geometry.type === 'Polygon' || geometry.type === 'LineString') {
        return { name, area: geometryToWkt(geometry), color };
      }
      return null;
    })
    .filter(Boolean);
};

const parseGpx = (text) => {
  const xml = new DOMParser().parseFromString(text, 'text/xml');
  return Array.from(xml.getElementsByTagName('trkseg'))
    .map((segment, index) => {
      const coordinates = Array.from(segment.getElementsByTagName('trkpt')).map((point) => [
        Number(point.getAttribute('lon')),
        Number(point.getAttribute('lat')),
      ]);
      return coordinates.length >= 2
        ? { name: `Route ${index + 1}`, area: geometryToWkt({ type: 'LineString', coordinates }) }
        : null;
    })
    .filter(Boolean);
};

// Reads KML, GeoJSON or GPX files into { name, area, color } items.
export const parseGeofenceFile = (fileName, text) => {
  const lower = fileName.toLowerCase();
  if (lower.endsWith('.kml')) return parseKml(text);
  if (lower.endsWith('.gpx')) return parseGpx(text);
  return parseGeoJson(text);
};

const escapeXml = (value) =>
  String(value).replace(
    /[<>&'"]/g,
    (c) => ({ '<': '&lt;', '>': '&gt;', '&': '&amp;', "'": '&apos;', '"': '&quot;' })[c],
  );

export const geofencesToKml = (geofences) => {
  const placemarks = geofences
    .map((geofence) => {
      const geometry = areaToGeometry(geofence.area);
      if (!geometry) return '';
      const color = validColor(geofence.attributes?.color)
        ? geofence.attributes.color
        : defaultColor;
      const style = `<Style><LineStyle><color>${hexToKml(color)}</color><width>2</width></LineStyle><PolyStyle><color>${hexToKml(color, '55')}</color></PolyStyle></Style>`;
      const coordinates = (points) => points.map(([lng, lat]) => `${lng},${lat},0`).join(' ');
      const shape =
        geometry.type === 'LineString'
          ? `<LineString><coordinates>${coordinates(geometry.coordinates)}</coordinates></LineString>`
          : `<Polygon><outerBoundaryIs><LinearRing><coordinates>${coordinates(geometry.coordinates[0])}</coordinates></LinearRing></outerBoundaryIs></Polygon>`;
      return `<Placemark><name>${escapeXml(geofence.name)}</name>${style}${shape}</Placemark>`;
    })
    .join('');
  return `<?xml version="1.0" encoding="UTF-8"?><kml xmlns="http://www.opengis.net/kml/2.2"><Document><name>Geofences</name>${placemarks}</Document></kml>`;
};

export const downloadText = (fileName, text, type) => {
  const url = URL.createObjectURL(new Blob([text], { type }));
  const link = document.createElement('a');
  link.href = url;
  link.download = fileName;
  link.click();
  URL.revokeObjectURL(url);
};
