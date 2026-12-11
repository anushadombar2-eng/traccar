import { useMemo, useRef, useState } from 'react';
import { useSelector } from 'react-redux';
import { useNavigate } from 'react-router-dom';
import {
  Box,
  Button,
  Checkbox,
  IconButton,
  InputAdornment,
  Snackbar,
  Switch,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TableRow,
  TableSortLabel,
  TextField,
  Tooltip,
  Typography,
} from '@mui/material';
import AddIcon from '@mui/icons-material/Add';
import DeleteIcon from '@mui/icons-material/Delete';
import DownloadIcon from '@mui/icons-material/Download';
import EditIcon from '@mui/icons-material/Edit';
import MapIcon from '@mui/icons-material/Map';
import SearchIcon from '@mui/icons-material/Search';
import TuneIcon from '@mui/icons-material/Tune';
import UploadFileIcon from '@mui/icons-material/UploadFile';
import VisibilityOffOutlinedIcon from '@mui/icons-material/VisibilityOffOutlined';
import VisibilityOutlinedIcon from '@mui/icons-material/VisibilityOutlined';
import FleetPage from '../FleetPage';
import { useTranslation } from '../../common/components/LocalizationProvider';
import { useAttributePreference } from '../../common/util/preferences';
import { usePermissionCheck, useRestriction } from '../../common/util/permissions';
import { speedFromKnots, speedUnitString } from '../../common/util/converter';
import { formatDistance } from '../../common/util/formatter';
import { useCatch } from '../../reactHelper';
import useGeofences from './useGeofences';
import {
  defaultColor,
  defaultRouteColor,
  geofenceType,
  routeLengthMeters,
  typeLabels,
  validColor,
} from './geofenceUtil';

const outlinedButtonSx = { minWidth: 44, px: 1.25, borderRadius: 2 };

const kinds = {
  geofence: { path: '/geofences', feature: 'geofences', title: 'Geofencing', item: 'geofence' },
  route: { path: '/routes', feature: 'routes', title: 'Routes', item: 'route' },
};

