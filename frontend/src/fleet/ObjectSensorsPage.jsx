import { useMemo, useReducer, useState } from 'react';
import { useSelector } from 'react-redux';
import { useParams } from 'react-router-dom';
import {
  Alert,
  Autocomplete,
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
  Typography,
} from '@mui/material';
import AddIcon from '@mui/icons-material/Add';
import DeleteIcon from '@mui/icons-material/Delete';
import FleetPage from './FleetPage';
import { useAsyncTask, useCatch } from '../reactHelper';
import fetchOrThrow from '../common/util/fetchOrThrow';
import { useAdministrator } from '../common/util/permissions';

// GPSWox-style sensor presets, translated into Traccar computed attributes.
const presets = {
  fuel: { label: 'Fuel level', attribute: 'fuel', type: 'number', unit: '%' },
  fuelLiters: { label: 'Fuel tank (liters)', attribute: 'fuelLiters', type: 'number', unit: 'L' },
  temperature: { label: 'Temperature', attribute: 'temp1', type: 'number', unit: '°C' },
  battery: { label: 'Battery voltage', attribute: 'battery', type: 'number', unit: 'V' },
  ignition: { label: 'Ignition (digital input)', attribute: 'ignition', type: 'boolean' },
  door: { label: 'Door (digital input)', attribute: 'door', type: 'boolean' },
  custom: { label: 'Custom number', attribute: '', type: 'number', unit: '' },
};

const emptyForm = {
  preset: 'fuel',
  name: 'Fuel level',
  attribute: 'fuel',
  source: '',
  multiplier: '1',
  offset: '0',
  unit: '%',
  expression: '',
};

// JEXL identifiers must be plain names; anything else is rejected before it reaches the server.
const validIdentifier = (value) => /^[A-Za-z_][A-Za-z0-9_]*$/.test(value);

const buildExpression = (form, type) => {
  if (form.expression) return form.expression;
  if (!validIdentifier(form.source)) return '';
  if (type === 'boolean') return `${form.source} ? true : false`;
  const multiplier = Number(form.multiplier) || 1;
  const offset = Number(form.offset) || 0;
  let expression = form.source;
  if (multiplier !== 1) expression = `${expression} * ${multiplier}`;
  if (offset) expression = `${expression} + ${offset}`;
  return expression;
};

