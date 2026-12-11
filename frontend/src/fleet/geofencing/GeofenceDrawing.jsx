import { useEffect, useMemo, useRef, useState } from 'react';
import turfCircle from '@turf/circle';
import MapboxDraw from '../../map/draw/MapDraw';
import drawTheme from '../../map/draw/theme';
import { map } from '../../map/core/MapView';
import useMapLayer from '../../map/core/useMapLayer';
import {
  circleArea,
  defaultColor,
  defaultRouteColor,
  distanceMeters,
  geofenceType,
  parseCircle,
  validColor,
} from './geofenceUtil';
import { areaToMapGeometry, mapGeometryToArea, mapPointToWgs, wgsPointToMap } from './geofenceMap';

const SHAPE_ID = 'geofence-shape';

const drawMode = (type) => (type === 'route' ? 'draw_line_string' : 'draw_polygon');

// Lines are drawn in the route color (the "color" property of the shape), thicker than the
// default theme so the route is easy to follow while editing.
const lineColor = ['coalesce', ['get', 'user_color'], defaultRouteColor];
const shapeTheme = drawTheme.map((layer) =>
  layer.id === 'gl-draw-line-inactive' || layer.id === 'gl-draw-line-active'
    ? {
        ...layer,
        paint: {
          'line-color': lineColor,
          'line-width': 4,
          'line-opacity': layer.id === 'gl-draw-line-active' ? 0.85 : 1,
        },
      }
    : layer,
);

const shapeColor = (color, type) => {
  if (validColor(color)) return color;
  return type === 'route' ? defaultRouteColor : defaultColor;
};

// Polygons and routes are drawn with mapbox-gl-draw: click to add points, click the first point
// (or double click) to finish, then drag the points to adjust the shape.
const ShapeDrawing = ({ type, area, onChange, resetKey, color }) => {
  const draw = useMemo(
    () =>
      new MapboxDraw({ displayControlsDefault: false, userProperties: true, styles: shapeTheme }),
    [],
  );
  const onChangeRef = useRef(onChange);
  onChangeRef.current = onChange;
  const typeRef = useRef(type);
  typeRef.current = type;
  const colorRef = useRef(shapeColor(color, type));
  colorRef.current = shapeColor(color, type);
  const initialAreaRef = useRef(area);

  useEffect(() => {
    map.addControl(draw);
    // Mode changes are deferred until mapbox-gl-draw finishes handling the current event.
    let disposed = false;
    const later = (action) =>
      queueMicrotask(() => {
        if (!disposed) action();
      });
    const restart = () => later(() => draw.changeMode(drawMode(typeRef.current)));
    const update = (event) => {
      const feature = event.features[0];
      if (feature) {
        onChangeRef.current(mapGeometryToArea(feature.geometry));
      }
    };
    const create = (event) => {
      const feature = event.features[0];
      if (!feature) return;
      draw.delete(feature.id);
      draw.add({
        type: 'Feature',
        id: SHAPE_ID,
        properties: { color: colorRef.current },
        geometry: feature.geometry,
      });
      onChangeRef.current(mapGeometryToArea(feature.geometry));
      later(() => draw.changeMode('direct_select', { featureId: SHAPE_ID }));
    };
    // Deleting the shape with the keyboard starts a new drawing.
    const remove = () => {
      onChangeRef.current('');
      restart();
    };
    // Escape cancels the drawing; start again so the user is never left without a tool.
    const modeChange = (event) => {
      if (event.mode === 'simple_select' && !draw.getAll().features.length) {
        restart();
      }
    };
    map.on('draw.create', create);
    map.on('draw.update', update);
    map.on('draw.delete', remove);
    map.on('draw.modechange', modeChange);
    return () => {
      disposed = true;
      map.off('draw.create', create);
      map.off('draw.update', update);
      map.off('draw.delete', remove);
      map.off('draw.modechange', modeChange);
      map.removeControl(draw);
    };
  }, [draw]);

  useEffect(() => {
    draw.deleteAll();
    const current = resetKey === 0 ? initialAreaRef.current : null;
    const geometry = current && geofenceType(current) === type ? areaToMapGeometry(current) : null;
    if (geometry) {
      draw.add({
        type: 'Feature',
        id: SHAPE_ID,
        properties: { color: colorRef.current },
        geometry,
      });
      draw.changeMode('direct_select', { featureId: SHAPE_ID });
    } else {
      draw.changeMode(drawMode(type));
    }
  }, [draw, type, resetKey]);

  // Color changes in the form repaint the shape without leaving the edit mode.
  const currentColor = shapeColor(color, type);
  useEffect(() => {
    const feature = draw.get(SHAPE_ID);
    if (feature && feature.properties?.color !== currentColor) {
      draw.add({ ...feature, properties: { ...feature.properties, color: currentColor } });
    }
  }, [draw, currentColor]);

  return null;
};

