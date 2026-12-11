import { useState } from 'react';
import { useDispatch, useSelector } from 'react-redux';
import {
  Alert,
  Box,
  Button,
  CircularProgress,
  IconButton,
  Tooltip,
  Typography,
} from '@mui/material';
import CheckCircleIcon from '@mui/icons-material/CheckCircle';
import ContentCopyIcon from '@mui/icons-material/ContentCopy';
import SmsIcon from '@mui/icons-material/Sms';
import { useCatch } from '../../../reactHelper';
import fetchOrThrow from '../../../common/util/fetchOrThrow';
import { messagesActions } from '../../../store';
import { formatTime } from '../../../common/util/formatter';
import { buildActivationCommands, manufacturers } from './activation';

const Row = ({ label, value }) => (
  <Box sx={{ display: 'flex', gap: 2, py: 0.5, borderBottom: '1px solid #eef1f5' }}>
    <Typography sx={{ width: 140, flexShrink: 0, fontSize: '0.8125rem', color: 'text.secondary' }}>
      {label}
    </Typography>
    <Typography sx={{ fontSize: '0.875rem', fontWeight: 600, wordBreak: 'break-all' }}>
      {value || '—'}
    </Typography>
  </Box>
);

// Shown after saving with "GPS device activation": where to point the tracker and how.
const ActivationView = ({ device, activation, protocols }) => {
  const dispatch = useDispatch();
  const textEnabled = useSelector((state) => state.session.server.textEnabled);
  const liveDevice = useSelector((state) => state.devices.items[device.id]) || device;
  const [sending, setSending] = useState(false);

  const manufacturer = manufacturers.find((option) => option.id === activation.manufacturer);
  const protocolName = manufacturer?.protocol || activation.protocol;
  const protocol = protocols.find((option) => option.protocol === protocolName);
  const host = window.location.hostname;

  const commands = buildActivationCommands(manufacturer, {
    host,
    port: protocol?.port,
    apn: activation.apn,
    apnUser: activation.apnUser,
    apnPassword: activation.apnPassword,
  });

  const copy = (text) => {
    navigator.clipboard?.writeText(text);
    dispatch(messagesActions.push({ message: 'Copied', severity: 'success' }));
  };

  const sendSms = useCatch(async () => {
    setSending(true);
    try {
      for (const command of commands) {
        // Commands must arrive in order, so they are sent one at a time.
        await fetchOrThrow('api/commands/send', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({
            deviceId: device.id,
            type: 'custom',
            textChannel: true,
            attributes: { data: command },
          }),
        });
      }
      dispatch(messagesActions.push({ message: 'SMS commands sent', severity: 'success' }));
    } finally {
      setSending(false);
    }
  });

  const online = liveDevice.status === 'online';

  return (
    <Box sx={{ display: 'flex', flexDirection: 'column', gap: 2 }}>
      <Alert severity="success">
        {device.name} is saved. Configure the tracker to send data to this server.
      </Alert>
      <Box>
        <Row label="Server" value={host} />
        <Row
          label="Port"
          value={
            protocol
              ? String(protocol.port)
              : protocolName
                ? `Protocol ${protocolName} is not enabled`
                : 'Choose the manufacturer to see the port'
          }
        />
        <Row
          label="Protocol"
          value={protocol ? `${protocol.protocol} (${protocol.transport})` : ''}
        />
        <Row label="IMEI" value={device.uniqueId} />
        <Row label="APN" value={activation.apn} />
        {activation.apnUser && <Row label="APN username" value={activation.apnUser} />}
      </Box>
      {commands.length > 0 ? (
        <Box>
          <Typography sx={{ fontSize: '0.875rem', fontWeight: 700, mb: 1 }}>
            SMS commands for {manufacturer.label}
          </Typography>
          {commands.map((command) => (
            <Box
              key={command}
              sx={{
                display: 'flex',
                alignItems: 'center',
                gap: 1,
                mb: 1,
                px: 1.5,
                py: 0.75,
                borderRadius: 2,
                backgroundColor: '#f1f4f8',
                fontFamily: 'monospace',
                fontSize: '0.8125rem',
                whiteSpace: 'pre-wrap',
                wordBreak: 'break-all',
              }}
            >
              <Box sx={{ flexGrow: 1 }}>{command}</Box>
              <Tooltip title="Copy">
                <IconButton size="small" onClick={() => copy(command)}>
                  <ContentCopyIcon sx={{ fontSize: 16 }} />
                </IconButton>
              </Tooltip>
            </Box>
          ))}
          <Typography sx={{ fontSize: '0.8125rem', color: 'text.secondary' }}>
            Send these messages to the SIM number of the tracker, one at a time. Passwords such as
            123456 or 0000 are factory defaults; use yours if you changed them. Check the device
            manual if the tracker does not reply.
          </Typography>
          {textEnabled && device.phone && (
            <Button
              sx={{ mt: 1 }}
              variant="outlined"
              startIcon={sending ? <CircularProgress size={16} /> : <SmsIcon />}
              disabled={sending}
              onClick={sendSms}
            >
              Send SMS to {device.phone}
            </Button>
          )}
        </Box>
      ) : (
        <Typography sx={{ fontSize: '0.8125rem', color: 'text.secondary' }}>
          Set the server, port and APN above in the tracker with the manufacturer&apos;s
          configuration tool or the SMS commands from its manual.
        </Typography>
      )}
      {online ? (
        <Alert icon={<CheckCircleIcon />} severity="success">
          Connected. Last update {formatTime(liveDevice.lastUpdate, 'seconds')}.
        </Alert>
      ) : (
        <Alert icon={<CircularProgress size={18} />} severity="info">
          Waiting for the first message from IMEI {device.uniqueId}. This window updates when the
          tracker connects.
        </Alert>
      )}
    </Box>
  );
};

export default ActivationView;
