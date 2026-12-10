import { useMemo, useReducer, useState, useCallback } from 'react';
import {
  Button,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
  IconButton,
  InputAdornment,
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
import EditIcon from '@mui/icons-material/Edit';
import SearchIcon from '@mui/icons-material/Search';
import { useSelector } from 'react-redux';
import FleetPage from './FleetPage';
import { useAsyncTask, useCatch } from '../reactHelper';
import fetchOrThrow from '../common/util/fetchOrThrow';
import { formatTime } from '../common/util/formatter';

const ApiCollectionPage = ({ title, subtitle, endpoint, fields, columns, emptyText }) => {
  const devices = useSelector((state) => state.devices.items);
  const [items, setItems] = useState([]);
  const [editing, setEditing] = useState(null);
  const [form, setForm] = useState({});
  const [keyword, setKeyword] = useState('');
  const [reloadKey, reload] = useReducer((value) => value + 1, 0);

  const deviceOptions = useMemo(
    () => Object.values(devices).sort((a, b) => a.name.localeCompare(b.name)),
    [devices],
  );

  useAsyncTask(
    async ({ signal }) => {
      void reloadKey;
      const response = await fetchOrThrow(endpoint, { signal });
      setItems(await response.json());
    },
    [endpoint, reloadKey],
  );

  const openEditor = (item = null) => {
    const initial = {};
    fields.forEach((field) => {
      let value = item?.[field.name] ?? field.defaultValue ?? '';
      if (field.type === 'date' && value) {
        value = new Date(value).toISOString().slice(0, 10);
      }
      initial[field.name] = value;
    });
    setForm(initial);
    setEditing(item || {});
  };

  const saveItem = useCatch(async () => {
    const missing = fields.find((field) => field.required && !form[field.name]);
    if (missing) {
      window.alert(`${missing.label} is required`);
      return;
    }
    const payload = { ...form };
    fields.forEach((field) => {
      if (field.type === 'date') {
        payload[field.name] = payload[field.name]
          ? new Date(`${payload[field.name]}T00:00:00Z`).toISOString()
          : null;
      } else if (field.type === 'number') {
        payload[field.name] = payload[field.name] === '' ? 0 : Number(payload[field.name]);
      } else if (field.type === 'device') {
        payload[field.name] = payload[field.name] === '' ? 0 : Number(payload[field.name]);
      }
    });
    if (editing.id) {
      payload.id = editing.id;
      await fetchOrThrow(`${endpoint}/${editing.id}`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(payload),
      });
    } else {
      await fetchOrThrow(endpoint, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(payload),
      });
    }
    setEditing(null);
    reload();
  });

  const removeItem = useCatch(async (id) => {
    if (!window.confirm(`Delete this ${title.toLowerCase()} record?`)) return;
    await fetchOrThrow(`${endpoint}/${id}`, { method: 'DELETE' });
    reload();
  });

  const displayValue = useCallback(
    (item, columnName) => {
      const value = item[columnName];
      if (columnName === 'deviceId') {
        return devices[value]?.name || '—';
      }
      if (value === null || value === undefined || value === '') {
        return '—';
      }
      if (columnName.toLowerCase().includes('date') || columnName === 'timestamp') {
        return formatTime(value, 'date') || '—';
      }
      if (columnName === 'amount') {
        return Number(value).toFixed(2);
      }
      return value;
    },
    [devices],
  );

  const filteredItems = useMemo(() => {
    const normalized = keyword.trim().toLowerCase();
    if (!normalized) return items;
    return items.filter((item) =>
      columns.some((column) =>
        String(displayValue(item, column.name)).toLowerCase().includes(normalized),
      ),
    );
  }, [items, keyword, columns, displayValue]);

  return (
    <FleetPage
      title={title}
      subtitle={subtitle}
      actions={
        <Button variant="contained" startIcon={<AddIcon />} onClick={() => openEditor()}>
          Add
        </Button>
      }
    >
      <TextField
        size="small"
        placeholder={`Search ${title.toLowerCase()}`}
        value={keyword}
        onChange={(event) => setKeyword(event.target.value)}
        sx={{ mb: 2, maxWidth: 320 }}
        slotProps={{
          input: {
            startAdornment: (
              <InputAdornment position="start">
                <SearchIcon fontSize="small" />
              </InputAdornment>
            ),
          },
        }}
      />
      <TableContainer>
        <Table size="small">
          <TableHead>
            <TableRow>
              {columns.map((column) => (
                <TableCell key={column.name}>{column.label}</TableCell>
              ))}
              <TableCell align="right">Actions</TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {filteredItems.map((item) => (
              <TableRow key={item.id} hover>
                {columns.map((column) => (
                  <TableCell key={column.name}>{displayValue(item, column.name)}</TableCell>
                ))}
                <TableCell align="right">
                  <IconButton size="small" onClick={() => openEditor(item)}>
                    <EditIcon fontSize="small" />
                  </IconButton>
                  <IconButton size="small" color="error" onClick={() => removeItem(item.id)}>
                    <DeleteIcon fontSize="small" />
                  </IconButton>
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </TableContainer>
      {!filteredItems.length && (
        <Typography color="text.secondary" align="center" sx={{ py: 4 }}>
          {emptyText || 'No records yet. Select Add to create one.'}
        </Typography>
      )}
      <Dialog open={Boolean(editing)} onClose={() => setEditing(null)} fullWidth maxWidth="sm">
        <DialogTitle>{editing?.id ? `Edit ${title}` : `Add ${title}`}</DialogTitle>
        <DialogContent sx={{ display: 'flex', flexDirection: 'column', gap: 2, pt: 2 }}>
          {fields.map((field) =>
            field.type === 'device' ? (
              <TextField
                key={field.name}
                select
                label={field.label}
                value={form[field.name] ?? ''}
                onChange={(event) => setForm({ ...form, [field.name]: event.target.value })}
              >
                <MenuItem value="">None</MenuItem>
                {deviceOptions.map((device) => (
                  <MenuItem key={device.id} value={device.id}>
                    {device.name}
                  </MenuItem>
                ))}
              </TextField>
            ) : field.type === 'select' ? (
              <TextField
                key={field.name}
                select
                label={field.label}
                value={form[field.name] ?? ''}
                onChange={(event) => setForm({ ...form, [field.name]: event.target.value })}
              >
                {field.options.map((option) => (
                  <MenuItem key={option} value={option}>
                    {option}
                  </MenuItem>
                ))}
              </TextField>
            ) : (
              <TextField
                key={field.name}
                label={field.label}
                type={field.type || 'text'}
                value={form[field.name] ?? ''}
                onChange={(event) => setForm({ ...form, [field.name]: event.target.value })}
                multiline={field.type === 'textarea'}
                minRows={field.type === 'textarea' ? 3 : undefined}
                slotProps={field.type === 'date' ? { inputLabel: { shrink: true } } : undefined}
              />
            ),
          )}
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setEditing(null)}>Cancel</Button>
          <Button variant="contained" onClick={saveItem}>
            Save
          </Button>
        </DialogActions>
      </Dialog>
    </FleetPage>
  );
};

export default ApiCollectionPage;
