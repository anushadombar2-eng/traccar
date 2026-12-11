import { fromMapCoordinates, toMapCoordinates } from '../../map/core/mapUtil';
import { areaToGeometry, geometryToWkt } from './geofenceUtil';

// Some map styles use a shifted coordinate system (for example GCJ-02), so geometry shown on the
// map is converted from and to the WGS84 values stored on the server.

const convert = (coordinates, transform) => {
  if (typeof coordinates[0] === 'number') return transform(coordinates[0], coordinates[1]);
  return coordinates.map((item) => convert(item, transform));
};

export const areaToMapGeometry = (area) => {
  const geometry = areaToGeometry(area);
  return geometry
    ? { ...geometry, coordinates: convert(geometry.coordinates, toMapCoordinates) }
    : null;
};

export const mapGeometryToArea = (geometry) =>
  geometryToWkt({ ...geometry, coordinates: convert(geometry.coordinates, fromMapCoordinates) });

export const mapPointToWgs = ([longitude, latitude]) => fromMapCoordinates(longitude, latitude);

export const wgsPointToMap = ([longitude, latitude]) => toMapCoordinates(longitude, latitude);