// Table view of the geofences or the routes ("Routes / List" in GPSWOX).
const GeofencesTablePage = ({ kind = 'geofence' }) => {
  const navigate = useNavigate();
  const t = useTranslation();
  const config = kinds[kind];
  const route = kind === 'route';
  const can = usePermissionCheck();
  const restricted = useRestriction('readonly');
  const readonly = restricted || !can(config.feature, 'e');
  const canRemove = !restricted && can(config.feature, 'r');
  const speedUnit = useAttributePreference('speedUnit', 'kmh');
  const distanceUnit = useAttributePreference('distanceUnit', 'km');
  const devices = useSelector((state) => state.devices.items);
  const { geofences, groups, setVisibility, remove, importFile, exportKml } = useGeofences(kind);
  const fallbackColor = route ? defaultRouteColor : defaultColor;

  const [keyword, setKeyword] = useState('');
  const [sort, setSort] = useState({ key: 'name', direction: 'asc' });
  const [selected, setSelected] = useState(() => new Set());
  const [notice, setNotice] = useState(null);
  const fileInputRef = useRef(null);

  const groupNames = useMemo(
    () => Object.fromEntries(groups.map((group) => [group.id, group.name])),
    [groups],
  );

  const rows = useMemo(() => {
    const search = keyword.trim().toLowerCase();
    const groupName = (item) => groupNames[Number(item.attributes?.groupId)] || '';
    const sortValue = (item) => {
      switch (sort.key) {
        case 'visible':
          return item.attributes?.hide ? 1 : 0;
        case 'type':
          return typeLabels[geofenceType(item.area)];
        case 'length':
          return routeLengthMeters(item.area);
        case 'group':
          return groupName(item).toLowerCase();
        default:
          return item.name.toLowerCase();
      }
    };
    return geofences
      .filter(
        (item) =>
          !search ||
          item.name.toLowerCase().includes(search) ||
          groupName(item).toLowerCase().includes(search),
      )
      .sort((a, b) => {
        const first = sortValue(a);
        const second = sortValue(b);
        let result = 0;
        if (first < second) result = -1;
        else if (first > second) result = 1;
        return sort.direction === 'asc' ? result : -result;
      });
  }, [geofences, groupNames, keyword, sort]);

  const selectedRows = rows.filter((item) => selected.has(item.id));
  const allSelected = rows.length > 0 && selectedRows.length === rows.length;

  const objectsLabel = (item) => {
    const attributes = item.attributes || {};
    if (attributes.allDevices) return 'All objects';
    if (attributes.deviceId) {
      return devices[attributes.deviceId]?.name || `Object #${attributes.deviceId}`;
    }
    return 'Linked objects';
  };

  const toggleSort = (key) =>
    setSort((previous) => ({
      key,
      direction: previous.key === key && previous.direction === 'asc' ? 'desc' : 'asc',
    }));

  const toggleSelected = (id) => {
    const next = new Set(selected);
    if (next.has(id)) next.delete(id);
    else next.add(id);
    setSelected(next);
  };

  const changeVisibility = useCatch((list, visible) => setVisibility(list, visible));

  const removeRows = useCatch(async (list) => {
    const question =
      list.length === 1
        ? `Delete ${config.item} "${list[0].name}"?`
        : `Delete ${list.length} selected ${config.item}s?`;
    if (!window.confirm(question)) return;
    await remove(list);
    setSelected(new Set());
  });

  const handleImport = useCatch(async (event) => {
    const [file] = event.target.files;
    event.target.value = '';
    if (!file) return;
    const created = await importFile(file);
    setNotice(`Imported ${created.length} ${config.item}${created.length === 1 ? '' : 's'}.`);
  });

  const sortable = (key, label) => (
    <TableSortLabel
      active={sort.key === key}
      direction={sort.key === key ? sort.direction : 'asc'}
      onClick={() => toggleSort(key)}
    >
      {label}
    </TableSortLabel>
  );

  const actions = (
    <Box sx={{ display: 'flex', alignItems: 'center', gap: 1, flexWrap: 'wrap' }}>
      <TextField
        size="small"
        placeholder="Search"
        value={keyword}
        onChange={(event) => setKeyword(event.target.value)}
        sx={{
          width: 260,
          '& .MuiOutlinedInput-root': { borderRadius: 5, backgroundColor: '#f1f4f8' },
          '& .MuiOutlinedInput-notchedOutline': { border: 'none' },
        }}
        slotProps={{
          input: {
            startAdornment: (
              <InputAdornment position="start">
                <SearchIcon sx={{ fontSize: 18 }} />
              </InputAdornment>
            ),
          },
        }}
      />
      {!readonly && (
        <Tooltip title={`Add ${config.item}`}>
          <Button
            variant="contained"
            onClick={() => navigate(`${config.path}?new=1`)}
            sx={outlinedButtonSx}
            aria-label={`Add ${config.item}`}
          >
            <AddIcon />
          </Button>
        </Tooltip>
      )}
      {!readonly && (
        <Tooltip title="Import KML, GeoJSON or GPX">
          <Button
            variant="outlined"
            onClick={() => fileInputRef.current?.click()}
            sx={outlinedButtonSx}
            aria-label="Import"
          >
            <UploadFileIcon />
          </Button>
        </Tooltip>
      )}
      <Tooltip title="Export KML">
        <span>
          <Button
            variant="outlined"
            onClick={() => exportKml(selectedRows.length ? selectedRows : rows)}
            disabled={!rows.length}
            sx={outlinedButtonSx}
            aria-label="Export"
          >
            <DownloadIcon />
          </Button>
        </span>
      </Tooltip>
      <Tooltip title="Map view">
        <Button
          variant="outlined"
          onClick={() => navigate(config.path)}
          sx={outlinedButtonSx}
          aria-label="Map view"
        >
          <MapIcon />
        </Button>
      </Tooltip>
    </Box>
  );

  return (
    <FleetPage title={config.title} subtitle="List" actions={actions}>
      {selectedRows.length > 0 && (!readonly || canRemove) && (
        <Box
          sx={{
            display: 'flex',
            alignItems: 'center',
            gap: 1,
            mb: 1.5,
            px: 1.5,
            py: 1,
            borderRadius: 2,
            backgroundColor: '#f1f6fd',
            flexWrap: 'wrap',
          }}
        >
          <Typography sx={{ fontSize: '0.875rem', fontWeight: 600, flexGrow: 1 }}>
            {selectedRows.length} selected
          </Typography>
          {!readonly && (
            <>
              <Button
                size="small"
                startIcon={<VisibilityOutlinedIcon />}
                onClick={() => changeVisibility(selectedRows, true)}
                sx={{ textTransform: 'none' }}
              >
                Show
              </Button>
              <Button
                size="small"
                startIcon={<VisibilityOffOutlinedIcon />}
                onClick={() => changeVisibility(selectedRows, false)}
                sx={{ textTransform: 'none' }}
              >
                Hide
              </Button>
            </>
          )}
          {canRemove && (
            <Button
              size="small"
              color="error"
              startIcon={<DeleteIcon />}
              onClick={() => removeRows(selectedRows)}
              sx={{ textTransform: 'none' }}
            >
              Delete
            </Button>
          )}
        </Box>
      )}
      <TableContainer>
        <Table size="small">
          <TableHead>
            <TableRow>
              <TableCell padding="checkbox">
                <Checkbox
                  size="small"
                  checked={allSelected}
                  indeterminate={selectedRows.length > 0 && !allSelected}
                  onChange={() =>
                    setSelected(allSelected ? new Set() : new Set(rows.map((item) => item.id)))
                  }
                  disabled={!rows.length}
                />
              </TableCell>
              <TableCell>{sortable('visible', 'Visible')}</TableCell>
              <TableCell>{sortable('name', 'Name')}</TableCell>
              {!route && <TableCell>{sortable('type', 'Type')}</TableCell>}
              <TableCell>{sortable('group', 'Group')}</TableCell>
              <TableCell>Color</TableCell>
              {route ? (
                <TableCell>{sortable('length', 'Length')}</TableCell>
              ) : (
                <>
                  <TableCell>{`Speed limit (${speedUnitString(speedUnit, t)})`}</TableCell>
                  <TableCell>Objects</TableCell>
                </>
              )}
              <TableCell align="right">Actions</TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {rows.map((item) => {
              const color = validColor(item.attributes?.color)
                ? item.attributes.color
                : fallbackColor;
              const speedLimit = Number(item.attributes?.speedLimit);
              return (
                <TableRow key={item.id} hover selected={selected.has(item.id)}>
                  <TableCell padding="checkbox">
                    <Checkbox
                      size="small"
                      checked={selected.has(item.id)}
                      onChange={() => toggleSelected(item.id)}
                    />
                  </TableCell>
                  <TableCell>
                    <Switch
                      size="small"
                      checked={!item.attributes?.hide}
                      disabled={readonly}
                      onChange={(event) => changeVisibility([item], event.target.checked)}
                    />
                  </TableCell>
                  <TableCell sx={{ fontWeight: 500 }}>{item.name}</TableCell>
                  {!route && <TableCell>{typeLabels[geofenceType(item.area)]}</TableCell>}
                  <TableCell>{groupNames[Number(item.attributes?.groupId)] || '—'}</TableCell>
                  <TableCell>
                    <Box sx={{ display: 'flex', alignItems: 'center', gap: 1 }}>
                      <Box
                        sx={{
                          width: 14,
                          height: 14,
                          borderRadius: 0.5,
                          border: '1px solid rgba(0, 0, 0, 0.12)',
                          backgroundColor: color,
                        }}
                      />
                      <Typography sx={{ fontSize: '0.8125rem' }}>{color.toUpperCase()}</Typography>
                    </Box>
                  </TableCell>
                  {route ? (
                    <TableCell>
                      {formatDistance(routeLengthMeters(item.area), distanceUnit, t)}
                    </TableCell>
                  ) : (
                    <>
                      <TableCell>
                        {speedLimit > 0 ? Math.round(speedFromKnots(speedLimit, speedUnit)) : '—'}
                      </TableCell>
                      <TableCell>{objectsLabel(item)}</TableCell>
                    </>
                  )}
                  <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                    <Tooltip title="Show on map">
                      <IconButton
                        size="small"
                        onClick={() => navigate(`${config.path}?focus=${item.id}`)}
                      >
                        <MapIcon fontSize="small" />
                      </IconButton>
                    </Tooltip>
                    {!readonly && (
                      <>
                        <Tooltip title="Edit">
                          <IconButton
                            size="small"
                            onClick={() => navigate(`${config.path}?edit=${item.id}`)}
                          >
                            <EditIcon fontSize="small" />
                          </IconButton>
                        </Tooltip>
                        <Tooltip title="Advanced settings">
                          <IconButton
                            size="small"
                            onClick={() => navigate(`/settings/geofence/${item.id}`)}
                          >
                            <TuneIcon fontSize="small" />
                          </IconButton>
                        </Tooltip>
                      </>
                    )}
                    {canRemove && (
                      <Tooltip title="Delete">
                        <IconButton size="small" color="error" onClick={() => removeRows([item])}>
                          <DeleteIcon fontSize="small" />
                        </IconButton>
                      </Tooltip>
                    )}
                  </TableCell>
                </TableRow>
              );
            })}
          </TableBody>
        </Table>
      </TableContainer>
      {!rows.length && (
        <Box sx={{ textAlign: 'center', py: 5, color: 'text.secondary' }}>
          <SearchIcon sx={{ fontSize: 40, opacity: 0.4 }} />
          <Typography sx={{ fontSize: '0.875rem' }}>No data found.</Typography>
        </Box>
      )}
      <input
        ref={fileInputRef}
        type="file"
        accept=".kml,.geojson,.json,.gpx"
        hidden
        onChange={handleImport}
      />
      <Snackbar
        // A new message restarts the auto-hide timer of the previous one.
        key={notice || 'none'}
        open={!!notice}
        autoHideDuration={3000}
        onClose={() => setNotice(null)}
        message={notice}
      />
    </FleetPage>
  );
};

export default GeofencesTablePage;
