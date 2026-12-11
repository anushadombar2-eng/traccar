import { useEffect, useMemo, useRef, useState } from 'react';
import { useDispatch, useSelector } from 'react-redux';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { Box, Paper, Snackbar, Typography, useMediaQuery } from '@mui/material';
import { useTheme } from '@mui/material/styles';
import TouchAppIcon from '@mui/icons-material/TouchApp';
import RouteIcon from '@mui/icons-material/Route';
import MapView, { map, useMapReady } from '../../map/core/MapView';
import MapScale from '../../map/MapScale';
import MapCurrentLocation from '../../map/MapCurrentLocation';
import MapGeocoder from '../../map/control/MapGeocoder';
import MapPadding from '../../map/MapPadding';
import MapPositionMarkers from '../../map/MapPositionMarkers';
import MapDefaultCamera from '../../map/main/MapDefaultCamera';
import { useTranslation } from '../../common/components/LocalizationProvider';
import { useAttributePreference } from '../../common/util/preferences';
import { usePermissionCheck, useRestriction } from '../../common/util/permissions';
import { speedFromKnots, speedToKnots, speedUnitString } from '../../common/util/converter';
import { formatDistance } from '../../common/util/formatter';
import usePersistedState from '../../common/util/usePersistedState';
import fetchOrThrow from '../../common/util/fetchOrThrow';
import { geofencesActions } from '../../store';
import { useCatch } from '../../reactHelper';
import GeofenceLayer from './GeofenceLayer';
import GeofenceDrawing from './GeofenceDrawing';
import GeofenceListPanel from './GeofenceListPanel';
import GeofenceFormPanel, { isFormValid } from './GeofenceFormPanel';
import RouteFormPanel from './RouteFormPanel';
import GeofenceGroupsDialog, { NewGroupDialog } from './GeofenceGroupsDialog';
import useGeofences from './useGeofences';
import {
  defaultColor,
  defaultRouteColor,
  geofenceType,
  geometryBounds,
  routeLengthMeters,
  validColor,
} from './geofenceUtil';
import { areaToMapGeometry } from './geofenceMap';

const panelWidth = 340;

const defaultLayers = {
  objects: true,
  names: true,
  cluster: true,
  tails: false,
  geofences: true,
  routes: true,
  poi: true,
};

// The page shows geofences (polygons and circles) or routes (lines), as the GPSWOX Geofencing and
// Routes pages.
const kinds = {
  geofence: {
    path: '/geofences',
    feature: 'geofences',
    layer: 'geofences',
    item: 'geofence',
    groupsTitle: 'Geofence groups',
    texts: {
      title: 'Geofencing',
      add: 'Add geofence',
      hidden: 'Geofences are hidden on the map.',
    },
  },
  route: {
    path: '/routes',
    feature: 'routes',
    layer: 'routes',
    item: 'route',
    groupsTitle: 'Route groups',
    texts: {
      title: 'Routes',
      add: 'Add route',
      hidden: 'Routes are hidden on the map.',
    },
  },
};

const jsonHeaders = { 'Content-Type': 'application/json' };

const emptyForm = {
  id: null,
  original: null,
  name: '',
  type: 'polygon',
  area: '',
  deviceId: '',
  groupId: '',
  speedLimit: '',
  color: defaultColor,
  polylineDistance: '',
  legacyLinks: false,
  resetKey: 0,
};

const emptyRouteForm = { ...emptyForm, type: 'route', color: defaultRouteColor };

