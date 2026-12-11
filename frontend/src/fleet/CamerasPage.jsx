import { Button, Table, TableBody, TableCell, TableHead, TableRow } from '@mui/material';
import VideocamIcon from '@mui/icons-material/Videocam';
import { useNavigate } from 'react-router-dom';
import { useSelector } from 'react-redux';
import FleetPage from './FleetPage';

const CamerasPage = () => {
  const navigate = useNavigate();
  const devices = useSelector((state) => state.devices.items);
  const positions = useSelector((state) => state.session.positions);
  const items = Object.values(devices);

  return (
    <FleetPage title="Cameras" subtitle="Live video for compatible JT808 camera devices">
      <Table size="small">
        <TableHead>
          <TableRow>
            <TableCell>Object</TableCell>
            <TableCell>Protocol</TableCell>
            <TableCell>Status</TableCell>
            <TableCell align="right">Live video</TableCell>
          </TableRow>
        </TableHead>
        <TableBody>
          {items.map((device) => {
            const position = positions[device.id];
            // Dash cam model is set in the object dialog (Cameras tab).
            const supported = position?.protocol === 'jt808' || !!device.attributes?.dashcamModel;
            return (
              <TableRow key={device.id} hover>
                <TableCell>{device.name}</TableCell>
                <TableCell>{position?.protocol || '—'}</TableCell>
                <TableCell>{device.status}</TableCell>
                <TableCell align="right">
                  <Button
                    size="small"
                    variant="outlined"
                    startIcon={<VideocamIcon />}
                    disabled={!supported}
                    onClick={() => navigate(`/stream?deviceId=${device.id}`)}
                  >
                    Open
                  </Button>
                </TableCell>
              </TableRow>
            );
          })}
        </TableBody>
      </Table>
      {!items.length && <div style={{ padding: 32, textAlign: 'center' }}>No camera objects.</div>}
    </FleetPage>
  );
};

export default CamerasPage;