// Circles: click the center, move the pointer and click again to set the radius.
const CircleDrawing = ({ area, onChange, onStage, color }) => {
  const circle = area && geofenceType(area) === 'circle' ? parseCircle(area) : null;
  const [center, setCenter] = useState(null);
  const [preview, setPreview] = useState(null);
  const onChangeRef = useRef(onChange);
  onChangeRef.current = onChange;
  const onStageRef = useRef(onStage);
  onStageRef.current = onStage;

  useEffect(() => {
    onStageRef.current?.(center ? 'center' : 'start');
  }, [center]);

  // A finished circle is changed with the radius field or by drawing it again.
  const drawing = !circle || !!center;

  useEffect(() => {
    if (!drawing) return undefined;
    const canvas = map.getCanvas();
    canvas.style.cursor = 'crosshair';
    const click = (event) => {
      const point = [event.lngLat.lng, event.lngLat.lat];
      if (!center) {
        setCenter(point);
        setPreview(null);
      } else {
        const radius = Math.max(10, distanceMeters(center, point));
        const [longitude, latitude] = mapPointToWgs(center);
        onChangeRef.current(circleArea({ latitude, longitude, radius }));
        setCenter(null);
        setPreview(null);
      }
    };
    const move = (event) => {
      if (center) {
        setPreview(distanceMeters(center, [event.lngLat.lng, event.lngLat.lat]));
      }
    };
    map.on('click', click);
    map.on('mousemove', move);
    return () => {
      canvas.style.cursor = '';
      map.off('click', click);
      map.off('mousemove', move);
    };
  }, [center, drawing]);

  let geometry = null;
  let centerPoint = center;
  if (center && preview) {
    geometry = turfCircle(center, Math.max(10, preview), { steps: 64, units: 'meters' }).geometry;
  } else if (!center && circle) {
    geometry = areaToMapGeometry(area);
    centerPoint = wgsPointToMap([circle.longitude, circle.latitude]);
  }
  const fillColor = validColor(color) ? color : defaultColor;

  useMapLayer({
    layers: [
      { key: 'fill', type: 'fill', paint: { 'fill-color': ['get', 'color'], 'fill-opacity': 0.3 } },
      { key: 'line', type: 'line', paint: { 'line-color': ['get', 'color'], 'line-width': 2 } },
      {
        key: 'center',
        type: 'circle',
        filter: ['==', '$type', 'Point'],
        paint: {
          'circle-radius': 5,
          'circle-color': ['get', 'color'],
          'circle-stroke-color': '#ffffff',
          'circle-stroke-width': 2,
        },
      },
    ],
    layersDeps: [],
    data: {
      type: 'FeatureCollection',
      features: [
        ...(geometry ? [{ type: 'Feature', geometry, properties: { color: fillColor } }] : []),
        ...(centerPoint
          ? [
              {
                type: 'Feature',
                geometry: { type: 'Point', coordinates: centerPoint },
                properties: { color: fillColor },
              },
            ]
          : []),
      ],
    },
    dataDeps: [area, center, preview, fillColor],
  });

  return null;
};

const GeofenceDrawing = ({ type, area, onChange, onStage, color, resetKey }) =>
  type === 'circle' ? (
    <CircleDrawing key={resetKey} area={area} onChange={onChange} onStage={onStage} color={color} />
  ) : (
    <ShapeDrawing type={type} area={area} onChange={onChange} resetKey={resetKey} color={color} />
  );

export default GeofenceDrawing;
