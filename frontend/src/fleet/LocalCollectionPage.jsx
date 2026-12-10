import { useMemo, useState } from 'react';
import {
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
  TableHead,
  TableRow,
  TextField,
  Typography,
} from '@mui/material';
import AddIcon from '@mui/icons-material/Add';
import DeleteIcon from '@mui/icons-material/Delete';
import EditIcon from '@mui/icons-material/Edit';
import { useSelector } from 'react-redux';
import usePersistedState from '../common/util/usePersistedState';
import FleetPage from './FleetPage';

const LocalCollectionPage = ({ title, subtitle, storageKey, fields, columns }) => {
  const devices = useSelector((state) => state.devices.items);
  const [items, setItems] = usePersistedState(storageKey, []);
  const [editing, setEditing] = useState(null);
  const [form, setForm] = useState({});

  const deviceOptions = useMemo(
    () => Object.values(devices).sort((a, b) => a.name.localeCompare(b.name)),
    [devices],
  );

  const openEditor = (item = null) => {
    const initial = {};
    fields.forEach((field) => {
      initial[field.name] = item?.[field.name] ?? field.defaultValue ?? '';
    });
    setForm(initial);
    setEditing(item || {});
  };

  const saveItem = () => {
    if (editing.id) {
      setItems(items.map((item) => (item.id === editing.id ? { ...item, ...form } : item)));
    } else {
      setItems([...items, { ...form, id: `${Date.now()}-${Math.random().toString(16).slice(2)}` }]);
    }
    setEditing(null);
  };

  const removeItem = (id) => {
    setItems(items.filter((item) => item.id !== id));
  };

  const displayValue = (item, column) => {
    if (column === 'deviceId') {
      return devices[item[column]]?.name || '—';
    }
    return item[column] || '—';
  };

  return (
    <FleetPage
      title={title}
      subtitle={subtitle || 'Saved on this browser'}
      actions={
        <Button variant="contained" startIcon={<AddIcon />} onClick={() => openEditor()}>
          Add
        </Button>
      }
    >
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
          {items.map((item) => (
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
      {!items.length && (
        <Typography color="text.secondary" align="center" py={4}>
          No records yet. Select Add to create one.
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

export default LocalCollectionPage;
