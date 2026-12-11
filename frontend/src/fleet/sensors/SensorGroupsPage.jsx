import { useReducer, useState } from 'react';
import {
  Alert,
  Box,
  Button,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
  IconButton,
  MenuItem,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TableRow,
  TextField,
  Tooltip,
  Typography,
} from '@mui/material';
import AddIcon from '@mui/icons-material/Add';
import DeleteIcon from '@mui/icons-material/Delete';
import EditIcon from '@mui/icons-material/Edit';
import FleetPage from '../FleetPage';
import { useAsyncTask, useCatch } from '../../reactHelper';
import fetchOrThrow from '../../common/util/fetchOrThrow';
import { useAdministrator } from '../../common/util/permissions';
import { groupSensors, sensorPresets, sensorTypes, validIdentifier } from './sensorTemplates';

// Sensor attributes are stored in a VARCHAR(4000) column.
const MAX_ATTRIBUTES = 3900;

let nextKey = 1;

const emptySensor = () => ({
  key: nextKey++,
  name: '',
  attribute: '',
  type: 'number',
  expression: '',
  unit: '',
});

const cellInput = { size: 'small', fullWidth: true, variant: 'outlined' };

const SensorGroupDialog = ({ group, onClose, onSaved }) => {
  const [name, setName] = useState(group?.name || '');
  const [sensors, setSensors] = useState(() =>
    groupSensors(group).map((sensor) => ({ ...emptySensor(), ...sensor, key: nextKey++ })),
  );
  const [error, setError] = useState(null);

  const setSensor = (index, key, value) =>
    setSensors((previous) =>
      previous.map((sensor, current) => (current === index ? { ...sensor, [key]: value } : sensor)),
    );

  const addPreset = (presetName) => {
    const preset = sensorPresets.find((item) => item.name === presetName);
    setSensors((previous) => [
      ...previous,
      { ...emptySensor(), ...(preset || {}), key: nextKey++ },
    ]);
  };

  const save = useCatch(async () => {
    const cleaned = sensors.map((sensor) => {
      const result = {
        name: sensor.name.trim(),
        attribute: sensor.attribute.trim(),
        type: sensor.type,
        expression: sensor.expression.trim(),
      };
      if (sensor.unit?.trim()) {
        result.unit = sensor.unit.trim();
      }
      return result;
    });
    if (!name.trim()) {
      setError('Enter the group name.');
      return;
    }
    const invalid = cleaned.findIndex(
      (sensor) => !sensor.name || !validIdentifier(sensor.attribute) || !sensor.expression,
    );
    if (invalid >= 0) {
      setError(
        `Sensor ${invalid + 1}: enter a name, a result key such as fuel or temp1, and a formula.`,
      );
      return;
    }
    const attributes = { ...(group?.attributes || {}), sensors: cleaned };
    if (JSON.stringify(attributes).length > MAX_ATTRIBUTES) {
      setError('The group has too many sensors, split it into two groups.');
      return;
    }
    const body = { ...(group || {}), name: name.trim(), type: 'sensor', attributes };
    await fetchOrThrow(group ? `api/itemgroups/${group.id}` : 'api/itemgroups', {
      method: group ? 'PUT' : 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
    });
    onSaved();
  });

  return (
    <Dialog open onClose={onClose} fullWidth maxWidth="lg">
      <DialogTitle>{group ? 'Edit sensor group' : 'Add sensor group'}</DialogTitle>
      <DialogContent sx={{ display: 'flex', flexDirection: 'column', gap: 2 }}>
        <TextField
          label="Name"
          value={name}
          onChange={(event) => setName(event.target.value)}
          sx={{ mt: 1, maxWidth: 420 }}
          size="small"
        />
        <TableContainer sx={{ border: '1px solid #dde3e8', borderRadius: 2 }}>
          <Table size="small">
            <TableHead>
              <TableRow>
                <TableCell sx={{ width: '20%' }}>Name</TableCell>
                <TableCell sx={{ width: '14%' }}>Result key</TableCell>
                <TableCell sx={{ width: '12%' }}>Type</TableCell>
                <TableCell>Formula</TableCell>
                <TableCell sx={{ width: '9%' }}>Unit</TableCell>
                <TableCell sx={{ width: 48 }} />
              </TableRow>
            </TableHead>
            <TableBody>
              {sensors.map((sensor, index) => (
                <TableRow key={sensor.key}>
                  <TableCell>
                    <TextField
                      {...cellInput}
                      value={sensor.name}
                      onChange={(event) => setSensor(index, 'name', event.target.value)}
                      placeholder="Fuel level"
                    />
                  </TableCell>
                  <TableCell>
                    <TextField
                      {...cellInput}
                      value={sensor.attribute}
                      error={!!sensor.attribute && !validIdentifier(sensor.attribute)}
                      onChange={(event) => setSensor(index, 'attribute', event.target.value.trim())}
                      placeholder="fuel"
                    />
                  </TableCell>
                  <TableCell>
                    <TextField
                      {...cellInput}
                      select
                      value={sensor.type}
                      onChange={(event) => setSensor(index, 'type', event.target.value)}
                    >
                      {sensorTypes.map((type) => (
                        <MenuItem key={type.value} value={type.value}>
                          {type.label}
                        </MenuItem>
                      ))}
                    </TextField>
                  </TableCell>
                  <TableCell>
                    <TextField
                      {...cellInput}
                      value={sensor.expression}
                      onChange={(event) => setSensor(index, 'expression', event.target.value)}
                      placeholder="adc1 ?? null"
                      slotProps={{ htmlInput: { style: { fontFamily: 'monospace' } } }}
                    />
                  </TableCell>
                  <TableCell>
                    <TextField
                      {...cellInput}
                      value={sensor.unit || ''}
                      onChange={(event) => setSensor(index, 'unit', event.target.value)}
                      placeholder="%"
                    />
                  </TableCell>
                  <TableCell padding="none">
                    <Tooltip title="Remove sensor">
                      <IconButton
                        size="small"
                        color="error"
                        onClick={() =>
                          setSensors((previous) =>
                            previous.filter((_, current) => current !== index),
                          )
                        }
                      >
                        <DeleteIcon fontSize="small" />
                      </IconButton>
                    </Tooltip>
                  </TableCell>
                </TableRow>
              ))}
              {!sensors.length && (
                <TableRow>
                  <TableCell colSpan={6}>
                    <Typography color="text.secondary" sx={{ fontSize: '0.875rem', py: 1 }}>
                      No sensors yet. Add one from the list below.
                    </Typography>
                  </TableCell>
                </TableRow>
              )}
            </TableBody>
          </Table>
        </TableContainer>
        <Box sx={{ display: 'flex', gap: 1, alignItems: 'center', flexWrap: 'wrap' }}>
          <TextField
            select
            size="small"
            label="Add sensor"
            value=""
            onChange={(event) => addPreset(event.target.value)}
            sx={{ minWidth: 240 }}
          >
            <MenuItem value="custom">Custom sensor</MenuItem>
            {sensorPresets.map((preset) => (
              <MenuItem key={preset.name} value={preset.name}>
                {preset.name}
              </MenuItem>
            ))}
          </TextField>
          <Typography sx={{ fontSize: '0.8125rem', color: 'text.secondary' }}>
            Formulas use tracker parameters, for example <code>adc1 * 2</code> or{' '}
            <code>io9 ?? null</code>. Write <code>?? null</code> after a parameter that some
            messages do not have.
          </Typography>
        </Box>
        {error && <Alert severity="error">{error}</Alert>}
      </DialogContent>
      <DialogActions>
        <Button onClick={onClose}>Cancel</Button>
        <Button variant="contained" onClick={save}>
          Save
        </Button>
      </DialogActions>
    </Dialog>
  );
};

