import { useMemo, useState } from 'react';
import { Box, Button, List, ListItem, MenuItem, Paper, TextField, Typography } from '@mui/material';
import SendIcon from '@mui/icons-material/Send';
import { useSelector } from 'react-redux';
import FleetPage from './FleetPage';
import usePersistedState from '../common/util/usePersistedState';
import { useCatch } from '../reactHelper';
import fetchOrThrow from '../common/util/fetchOrThrow';

const ChatPage = () => {
  const devices = useSelector((state) => state.devices.items);
  const deviceList = useMemo(
    () => Object.values(devices).sort((a, b) => a.name.localeCompare(b.name)),
    [devices],
  );
  const [deviceId, setDeviceId] = useState('');
  const [message, setMessage] = useState('');
  const [messages, setMessages] = usePersistedState('fleetDispatchMessages', []);

  const sendMessage = useCatch(async () => {
    if (!deviceId || !message.trim()) return;
    await fetchOrThrow('api/commands/send', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        deviceId: Number(deviceId),
        type: 'custom',
        attributes: { data: message.trim() },
      }),
    });
    setMessages([
      ...messages,
      {
        id: `${Date.now()}-${Math.random().toString(16).slice(2)}`,
        deviceId,
        text: message.trim(),
        time: new Date().toISOString(),
      },
    ]);
    setMessage('');
  });

  const visibleMessages = messages.filter((item) => String(item.deviceId) === String(deviceId));

  return (
    <FleetPage title="Chat" subtitle="Send protocol-supported text commands to a device">
      <Box display="flex" flexDirection="column" gap={2}>
        <TextField
          select
          label="Object"
          value={deviceId}
          onChange={(event) => setDeviceId(event.target.value)}
        >
          {deviceList.map((device) => (
            <MenuItem key={device.id} value={device.id}>
              {device.name}
            </MenuItem>
          ))}
        </TextField>
        <Paper variant="outlined" sx={{ minHeight: 240, maxHeight: 360, overflowY: 'auto', p: 2 }}>
          <List dense>
            {visibleMessages.map((item) => (
              <ListItem key={item.id} disableGutters>
                <Paper sx={{ p: 1.5, ml: 'auto', maxWidth: '75%', backgroundColor: '#e7eef8' }}>
                  <Typography variant="body2">{item.text}</Typography>
                  <Typography variant="caption" color="text.secondary">
                    {new Date(item.time).toLocaleString()}
                  </Typography>
                </Paper>
              </ListItem>
            ))}
          </List>
          {!visibleMessages.length && (
            <Typography color="text.secondary" align="center" py={6}>
              Select an object and send a message. Delivery depends on device protocol support.
            </Typography>
          )}
        </Paper>
        <Box display="flex" gap={1}>
          <TextField
            fullWidth
            placeholder="Type a message"
            value={message}
            onChange={(event) => setMessage(event.target.value)}
            onKeyDown={(event) => {
              if (event.key === 'Enter' && !event.shiftKey) {
                event.preventDefault();
                sendMessage();
              }
            }}
          />
          <Button
            variant="contained"
            startIcon={<SendIcon />}
            disabled={!deviceId || !message.trim()}
            onClick={sendMessage}
          >
            Send
          </Button>
        </Box>
      </Box>
    </FleetPage>
  );
};

export default ChatPage;
