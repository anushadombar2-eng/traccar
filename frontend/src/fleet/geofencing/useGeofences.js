import { useMemo, useReducer, useState } from 'react';
import { useDispatch, useSelector } from 'react-redux';
import { geofencesActions } from '../../store';
import { useAsyncTask } from '../../reactHelper';
import fetchOrThrow from '../../common/util/fetchOrThrow';
import { defaultColor, downloadText, geofencesToKml, parseGeofenceFile } from './geofenceUtil';

const jsonHeaders = { 'Content-Type': 'application/json' };

const readFile = (file) =>
  new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(reader.result);
    reader.onerror = () => reject(reader.error);
    reader.readAsText(file);
  });

// Geofences of the current user, their groups and the list actions shared by the map and table views.
const useGeofences = () => {
  const dispatch = useDispatch();
  const items = useSelector((state) => state.geofences.items);
  const [loaded, setLoaded] = useState(false);
  const [groups, setGroups] = useState([]);
  const [groupsKey, reloadGroups] = useReducer((value) => value + 1, 0);

  const geofences = useMemo(
    () => Object.values(items).sort((a, b) => a.name.localeCompare(b.name)),
    [items],
  );

  useAsyncTask(
    async ({ signal }) => {
      const response = await fetchOrThrow('api/geofences', { signal });
      dispatch(geofencesActions.refresh(await response.json()));
      setLoaded(true);
    },
    [dispatch],
  );

  useAsyncTask(
    async ({ signal }) => {
      void groupsKey;
      const response = await fetchOrThrow('api/itemgroups', { signal });
      const list = await response.json();
      setGroups(
        list
          .filter((group) => group.type === 'geofence')
          .sort((a, b) => a.name.localeCompare(b.name)),
      );
    },
    [groupsKey],
  );

  const update = async (geofence) => {
    const response = await fetchOrThrow(`api/geofences/${geofence.id}`, {
      method: 'PUT',
      headers: jsonHeaders,
      body: JSON.stringify(geofence),
    });
    const saved = await response.json();
    dispatch(geofencesActions.update([saved]));
    return saved;
  };

  const setVisibility = async (list, visible) => {
    const changed = list.filter((item) => !item.attributes?.hide !== visible);
    for (const item of changed) {
      const attributes = { ...item.attributes };
      if (visible) delete attributes.hide;
      else attributes.hide = true;
      await update({ ...item, attributes });
    }
  };

  const remove = async (list) => {
    const removed = new Set();
    try {
      for (const item of list) {
        await fetchOrThrow(`api/geofences/${item.id}`, { method: 'DELETE' });
        removed.add(item.id);
      }
    } finally {
      if (removed.size) {
        dispatch(geofencesActions.refresh(geofences.filter((item) => !removed.has(item.id))));
      }
    }
  };

  // Creates geofences from a KML, GeoJSON or GPX file. They apply to all objects, as new ones do.
  const importFile = async (file) => {
    const parsed = parseGeofenceFile(file.name, await readFile(file));
    if (!parsed.length) {
      throw new Error('No polygons, circles or routes found in the file.');
    }
    const created = [];
    try {
      for (const item of parsed) {
        const response = await fetchOrThrow('api/geofences', {
          method: 'POST',
          headers: jsonHeaders,
          body: JSON.stringify({
            name: item.name,
            area: item.area,
            attributes: { color: item.color || defaultColor, allDevices: true },
          }),
        });
        created.push(await response.json());
      }
    } finally {
      if (created.length) dispatch(geofencesActions.update(created));
    }
    return created;
  };

  const exportKml = (list) => {
    downloadText('geofences.kml', geofencesToKml(list), 'application/vnd.google-earth.kml+xml');
  };

  return {
    geofences,
    loaded,
    groups,
    reloadGroups,
    update,
    setVisibility,
    remove,
    importFile,
    exportKml,
  };
};

export default useGeofences;
