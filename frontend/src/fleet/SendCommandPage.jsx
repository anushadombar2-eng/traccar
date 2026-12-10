import { Button, Chip, Table, TableBody, TableCell, TableHead, TableRow } from '@mui/material';
import SendIcon from '@mui/icons-material/Send';
import { useNavigate } from 'react-router-dom';
import { useSelector } from 'react-redux';
import FleetPage from './FleetPage';
import { useRestriction } from '../common/util/permissions';

const SendCommandPage = () => {
  const navigate = useNavigate();
  const devices = useSelector((state) => state.devices.items);
  const readonly = useRestriction('readonly');

  return (
    <FleetPage title="Send command" subtitle="Choose an object to send or queue a command">
      <Table size="small">
        <TableHead>
          <TableRow>
            <TableCell>Object</TableCell>
            <TableCell>Identifier</TableCell>
            <TableCell>Status</TableCell>
            <TableCell align="right">Command</TableCell>
          </TableRow>
        </TableHead>
        <TableBody>
          {Object.values(devices).map((device) => (
            <TableRow key={device.id} hover>
              <TableCell>{device.name}</TableCell>
              <TableCell>{device.uniqueId}</TableCell>
              <TableCell>
                <Chip size="small" label={device.status} />
              </TableCell>
              <TableCell align="right">
                <Button
                  size="small"
                  variant="outlined"
                  startIcon={<SendIcon />}
                  disabled={readonly || device.disabled}
                  onClick={() => navigate(`/settings/device/${device.id}/command`)}
                >
                  Select
                </Button>
              </TableCell>
            </TableRow>
          ))}
        </TableBody>
      </Table>
    </FleetPage>
  );
};

export default SendCommandPage;