const formFromGeofence = (geofence, speedUnit) => {
  const attributes = geofence.attributes || {};
  const legacyLinks = !attributes.allDevices && !attributes.deviceId;
  let deviceId = '';
  if (attributes.deviceId) deviceId = Number(attributes.deviceId);
  else if (legacyLinks) deviceId = 'keep';
  return {
    id: geofence.id,
    original: geofence,
    name: geofence.name || '',
    type: geofenceType(geofence.area),
    area: geofence.area,
    deviceId,
    groupId: attributes.groupId ? Number(attributes.groupId) : '',
    speedLimit: attributes.speedLimit
      ? String(Math.round(speedFromKnots(Number(attributes.speedLimit), speedUnit) * 10) / 10)
      : '',
    color: validColor(attributes.color)
      ? attributes.color.toUpperCase()
      : geofenceType(geofence.area) === 'route'
        ? defaultRouteColor
        : defaultColor,
    polylineDistance: attributes.polylineDistance ? String(attributes.polylineDistance) : '',
    legacyLinks,
    resetKey: 0,
  };
};

// Moves the camera; a new request object triggers a new move. Rendered after MapPadding, so the
// panel padding is already applied when the map becomes ready.
const MapFit = ({ request }) => {
  const mapReady = useMapReady();
  useEffect(() => {
    if (mapReady && request) {
      map.fitBounds(request.bounds, {
        padding: 60,
        maxZoom: request.maxZoom ?? 16,
        duration: request.instant ? 0 : 600,
      });
    }
  }, [mapReady, request]);
  return null;
};

const mapHint = (form, circleStage) => {
  if (form.area) {
    if (form.type === 'circle') {
      return 'Change the radius in the form, or select Redraw to place the circle again.';
    }
    return form.type === 'route'
      ? 'Drag the points to change the line.'
      : 'Drag the points to change the shape.';
  }
  if (form.type === 'circle') {
    return circleStage === 'center'
      ? 'Click again to set the radius.'
      : 'Click to set the center of the circle.';
  }
  if (form.type === 'route') {
    return 'Click to start drawing line. Double-click to finish.';
  }
  return 'Click to start drawing shape. Click the first point to finish.';
};