const SensorGroupsPage = () => {
  const admin = useAdministrator();
  const [items, setItems] = useState([]);
  const [reloadKey, reload] = useReducer((value) => value + 1, 0);
  // undefined: closed, null: new group, object: edit group
  const [editing, setEditing] = useState(undefined);

  useAsyncTask(
    async ({ signal }) => {
      void reloadKey;
      const response = await fetchOrThrow('api/itemgroups?all=true', { signal });
      const groups = await response.json();
      setItems(
        groups
          .filter((group) => group.type === 'sensor')
          .sort((a, b) => a.name.localeCompare(b.name, undefined, { sensitivity: 'base' })),
      );
    },
    [reloadKey],
  );

  const remove = useCatch(async (group) => {
    if (
      !window.confirm(`Delete sensor group "${group.name}"? Sensors already added to objects stay.`)
    ) {
      return;
    }
    await fetchOrThrow(`api/itemgroups/${group.id}`, { method: 'DELETE' });
    reload();
  });

  if (!admin) {
    return (
      <FleetPage title="Sensor groups">
        <Alert severity="info">Only administrators manage sensor groups.</Alert>
      </FleetPage>
    );
  }

  return (
    <FleetPage
      title="Sensor groups"
      subtitle="Sets of sensors that are added to an object in one step, in the Sensors tab of the object"
      actions={
        <Button variant="contained" startIcon={<AddIcon />} onClick={() => setEditing(null)}>
          Add group
        </Button>
      }
    >
      <TableContainer>
        <Table size="small">
          <TableHead>
            <TableRow>
              <TableCell>Name</TableCell>
              <TableCell>Sensors</TableCell>
              <TableCell align="right">Actions</TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {items.map((group) => {
              const sensors = groupSensors(group);
              return (
                <TableRow key={group.id} hover>
                  <TableCell sx={{ fontWeight: 500 }}>{group.name}</TableCell>
                  <TableCell sx={{ color: sensors.length ? 'text.primary' : 'text.secondary' }}>
                    {sensors.length
                      ? sensors.map((sensor) => sensor.name).join(', ')
                      : 'No sensors'}
                  </TableCell>
                  <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                    <Tooltip title="Edit">
                      <IconButton size="small" onClick={() => setEditing(group)}>
                        <EditIcon fontSize="small" />
                      </IconButton>
                    </Tooltip>
                    <Tooltip title="Delete">
                      <IconButton size="small" color="error" onClick={() => remove(group)}>
                        <DeleteIcon fontSize="small" />
                      </IconButton>
                    </Tooltip>
                  </TableCell>
                </TableRow>
              );
            })}
          </TableBody>
        </Table>
      </TableContainer>
      {!items.length && (
        <Typography color="text.secondary" align="center" sx={{ py: 4 }}>
          No sensor groups yet.
        </Typography>
      )}
      {editing !== undefined && (
        <SensorGroupDialog
          group={editing}
          onClose={() => setEditing(undefined)}
          onSaved={() => {
            setEditing(undefined);
            reload();
          }}
        />
      )}
    </FleetPage>
  );
};

export default SensorGroupsPage;
