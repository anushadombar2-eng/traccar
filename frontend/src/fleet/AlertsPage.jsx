import { useReducer, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { useSelector } from 'react-redux';
import {
  Box,
  Button,
  Chip,
  IconButton,
  MenuItem,
  Switch,
  Tab,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TableRow,
  Tabs,
  TextField,
  Tooltip,
  Typography,
} from '@mui/material';
import AddIcon from '@mui/icons-material/Add';
import EditIcon from '@mui/icons-material/Edit';
import DeleteIcon from '@mui/icons-material/Delete';
import WarningAmberIcon from '@mui/icons-material/WarningAmber';
import dayjs from 'dayjs';
import FleetPage from './FleetPage';
import { useTranslation } from '../common/components/LocalizationProvider';
import { formatNotificationTitle, formatTime } from '../common/util/formatter';
import { prefixString } from '../common/util/stringUtils';
import { useRestriction } from '../common/util/permissions';
import { useAsyncTask, useCatch } from '../reactHelper';
import fetchOrThrow from '../common/util/fetchOrThrow';

const Empty = ({ text }) => (
  <Typography color="text.secondary" align="center" sx={{ py: 4 }}>
    {text}
  </Typography>
);

const RulesTab = () => {
  const navigate = useNavigate();
  const t = useTranslation();
  const readonly = useRestriction('readonly');
  const [items, setItems] = useState([]);
  const [reloadKey, reload] = useReducer((value) => value + 1, 0);

  useAsyncTask(
    async ({ signal }) => {
      void reloadKey;
      const response = await fetchOrThrow('api/notifications', { signal });
      setItems(await response.json());
    },
    [reloadKey],
  );

  const toggle = useCatch(async (item) => {
    const disabled = !item.attributes?.disabled;
    const updated = { ...item, attributes: { ...item.attributes, disabled } };
    await fetchOrThrow(`api/notifications/${item.id}`, {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(updated),
    });
    reload();
  });

  const remove = useCatch(async (item) => {
    if (!window.confirm('Delete this alert?')) return;
    await fetchOrThrow(`api/notifications/${item.id}`, { method: 'DELETE' });
    reload();
  });

  const formatList = (prefix, value) =>
    value
      ? value
          .split(/[, ]+/)
          .filter(Boolean)
          .map((it) => t(prefixString(prefix, it)))
          .join(', ')
      : '—';

  return (
    <>
      {!readonly && (
        <Box sx={{ display: 'flex', justifyContent: 'flex-end', mb: 2 }}>
          <Button
            variant="contained"
            startIcon={<AddIcon />}
            onClick={() => navigate('/settings/notification')}
          >
            Add alert
          </Button>
        </Box>
      )}
      <TableContainer>
        <Table size="small">
          <TableHead>
            <TableRow>
              <TableCell>Active</TableCell>
              <TableCell>Name</TableCell>
              <TableCell>Type</TableCell>
              <TableCell>All objects</TableCell>
              <TableCell>Channels</TableCell>
              <TableCell align="right">Actions</TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {items.map((item) => (
              <TableRow key={item.id} hover>
                <TableCell>
                  <Switch
                    size="small"
                    checked={!item.attributes?.disabled}
                    disabled={readonly}
                    onChange={() => toggle(item)}
                  />
                </TableCell>
                <TableCell>{item.description || t(prefixString('event', item.type))}</TableCell>
                <TableCell>{t(prefixString('event', item.type))}</TableCell>
                <TableCell>{item.always ? 'Yes' : 'Selected'}</TableCell>
                <TableCell>{formatList('notificator', item.notificators)}</TableCell>
                <TableCell align="right" sx={{ whiteSpace: 'nowrap' }}>
                  <Tooltip title="Edit">
                    <span>
                      <IconButton
                        size="small"
                        disabled={readonly}
                        onClick={() => navigate(`/settings/notification/${item.id}`)}
                      >
                        <EditIcon fontSize="small" />
                      </IconButton>
                    </span>
                  </Tooltip>
                  <Tooltip title="Delete">
                    <span>
                      <IconButton
                        size="small"
                        color="error"
                        disabled={readonly}
                        onClick={() => remove(item)}
                      >
                        <DeleteIcon fontSize="small" />
                      </IconButton>
                    </span>
                  </Tooltip>
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </TableContainer>
      {!items.length && <Empty text="No alerts configured. Select Add alert to create one." />}
    </>
  );
};

const EventsTab = () => {
  const t = useTranslation();
  const devices = useSelector((state) => state.devices.items);
  const liveEvents = useSelector((state) => state.events.items);
  const [period, setPeriod] = useState('live');
  const [items, setItems] = useState([]);
  // Join IDs so live device updates don't trigger a refetch.
  const deviceIds = Object.keys(devices).join(',');

  useAsyncTask(
    async ({ signal }) => {
      if (period === 'live') return;
      if (!deviceIds) {
        setItems([]);
        return;
      }
      const hours = { day: 24, week: 168 }[period];
      const query = new URLSearchParams({
        from: dayjs().subtract(hours, 'hour').toISOString(),
        to: dayjs().toISOString(),
      });
      deviceIds.split(',').forEach((id) => query.append('deviceId', id));
      const response = await fetchOrThrow(`api/reports/events?${query.toString()}`, {
        headers: { Accept: 'application/json' },
        signal,
      });
      const data = await response.json();
      setItems(data.reverse());
    },
    [period, deviceIds],
  );

  const rows = period === 'live' ? liveEvents : items;

  return (
    <>
      <Box sx={{ display: 'flex', justifyContent: 'flex-end', mb: 2 }}>
        <TextField
          select
          size="small"
          label="Period"
          value={period}
          onChange={(event) => setPeriod(event.target.value)}
          sx={{ width: 200 }}
        >
          <MenuItem value="live">Live (this session)</MenuItem>
          <MenuItem value="day">Last 24 hours</MenuItem>
          <MenuItem value="week">Last 7 days</MenuItem>
        </TextField>
      </Box>
      <TableContainer>
        <Table size="small">
          <TableHead>
            <TableRow>
              <TableCell>Object</TableCell>
              <TableCell>Event</TableCell>
              <TableCell>Time</TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {rows.map((event) => (
              <TableRow key={`${event.id}-${event.eventTime}`} hover>
                <TableCell>{devices[event.deviceId]?.name || event.deviceId}</TableCell>
                <TableCell>
                  <Chip
                    size="small"
                    color="warning"
                    variant="outlined"
                    icon={<WarningAmberIcon />}
                    label={formatNotificationTitle(t, {
                      type: event.type,
                      attributes: { alarms: event.attributes?.alarm },
                    })}
                  />
                </TableCell>
                <TableCell>{formatTime(event.eventTime, 'seconds')}</TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </TableContainer>
      {!rows.length && <Empty text="No events in this period." />}
    </>
  );
};

const AlertsPage = () => {
  const [tab, setTab] = useState('rules');
  return (
    <FleetPage title="Alerts" subtitle="Alert rules and triggered events">
      <Tabs value={tab} onChange={(_, value) => setTab(value)} sx={{ mb: 2 }}>
        <Tab value="rules" label="Alert rules" />
        <Tab value="events" label="Events" />
      </Tabs>
      {tab === 'rules' ? <RulesTab /> : <EventsTab />}
    </FleetPage>
  );
};

export default AlertsPage;
