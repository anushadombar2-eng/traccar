import { useEffect, useMemo, useState } from 'react';
import { useDispatch, useSelector } from 'react-redux';
import { useNavigate } from 'react-router-dom';
import {
  Alert,
  Autocomplete,
  Box,
  Button,
  CircularProgress,
  MenuItem,
  Step,
  StepLabel,
  Stepper,
  TextField,
  Typography,
} from '@mui/material';
import CheckCircleIcon from '@mui/icons-material/CheckCircle';
import FleetPage from './FleetPage';
import { useAsyncTask, useCatch } from '../reactHelper';
import fetchOrThrow from '../common/util/fetchOrThrow';
import deviceCategories from '../common/util/deviceCategories';
import { devicesActions } from '../store';
import { useManager } from '../common/util/permissions';
import { useObjectDialog } from './objects/ObjectDialogContext';

const steps = ['Object details', 'Configure the device', 'Wait for connection'];

const serverHost = window.location.hostname;

const GpsActivationPage = () => {
  const navigate = useNavigate();
  const { openObjectDialog } = useObjectDialog();
  const dispatch = useDispatch();
  const manager = useManager();

  const [step, setStep] = useState(0);
  const [form, setForm] = useState({ name: '', uniqueId: '', phone: '', category: 'car' });
  const [protocols, setProtocols] = useState([]);
  const [protocol, setProtocol] = useState(null);
  const [device, setDevice] = useState(null);

  const liveDevice = useSelector((state) => (device ? state.devices.items[device.id] : null));
  const connected = liveDevice && liveDevice.status === 'online';

  useAsyncTask(async ({ signal }) => {
    const response = await fetchOrThrow('api/protocols', { signal });
    const items = await response.json();
    setProtocols(items.filter((item) => item.transport !== 'DISABLED'));
  }, []);

  // Fall back to polling in case the live socket is not connected.
  useEffect(() => {
    if (step !== 2 || !device || connected) return undefined;
    const interval = setInterval(async () => {
      const response = await fetch(`api/devices?id=${device.id}`);
      if (response.ok) {
        dispatch(devicesActions.update(await response.json()));
      }
    }, 10000);
    return () => clearInterval(interval);
  }, [step, device, connected, dispatch]);

  const createDevice = useCatch(async () => {
    const response = await fetchOrThrow('api/devices', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ ...form, attributes: {} }),
    });
    const created = await response.json();
    dispatch(devicesActions.update([created]));
    setDevice(created);
    setStep(1);
  });

  const transport = protocol?.transport === 'ALL' ? 'TCP or UDP' : protocol?.transport;

  const smsExample = useMemo(() => {
    if (!protocol) return null;
    return `Typical SMS format (varies by model): SERVER,1,${serverHost},${protocol.port},0#`;
  }, [protocol]);

  return (
    <FleetPage title="GPS device activation" subtitle="Add a tracker and connect it to this server">
      <Stepper activeStep={step} sx={{ mb: 3 }}>
        {steps.map((label) => (
          <Step key={label}>
            <StepLabel>{label}</StepLabel>
          </Step>
        ))}
      </Stepper>

      {step === 0 && (
        <Box sx={{ display: 'flex', flexDirection: 'column', gap: 2, maxWidth: 480 }}>
          <TextField
            label="Object name"
            required
            value={form.name}
            onChange={(event) => setForm({ ...form, name: event.target.value })}
          />
          <TextField
            label="IMEI / device identifier"
            required
            helperText="Usually printed on the device label or box"
            value={form.uniqueId}
            onChange={(event) => setForm({ ...form, uniqueId: event.target.value.trim() })}
          />
          <TextField
            label="SIM phone number"
            value={form.phone}
            onChange={(event) => setForm({ ...form, phone: event.target.value })}
          />
          <TextField
            select
            label="Object type"
            value={form.category}
            onChange={(event) => setForm({ ...form, category: event.target.value })}
          >
            {deviceCategories.map((category) => (
              <MenuItem key={category} value={category}>
                {category.charAt(0).toUpperCase() + category.slice(1)}
              </MenuItem>
            ))}
          </TextField>
          <Button
            variant="contained"
            disabled={!form.name || !form.uniqueId}
            onClick={createDevice}
          >
            Create object and continue
          </Button>
        </Box>
      )}

      {step === 1 && (
        <Box sx={{ display: 'flex', flexDirection: 'column', gap: 2, maxWidth: 560 }}>
          <Autocomplete
            options={protocols}
            getOptionLabel={(item) => `${item.protocol} (port ${item.port})`}
            value={protocol}
            onChange={(_, value) => setProtocol(value)}
            renderInput={(params) => (
              <TextField
                {...params}
                label="Device protocol"
                helperText="Pick your tracker's protocol"
              />
            )}
          />
          {protocol && (
            <Alert severity="info">
              <Typography variant="body2" sx={{ fontWeight: 600 }}>
                Point the tracker at this server:
              </Typography>
              <Typography variant="body2">Server: {serverHost}</Typography>
              <Typography variant="body2">Port: {protocol.port}</Typography>
              <Typography variant="body2">Transport: {transport}</Typography>
              <Typography variant="body2" sx={{ mt: 1 }}>
                {smsExample}
              </Typography>
              <Typography variant="caption" color="text.secondary">
                Check the device manual for the exact command. The SIM needs mobile data enabled.
              </Typography>
            </Alert>
          )}
          <Box sx={{ display: 'flex', gap: 1 }}>
            <Button onClick={() => openObjectDialog({ deviceId: device.id })}>Edit object</Button>
            <Button variant="contained" onClick={() => setStep(2)}>
              I configured the device
            </Button>
          </Box>
        </Box>
      )}

      {step === 2 && (
        <Box sx={{ display: 'flex', flexDirection: 'column', gap: 2, maxWidth: 560 }}>
          {connected ? (
            <Alert icon={<CheckCircleIcon />} severity="success">
              {device.name} is online and sending data.
            </Alert>
          ) : (
            <Alert icon={<CircularProgress size={18} />} severity="warning">
              Waiting for the first message from IMEI {device.uniqueId}. This can take a few minutes
              after the device receives its settings.
            </Alert>
          )}
          <Box sx={{ display: 'flex', gap: 1 }}>
            <Button onClick={() => setStep(1)}>Back</Button>
            {manager && <Button onClick={() => navigate('/admin/logs')}>Open device logs</Button>}
            <Button
              variant="contained"
              onClick={() => {
                dispatch(devicesActions.selectId(device.id));
                navigate('/');
              }}
            >
              Show on map
            </Button>
          </Box>
        </Box>
      )}
    </FleetPage>
  );
};

export default GpsActivationPage;
