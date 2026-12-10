import { useEffect, useMemo, useReducer, useState } from 'react';
import { Box, Button, List, ListItem, MenuItem, Paper, TextField, Typography } from '@mui/material';
import RefreshIcon from '@mui/icons-material/Refresh';
import SendIcon from '@mui/icons-material/Send';
import { useSelector } from 'react-redux';
import FleetPage from './FleetPage';
import { useAsyncTask, useCatch } from '../reactHelper';
import dayjs from 'dayjs';
import fetchOrThrow from '../common/util/fetchOrThrow';

const incomingTypes = ['commandResult', 'textMessage'];

const eventText = (event) => event.attributes?.result || event.attributes?.message || '';

const ChatPage = () => {
  const devices = useSelector((state) => state.devices.items);
  const deviceList = useMemo(
    () => Object.values(devices).sort((a, b) => a.name.localeCompare(b.name)),
    [devices],
  );
  const [deviceId, setDeviceId] = useState('');
  const [message, setMessage] = useState('');
  const [messages, setMessages] = useState([]);
  const [incoming, setIncoming] = useState([]);
  const liveEvents = useSelector((state) => state.events.items);
  const [reloadKey, reload] = useReducer((value) => value + 1, 0);

  useAsyncTask(
    async ({ signal }) => {
      void reloadKey;
      const response = await fetchOrThrow('api/chat', { signal });
      setMessages(await response.json());
    },
    [reloadKey],
  );

  // Device replies to commands and incoming SMS are stored as events; show them as received messages.
  useAsyncTask(
    async ({ signal }) => {
      void reloadKey;
      if (!deviceId) {
        setIncoming([]);
        return;
      }
      const query = new URLSearchParams({
        deviceId,
        from: dayjs().subtract(7, 'day').toISOString(),
        to: dayjs().toISOString(),
      });
      incomingTypes.forEach((type) => query.append('type', type));
      const response = await fetchOrThrow(`api/reports/events?${query.toString()}`, {
        headers: { Accept: 'application/json' },
        signal,
      });
      setIncoming(await response.json());
    },
    [deviceId, reloadKey],
  );

  useEffect(() => {
    const interval = setInterval(reload, 15000);
    return () => clearInterval(interval);
  }, []);

  const sendMessage = useCatch(async () => {
    if (!deviceId || !message.trim()) return;
    const text = message.trim();
    await fetchOrThrow('api/commands/send', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        deviceId: Number(deviceId),
        type: 'custom',
        attributes: { data: text },
      }),
    });
    await fetchOrThrow('api/chat', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        deviceId: Number(deviceId),
        message: text,
        direction: 'outgoing',
        timestamp: new Date().toISOString(),
      }),
    });
    setMessage('');
    reload();
  });

  const received = [...incoming, ...liveEvents]
    .filter(
      (event) => String(event.deviceId) === String(deviceId) && incomingTypes.includes(event.type),
    )
    .filter((event, index, all) => all.findIndex((other) => other.id === event.id) === index)
    .map((event) => ({
      id: `event-${event.id}`,
      message: eventText(event),
      direction: 'incoming',
      timestamp: event.eventTime,
    }))
    .filter((item) => item.message);

  const visibleMessages = [
    ...messages.filter((item) => String(item.deviceId) === String(deviceId)),
    ...received,
  ].sort((a, b) => new Date(a.timestamp) - new Date(b.timestamp));

  return (
    <FleetPage
      title="Chat"
      subtitle="Messages to devices, with device replies and incoming texts"
      actions={
        <Button variant="outlined" startIcon={<RefreshIcon />} onClick={reload}>
          Refresh
        </Button>
      }
    >
      <Box sx={{ display: 'flex', flexDirection: 'column', gap: 2 }}>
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
                <Paper
                  sx={{
                    p: 1.5,
                    ml: item.direction === 'incoming' ? 0 : 'auto',
                    maxWidth: '75%',
                    backgroundColor: item.direction === 'incoming' ? '#f1f5f9' : '#e7eef8',
                  }}
                >
                  <Typography variant="body2">{item.message}</Typography>
                  <Typography variant="caption" color="text.secondary">
                    {new Date(item.timestamp).toLocaleString()}
                  </Typography>
                </Paper>
              </ListItem>
            ))}
          </List>
          {!visibleMessages.length && (
            <Typography color="text.secondary" align="center" sx={{ py: 6 }}>
              Select an object and send a message. Delivery depends on device protocol support.
            </Typography>
          )}
        </Paper>
        <Box sx={{ display: 'flex', gap: 1 }}>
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
