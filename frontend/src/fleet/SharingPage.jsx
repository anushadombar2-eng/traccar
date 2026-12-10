import {
  Button,
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableRow,
  Typography,
} from '@mui/material';
import ShareIcon from '@mui/icons-material/Share';
import { useNavigate } from 'react-router-dom';
import { useSelector } from 'react-redux';
import FleetPage from './FleetPage';

const SharingPage = () => {
  const navigate = useNavigate();
  const devices = useSelector((state) => state.devices.items);
  const groups = useSelector((state) => state.groups.items);

  return (
    <FleetPage title="Sharing" subtitle="Create secure temporary links for objects and groups">
      <Typography variant="subtitle1" gutterBottom sx={{ fontWeight: 700 }}>
        Objects
      </Typography>
      <Table size="small">
        <TableHead>
          <TableRow>
            <TableCell>Object</TableCell>
            <TableCell>Identifier</TableCell>
            <TableCell align="right">Share</TableCell>
          </TableRow>
        </TableHead>
        <TableBody>
          {Object.values(devices).map((device) => (
            <TableRow key={device.id} hover>
              <TableCell>{device.name}</TableCell>
              <TableCell>{device.uniqueId}</TableCell>
              <TableCell align="right">
                <Button
                  size="small"
                  startIcon={<ShareIcon />}
                  onClick={() => navigate(`/settings/device/${device.id}/share`)}
                >
                  Create link
                </Button>
              </TableCell>
            </TableRow>
          ))}
        </TableBody>
      </Table>
      <Typography variant="subtitle1" gutterBottom sx={{ fontWeight: 700, mt: 3 }}>
        Groups
      </Typography>
      <Table size="small">
        <TableHead>
          <TableRow>
            <TableCell>Group</TableCell>
            <TableCell align="right">Share</TableCell>
          </TableRow>
        </TableHead>
        <TableBody>
          {Object.values(groups).map((group) => (
            <TableRow key={group.id} hover>
              <TableCell>{group.name}</TableCell>
              <TableCell align="right">
                <Button
                  size="small"
                  startIcon={<ShareIcon />}
                  onClick={() => navigate(`/settings/group/${group.id}/share`)}
                >
                  Create link
                </Button>
              </TableCell>
            </TableRow>
          ))}
        </TableBody>
      </Table>
    </FleetPage>
  );
};

export default SharingPage;