const GeofencingPage = ({ kind = 'geofence' }) => {
  const theme = useTheme();
  const t = useTranslation();
  const dispatch = useDispatch();
  const navigate = useNavigate();
  const desktop = useMediaQuery(theme.breakpoints.up('md'));
  const config = kinds[kind];
  const route = kind === 'route';
  const can = usePermissionCheck();
  const restricted = useRestriction('readonly');
  // Edit permission of the client dialog: without it the page only shows the items.
  const readonly = restricted || !can(config.feature, 'e');
  const canRemove = !restricted && can(config.feature, 'r');
  const [searchParams, setSearchParams] = useSearchParams();

  const speedUnit = useAttributePreference('speedUnit', 'kmh');
  const distanceUnit = useAttributePreference('distanceUnit', 'km');
  const devicesById = useSelector((state) => state.devices.items);
  const positionsById = useSelector((state) => state.session.positions);
  const devices = useMemo(
    () => Object.values(devicesById).sort((a, b) => a.name.localeCompare(b.name)),
    [devicesById],
  );
  const positions = useMemo(() => Object.values(positionsById), [positionsById]);

  const {
    geofences,
    loaded,
    groups,
    reloadGroups,
    update,
    setVisibility,
    remove,
    importFile,
    exportKml,
  } = useGeofences(kind);

  const [layers, setLayers] = usePersistedState('mapLayers', defaultLayers);
  const [form, setForm] = useState(null);
  const [linkedDevices, setLinkedDevices] = useState([]);
  const [saving, setSaving] = useState(false);
  const [focusedId, setFocusedId] = useState(null);
  const [circleStage, setCircleStage] = useState('start');
  const [fitRequest, setFitRequest] = useState(null);
  const [groupsOpen, setGroupsOpen] = useState(false);
  const [newGroupOpen, setNewGroupOpen] = useState(false);
  const [notice, setNotice] = useState(null);
  const fileInputRef = useRef(null);
  const initializedRef = useRef(false);

  // Older saved layer settings have no routes entry: routes are shown then.
  const layerHidden = layers[config.layer] === false || (!route && !layers.geofences);

  const fitTo = (list, instant) => {
    const geometries = list.map((item) => areaToMapGeometry(item.area)).filter(Boolean);
    if (geometries.length) {
      setFitRequest({ bounds: geometryBounds(...geometries), instant });
    }
  };

  const focus = (geofence) => {
    setFocusedId(geofence.id);
    fitTo([geofence]);
  };

  const openNew = () => {
    setFocusedId(null);
    setLinkedDevices([]);
    setCircleStage('start');
    setForm(route ? { ...emptyRouteForm } : { ...emptyForm });
  };

  const openEdit = useCatch(async (geofence) => {
    setFocusedId(geofence.id);
    fitTo([geofence]);
    setLinkedDevices([]);
    setCircleStage('start');
    setForm(formFromGeofence(geofence, speedUnit));
    if (!route) {
      const response = await fetchOrThrow(`api/devices?geofenceId=${geofence.id}`);
      setLinkedDevices(await response.json());
    }
  });

  // Links from the table view: ?new=1, ?edit=ID and ?focus=ID.
  useEffect(() => {
    if (!loaded || initializedRef.current) return;
    initializedRef.current = true;
    const editId = Number(searchParams.get('edit'));
    const focusId = Number(searchParams.get('focus'));
    const target = geofences.find((item) => item.id === (editId || focusId));
    if (searchParams.get('new') && !readonly) {
      openNew();
    } else if (editId && target && !readonly) {
      openEdit(target);
    } else if (target) {
      focus(target);
    } else {
      fitTo(
        geofences.filter((item) => !item.attributes?.hide),
        true,
      );
    }
    if (searchParams.toString()) {
      setSearchParams({}, { replace: true });
    }
    // Runs once, when the geofences are first loaded.
    // eslint-disable-next-line @eslint-react/exhaustive-deps
  }, [loaded]);

  const setField = (key, value) => setForm((previous) => ({ ...previous, [key]: value }));

  const changeType = (type) => {
    setCircleStage('start');
    setForm((previous) =>
      previous.type === type
        ? previous
        : { ...previous, type, area: '', resetKey: previous.resetKey + 1 },
    );
  };

  const redraw = () => {
    setCircleStage('start');
    setForm((previous) => ({ ...previous, area: '', resetKey: previous.resetKey + 1 }));
  };

  // Routes have no object field: like the GPSWOX API, a new route applies to all objects.
  const saveRoute = async () => {
    const { original } = form;
    const attributes = { ...(original?.attributes || {}) };
    attributes.color = form.color.toUpperCase();
    if (form.groupId) attributes.groupId = form.groupId;
    else delete attributes.groupId;
    const corridor = Number(form.polylineDistance);
    if (form.polylineDistance !== '' && corridor > 0) attributes.polylineDistance = corridor;
    else delete attributes.polylineDistance;
    if (!original) attributes.allDevices = true;
    const item = { ...(original || {}), name: form.name.trim(), area: form.area, attributes };
    const response = await fetchOrThrow(
      original ? `api/geofences/${original.id}` : 'api/geofences',
      {
        method: original ? 'PUT' : 'POST',
        headers: jsonHeaders,
        body: JSON.stringify(item),
      },
    );
    return response.json();
  };

  const save = useCatch(async () => {
    if (!isFormValid(form)) return;
    setSaving(true);
    try {
      const { original } = form;
      if (route) {
        const saved = await saveRoute();
        dispatch(geofencesActions.update([saved]));
        setForm(null);
        setFocusedId(saved.id);
        setNotice(original ? 'Route saved.' : 'Route created.');
        return;
      }
      const attributes = { ...(original?.attributes || {}) };
      attributes.color = form.color.toUpperCase();
      if (form.groupId) attributes.groupId = form.groupId;
      else delete attributes.groupId;
      const speed = Number(form.speedLimit);
      if (form.speedLimit !== '' && speed > 0)
        attributes.speedLimit = speedToKnots(speed, speedUnit);
      else delete attributes.speedLimit;
      if (form.deviceId === '') {
        attributes.allDevices = true;
        delete attributes.deviceId;
      } else if (form.deviceId !== 'keep') {
        delete attributes.allDevices;
        attributes.deviceId = form.deviceId;
      }
      const item = { ...(original || {}), name: form.name.trim(), area: form.area, attributes };
      const response = await fetchOrThrow(
        original ? `api/geofences/${original.id}` : 'api/geofences',
        {
          method: original ? 'PUT' : 'POST',
          headers: jsonHeaders,
          body: JSON.stringify(item),
        },
      );
      const saved = await response.json();
      // Direct object links: one object, or none when the geofence applies to all objects.
      if (form.deviceId !== 'keep') {
        const target = form.deviceId === '' ? 0 : form.deviceId;
        for (const device of linkedDevices) {
          if (device.id !== target) {
            await fetchOrThrow('api/permissions', {
              method: 'DELETE',
              headers: jsonHeaders,
              body: JSON.stringify({ deviceId: device.id, geofenceId: saved.id }),
            });
          }
        }
        if (target && !linkedDevices.some((device) => device.id === target)) {
          await fetchOrThrow('api/permissions', {
            method: 'POST',
            headers: jsonHeaders,
            body: JSON.stringify({ deviceId: target, geofenceId: saved.id }),
          });
        }
      }
      dispatch(geofencesActions.update([saved]));
      setForm(null);
      setFocusedId(saved.id);
      setNotice(original ? 'Geofence saved.' : 'Geofence created.');
    } finally {
      setSaving(false);
    }
  });

  const removeOne = useCatch(async (geofence) => {
    if (!window.confirm(`Delete ${config.item} "${geofence.name}"?`)) return;
    await remove([geofence]);
    if (focusedId === geofence.id) setFocusedId(null);
  });

  const changeVisibility = useCatch((list, visible) => setVisibility(list, visible));

  const showAll = useCatch(async () => {
    if (layerHidden) setLayers({ ...layers, [config.layer]: true });
    if (!readonly && geofences.length && geofences.every((item) => item.attributes?.hide)) {
      await setVisibility(geofences, true);
    }
  });

  const handleImport = useCatch(async (event) => {
    const [file] = event.target.files;
    event.target.value = '';
    if (!file) return;
    const created = await importFile(file);
    fitTo(created);
    setNotice(`Imported ${created.length} ${config.item}${created.length === 1 ? '' : 's'}.`);
  });

  const mapGeofences = geofences.filter((item) => {
    if (form && item.id === form.id) return false;
    if (item.id === focusedId) return true;
    return !layerHidden && !item.attributes?.hide;
  });

  const panelSx = desktop
    ? {
        position: 'absolute',
        top: 12,
        left: 12,
        width: panelWidth,
        maxHeight: 'calc(100% - 24px)',
      }
    : {
        position: 'absolute',
        left: 0,
        right: 0,
        bottom: 0,
        maxHeight: '55%',
        borderRadius: '12px 12px 0 0',
      };

  return (
    <Box sx={{ position: 'relative', height: '100%', overflow: 'hidden' }}>
      <MapView>
        {desktop && <MapPadding start={panelWidth + 24} />}
        <GeofenceLayer
          geofences={mapGeofences}
          selectedId={focusedId}
          onClick={form ? undefined : setFocusedId}
        />
        <MapPositionMarkers positions={positions} showStatus />
        {form && (
          <GeofenceDrawing
            type={form.type}
            area={form.area}
            onChange={(area) => setField('area', area)}
            onStage={setCircleStage}
            color={form.color}
            resetKey={form.resetKey}
          />
        )}
        <MapFit request={fitRequest} />
        {loaded && !geofences.length && <MapDefaultCamera />}
      </MapView>
      <MapScale />
      <MapCurrentLocation />
      <MapGeocoder />
      {form && (
        <Box
          sx={{
            position: 'absolute',
            top: 12,
            left: desktop ? `calc(50% + ${(panelWidth + 24) / 2}px)` : '50%',
            transform: 'translateX(-50%)',
            zIndex: 4,
            display: 'flex',
            alignItems: 'center',
            gap: 1,
            px: 1.5,
            py: 0.75,
            maxWidth: desktop ? 420 : '90%',
            borderRadius: 5,
            backgroundColor: 'rgba(31, 41, 55, 0.88)',
            color: '#fff',
            pointerEvents: 'none',
          }}
        >
          <TouchAppIcon sx={{ fontSize: 18 }} />
          <Typography sx={{ fontSize: '0.8125rem', fontWeight: 500 }}>
            {mapHint(form, circleStage)}
          </Typography>
        </Box>
      )}
      <Paper
        elevation={2}
        sx={{
          ...panelSx,
          zIndex: 5,
          display: 'flex',
          flexDirection: 'column',
          overflow: 'hidden',
          border: '1px solid #dde3e8',
          borderRadius: panelSx.borderRadius || 3,
        }}
      >
        {form && route && (
          <RouteFormPanel
            form={form}
            setField={setField}
            groups={groups}
            lengthLabel={
              form.area ? formatDistance(routeLengthMeters(form.area), distanceUnit, t) : null
            }
            saving={saving}
            onBack={() => setForm(null)}
            onSave={save}
            onRedraw={redraw}
            onAddGroup={() => setNewGroupOpen(true)}
          />
        )}
        {form && !route && (
          <GeofenceFormPanel
            form={form}
            setField={setField}
            devices={devices}
            groups={groups}
            linkedDevices={linkedDevices}
            speedUnitLabel={speedUnitString(speedUnit, t)}
            saving={saving}
            onBack={() => setForm(null)}
            onSave={save}
            onRedraw={redraw}
            onTypeChange={changeType}
            onAddGroup={() => setNewGroupOpen(true)}
          />
        )}
        {!form && (
          <GeofenceListPanel
            geofences={geofences}
            groups={groups}
            readonly={readonly}
            canRemove={canRemove}
            texts={config.texts}
            icon={route ? <RouteIcon sx={{ color: 'primary.main', fontSize: 20 }} /> : undefined}
            secondary={
              route
                ? (item) =>
                    `Route, ${formatDistance(routeLengthMeters(item.area), distanceUnit, t)}`
                : undefined
            }
            itemColor={route ? defaultRouteColor : defaultColor}
            layerHidden={layerHidden}
            selectedId={focusedId}
            onShowAll={showAll}
            onBack={() => navigate('/')}
            onAdd={openNew}
            onEdit={openEdit}
            onDelete={removeOne}
            onVisibility={changeVisibility}
            onFocus={focus}
            onGroups={() => setGroupsOpen(true)}
            onTable={() => navigate(`${config.path}/table`)}
            onImport={() => fileInputRef.current?.click()}
            onExport={() => exportKml(geofences)}
          />
        )}
      </Paper>
      <input
        ref={fileInputRef}
        type="file"
        accept=".kml,.geojson,.json,.gpx"
        hidden
        onChange={handleImport}
      />
      <GeofenceGroupsDialog
        open={groupsOpen}
        groups={groups}
        geofences={geofences}
        readonly={readonly}
        onClose={() => setGroupsOpen(false)}
        onChanged={reloadGroups}
        onUpdate={update}
        type={kind}
        title={config.groupsTitle}
        itemLabel={config.item}
      />
      <NewGroupDialog
        type={kind}
        open={newGroupOpen}
        onClose={() => setNewGroupOpen(false)}
        onCreated={(group) => {
          setNewGroupOpen(false);
          reloadGroups();
          setField('groupId', group.id);
        }}
      />
      <Snackbar
        // A new message restarts the auto-hide timer of the previous one.
        key={notice || 'none'}
        open={!!notice}
        autoHideDuration={3000}
        onClose={() => setNotice(null)}
        message={notice}
        anchorOrigin={{ vertical: 'bottom', horizontal: 'center' }}
      />
    </Box>
  );
};

export default GeofencingPage;
