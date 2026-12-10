import { useEffect, useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { useDispatch, useSelector } from 'react-redux';
import {
  Button,
  Table,
  TableRow,
  TableCell,
  TableHead,
  TableBody,
  IconButton,
  Tooltip,
  TableContainer,
  TextField,
} from '@mui/material';
import { makeStyles } from 'tss-react/mui';
import CheckCircleOutlineIcon from '@mui/icons-material/CheckCircleOutlined';
import HelpOutlineIcon from '@mui/icons-material/HelpOutlined';
import VerticalAlignBottomIcon from '@mui/icons-material/VerticalAlignBottom';
import { useTranslation } from '../common/components/LocalizationProvider';
import FleetPage from '../fleet/FleetPage';
import { sessionActions } from '../store';

const useStyles = makeStyles()((theme) => ({
  columnAction: {
    width: '1%',
    paddingLeft: theme.spacing(1),
  },
}));

const LogsPage = () => {
  const { classes } = useStyles();
  const navigate = useNavigate();
  const dispatch = useDispatch();
  const t = useTranslation();
  const [autoScroll, setAutoScroll] = useState(false);
  const [paused, setPaused] = useState(false);
  const [snapshot, setSnapshot] = useState([]);
  const [keyword, setKeyword] = useState('');
  const bottomRef = useRef(null);

  useEffect(() => {
    dispatch(sessionActions.enableLogs(true));
    return () => dispatch(sessionActions.enableLogs(false));
  }, [dispatch]);

  const liveItems = useSelector((state) => state.session.logs);
  const items = paused ? snapshot : liveItems;
  const filteredItems = items.filter((item) =>
    [item.uniqueId, item.protocol, item.data]
      .filter(Boolean)
      .some((value) => value.toLowerCase().includes(keyword.trim().toLowerCase())),
  );

  useEffect(() => {
    if (autoScroll) {
      bottomRef.current?.scrollIntoView({ block: 'end', inline: 'nearest' });
    }
  }, [autoScroll, items.length]);

  const registerDevice = (uniqueId) => {
    const query = new URLSearchParams({ uniqueId });
    navigate(`/settings/device?${query.toString()}`);
  };

  return (
    <FleetPage
      title="Logs"
      subtitle="Live protocol and device communication logs"
      actions={
        <div style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
          <TextField
            size="small"
            placeholder="Search logs"
            value={keyword}
            onChange={(event) => setKeyword(event.target.value)}
          />
          <Button
            variant={paused ? 'contained' : 'outlined'}
            onClick={() => {
              if (!paused) setSnapshot(liveItems);
              setPaused(!paused);
            }}
          >
            {paused ? 'Resume' : 'Pause'}
          </Button>
          <Button
            variant={autoScroll ? 'contained' : 'outlined'}
            startIcon={<VerticalAlignBottomIcon />}
            onClick={() => setAutoScroll(!autoScroll)}
          >
            {autoScroll ? 'Auto-scroll on' : 'Auto-scroll off'}
          </Button>
        </div>
      }
    >
      <TableContainer>
        <Table>
          <TableHead>
            <TableRow>
              <TableCell className={classes.columnAction} />
              <TableCell>{t('deviceIdentifier')}</TableCell>
              <TableCell>{t('positionProtocol')}</TableCell>
              <TableCell>{t('commandData')}</TableCell>
            </TableRow>
          </TableHead>
          <TableBody>
            {filteredItems.map((item, index) => (
              <TableRow key={index}>
                <TableCell className={classes.columnAction} padding="none">
                  {item.deviceId ? (
                    <IconButton color="success" size="small" disabled>
                      <CheckCircleOutlineIcon fontSize="small" />
                    </IconButton>
                  ) : (
                    <Tooltip title={t('loginRegister')}>
                      <IconButton
                        color="error"
                        size="small"
                        onClick={() => registerDevice(item.uniqueId)}
                      >
                        <HelpOutlineIcon fontSize="small" />
                      </IconButton>
                    </Tooltip>
                  )}
                </TableCell>
                <TableCell>{item.uniqueId}</TableCell>
                <TableCell>{item.protocol}</TableCell>
                <TableCell>{item.data}</TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </TableContainer>
      <div ref={bottomRef} />
    </FleetPage>
  );
};

export default LogsPage;
