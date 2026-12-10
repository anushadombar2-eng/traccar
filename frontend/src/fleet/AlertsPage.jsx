import { Button, Chip, Table, TableBody, TableCell, TableHead, TableRow } from '@mui/material';
import WarningAmberIcon from '@mui/icons-material/WarningAmber';
import { useNavigate } from 'react-router-dom';
import { useSelector } from 'react-redux';
import FleetPage from './FleetPage';
import { useTranslation } from '../common/components/LocalizationProvider';
import { formatNotificationTitle, formatTime } from '../common/util/formatter';
import { useRestriction } from '../common/util/permissions';

const AlertsPage = () => {
  const navigate = useNavigate();
  const t = useTranslation();
  const events = useSelector((state) => state.events.items);
  const devices = useSelector((state) => state.devices.items);
  const disableReports = useRestriction('disableReports');

  return (
    <FleetPage
      title="Alerts"
      subtitle="Live events and alarms received from your objects"
      actions={
        !disableReports && (
          <Button variant="outlined" onClick={() => navigate('/reports/events')}>
            Alert history
          </Button>
        )
      }
    >
      <Table size="small">
        <TableHead>
          <TableRow>
            <TableCell>Object</TableCell>
            <TableCell>Alert</TableCell>
            <TableCell>Time</TableCell>
            <TableCell>Position</TableCell>
          </TableRow>
        </TableHead>
        <TableBody>
          {events.map((event) => (
            <TableRow key={`${event.id}-${event.eventTime}`} hover>
              <TableCell>{devices[event.deviceId]?.name || event.deviceId}</TableCell>
              <TableCell>
                <Chip
                  size="small"
                  color="warning"
                  icon={<WarningAmberIcon />}
                  label={formatNotificationTitle(t, {
                    type: event.type,
                    attributes: { alarms: event.attributes?.alarm },
                  })}
                />
              </TableCell>
              <TableCell>{formatTime(event.eventTime, 'seconds')}</TableCell>
              <TableCell>{event.positionId ? 'Available' : '—'}</TableCell>
            </TableRow>
          ))}
        </TableBody>
      </Table>
      {!events.length && <TypographyEmpty text="No live alerts in this session." />}
    </FleetPage>
  );
};

const TypographyEmpty = ({ text }) => (
  <div style={{ padding: 32, textAlign: 'center', color: '#6b7280' }}>{text}</div>
);

export default AlertsPage;