const ObjectSensorsPage = () => {
  const { id } = useParams();
  const admin = useAdministrator();
  const device = useSelector((state) => state.devices.items[id]);
  const position = useSelector((state) => state.session.positions[id]);

  const [items, setItems] = useState([]);
  const [reloadKey, reload] = useReducer((value) => value + 1, 0);
  const [open, setOpen] = useState(false);
  const [form, setForm] = useState(emptyForm);
  const [testResult, setTestResult] = useState(null);

  useAsyncTask(
    async ({ signal }) => {
      void reloadKey;
      const response = await fetchOrThrow(`api/attributes/computed?deviceId=${id}`, { signal });
      setItems(await response.json());
    },
    [id, reloadKey],
  );

  const sourceOptions = useMemo(
    () => (position ? Object.keys(position.attributes).sort() : []),
    [position],
  );

  const preset = presets[form.preset];
  const expression = buildExpression(form, preset.type);
  const attributeValid = validIdentifier(form.attribute);

  const payload = () => ({
    description: preset.unit ? `${form.name} (${form.unit})` : form.name,
    attribute: form.attribute,
    expression,
    type: preset.type,
  });

  const test = useCatch(async () => {
    setTestResult(null);
    const response = await fetchOrThrow(`api/attributes/computed/test?deviceId=${id}`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload()),
    });
    setTestResult(response.status === 204 ? 'No value' : await response.text());
  });

  const save = useCatch(async () => {
    const response = await fetchOrThrow('api/attributes/computed', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload()),
    });
    const created = await response.json();
    await fetchOrThrow('api/permissions', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ deviceId: Number(id), attributeId: created.id }),
    });
    setOpen(false);
    setForm(emptyForm);
    setTestResult(null);
    reload();
  });

  const remove = useCatch(async (item) => {
    if (!window.confirm(`Delete sensor "${item.description}"?`)) return;
    await fetchOrThrow(`api/attributes/computed/${item.id}`, { method: 'DELETE' });
    reload();
  });

  const selectPreset = (key) => {
    const next = presets[key];
    setForm({
      ...form,
      preset: key,
      name: key === 'custom' ? '' : next.label,
      attribute: next.attribute,
      unit: next.unit || '',
    });
    setTestResult(null);
  };

  const currentValue = (attribute) => {
    const value = position?.attributes?.[attribute];
    if (value === undefined || value === null) return '—';
    if (typeof value === 'number') return Number(value.toFixed(2));
    return String(value);
  };

  return (
    <FleetPage
      title={`Sensors${device ? `: ${device.name}` : ''}`}
      subtitle="Turn raw tracker parameters into readable sensor values"
      actions={
        admin && (
          <Button variant="contained" startIcon={<AddIcon />} onClick={() => setOpen(true)}>
            Add sensor
          </Button>
        )
      }
    >
      {!admin && (
        <Alert severity="info" sx={{ mb: 2 }}>
          Only administrators can add or change sensors.
        </Alert>
      )}
      <TableContainer>
        <Table size="small">
          <TableHead>
            <TableRow>
              <TableCell>Name</TableCell>
              <TableCell>Key</TableCell>
              <TableCell>Formula</TableCell>
              <TableCell>Current value</TableCell>
              <TableCell align="right">Actions</TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {items.map((item) => (
              <TableRow key={item.id} hover>
                <TableCell>{item.description}</TableCell>
                <TableCell>{item.attribute}</TableCell>
                <TableCell sx={{ fontFamily: 'monospace' }}>{item.expression}</TableCell>
                <TableCell>{currentValue(item.attribute)}</TableCell>
                <TableCell align="right">
                  <IconButton
                    size="small"
                    color="error"
                    disabled={!admin}
                    onClick={() => remove(item)}
                  >
                    <DeleteIcon fontSize="small" />
                  </IconButton>
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </TableContainer>
      {!items.length && (
        <Typography color="text.secondary" align="center" sx={{ py: 4 }}>
          No sensors configured for this object.
        </Typography>
      )}

      {position && (
        <Box sx={{ mt: 3 }}>
          <Typography variant="subtitle2" sx={{ mb: 1 }}>
            Raw parameters from the last message
          </Typography>
          <Typography variant="body2" sx={{ fontFamily: 'monospace', color: '#4c4e61' }}>
            {Object.entries(position.attributes)
              .map(([key, value]) => `${key}=${value}`)
              .join('  ')}
          </Typography>
        </Box>
      )}

      <Dialog open={open} onClose={() => setOpen(false)} fullWidth maxWidth="sm">
        <DialogTitle>Add sensor</DialogTitle>
        <DialogContent sx={{ display: 'flex', flexDirection: 'column', gap: 2, pt: 2 }}>
          <TextField
            select
            label="Sensor type"
            value={form.preset}
            onChange={(event) => selectPreset(event.target.value)}
            sx={{ mt: 1 }}
          >
            {Object.entries(presets).map(([key, value]) => (
              <MenuItem key={key} value={key}>
                {value.label}
              </MenuItem>
            ))}
          </TextField>
          <TextField
            label="Name"
            value={form.name}
            onChange={(event) => setForm({ ...form, name: event.target.value })}
          />
          <TextField
            label="Result key"
            value={form.attribute}
            error={Boolean(form.attribute) && !attributeValid}
            helperText="Name the value is stored under, e.g. fuel or temp1"
            onChange={(event) => setForm({ ...form, attribute: event.target.value.trim() })}
          />
          <Autocomplete
            freeSolo
            options={sourceOptions}
            value={form.source}
            onInputChange={(_, value) => setForm({ ...form, source: value.trim() })}
            renderInput={(params) => (
              <TextField
                {...params}
                label="Source parameter"
                helperText="Raw tracker parameter, e.g. adc1, io9, in1"
              />
            )}
          />
          {preset.type === 'number' && (
            <Box sx={{ display: 'flex', gap: 1 }}>
              <TextField
                label="Multiplier"
                type="number"
                value={form.multiplier}
                onChange={(event) => setForm({ ...form, multiplier: event.target.value })}
              />
              <TextField
                label="Offset"
                type="number"
                value={form.offset}
                onChange={(event) => setForm({ ...form, offset: event.target.value })}
              />
              <TextField
                label="Unit"
                value={form.unit}
                onChange={(event) => setForm({ ...form, unit: event.target.value })}
              />
            </Box>
          )}
          <TextField
            label="Advanced formula (optional)"
            helperText="Overrides the fields above. Uses Traccar computed-attribute syntax."
            value={form.expression}
            onChange={(event) => setForm({ ...form, expression: event.target.value })}
          />
          <Typography variant="body2" sx={{ fontFamily: 'monospace' }}>
            Formula: {expression || '—'}
          </Typography>
          {testResult !== null && <Alert severity="info">Test result: {testResult}</Alert>}
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setOpen(false)}>Cancel</Button>
          <Button disabled={!expression || !position} onClick={test}>
            Test
          </Button>
          <Button
            variant="contained"
            disabled={!form.name || !attributeValid || !expression}
            onClick={save}
          >
            Save
          </Button>
        </DialogActions>
      </Dialog>
    </FleetPage>
  );
};

export default ObjectSensorsPage;
