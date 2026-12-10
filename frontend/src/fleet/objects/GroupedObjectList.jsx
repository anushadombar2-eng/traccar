import { useMemo, useState } from 'react';
import { useDispatch, useSelector } from 'react-redux';
import { Box, Checkbox, Chip, Collapse, IconButton, Tooltip, Typography } from '@mui/material';
import { makeStyles } from 'tss-react/mui';
import ExpandMoreIcon from '@mui/icons-material/ExpandMore';
import ChevronRightIcon from '@mui/icons-material/ChevronRight';
import PowerSettingsNewIcon from '@mui/icons-material/PowerSettingsNew';
import dayjs from 'dayjs';
import relativeTime from 'dayjs/plugin/relativeTime';
import { devicesActions } from '../../store';
import { speedFromKnots, speedUnitString } from '../../common/util/converter';
import { useAttributePreference } from '../../common/util/preferences';
import { useTranslation } from '../../common/components/LocalizationProvider';

dayjs.extend(relativeTime);

const statusColors = {
  online: '#22c55e',
  offline: '#ef4444',
  unknown: '#9ca3af',
};

const useStyles = makeStyles()((theme) => ({
  root: {
    overflowY: 'auto',
    padding: theme.spacing(1),
    flexGrow: 1,
  },
  group: {
    border: '1px solid #dde3e8',
    borderRadius: 10,
    marginBottom: theme.spacing(1),
    backgroundColor: '#ffffff',
  },
  groupHeader: {
    display: 'flex',
    alignItems: 'center',
    gap: theme.spacing(0.5),
    padding: theme.spacing(0.5, 1),
    cursor: 'pointer',
    borderBottom: '1px solid #eef2f6',
  },
  groupName: {
    fontWeight: 600,
    fontSize: '0.8125rem',
    color: '#30313d',
    flexGrow: 1,
  },
  row: {
    display: 'flex',
    alignItems: 'center',
    gap: theme.spacing(0.5),
    padding: theme.spacing(0.75, 1),
    cursor: 'pointer',
    borderRadius: 8,
    margin: theme.spacing(0.25, 0.5),
    '&:hover': {
      backgroundColor: '#f1f5f9',
    },
  },
  selected: {
    backgroundColor: '#e7eef8',
    '&:hover': {
      backgroundColor: '#e7eef8',
    },
  },
  name: {
    fontSize: '0.8125rem',
    fontWeight: 500,
    color: '#30313d',
    lineHeight: 1.2,
  },
  sub: {
    fontSize: '0.6875rem',
    color: '#8a8d9f',
  },
  speed: {
    fontSize: '0.75rem',
    color: '#4c4e61',
    whiteSpace: 'nowrap',
  },
  dot: {
    width: 8,
    height: 8,
    borderRadius: '50%',
    flexShrink: 0,
  },
  empty: {
    padding: theme.spacing(4, 2),
    textAlign: 'center',
    color: '#8a8d9f',
  },
}));

const GroupedObjectList = ({ devices, hiddenIds, setHiddenIds }) => {
  const { classes, cx } = useStyles();
  const dispatch = useDispatch();
  const t = useTranslation();

  const groups = useSelector((state) => state.groups.items);
  const positions = useSelector((state) => state.session.positions);
  const selectedId = useSelector((state) => state.devices.selectedId);
  const speedUnit = useAttributePreference('speedUnit');

  const [collapsed, setCollapsed] = useState({});

  const grouped = useMemo(() => {
    const result = new Map();
    devices.forEach((device) => {
      const key = device.groupId && groups[device.groupId] ? device.groupId : 0;
      if (!result.has(key)) result.set(key, []);
      result.get(key).push(device);
    });
    return [...result.entries()].sort(([a], [b]) => {
      if (a === 0) return 1;
      if (b === 0) return -1;
      return groups[a].name.localeCompare(groups[b].name);
    });
  }, [devices, groups]);

  const hidden = new Set(hiddenIds);

  const toggleDevice = (id) => {
    const next = new Set(hidden);
    if (next.has(id)) next.delete(id);
    else next.add(id);
    setHiddenIds([...next]);
  };

  const toggleGroup = (items) => {
    const next = new Set(hidden);
    const allVisible = items.every((device) => !next.has(device.id));
    items.forEach((device) => (allVisible ? next.add(device.id) : next.delete(device.id)));
    setHiddenIds([...next]);
  };

  if (!devices.length) {
    return <div className={classes.empty}>No objects found.</div>;
  }

  return (
    <div className={classes.root}>
      {grouped.map(([groupId, items]) => {
        const visibleCount = items.filter((device) => !hidden.has(device.id)).length;
        const isCollapsed = collapsed[groupId];
        return (
          <div key={groupId} className={classes.group}>
            <div
              className={classes.groupHeader}
              onClick={() => setCollapsed({ ...collapsed, [groupId]: !isCollapsed })}
            >
              <IconButton size="small">
                {isCollapsed ? (
                  <ChevronRightIcon fontSize="small" />
                ) : (
                  <ExpandMoreIcon fontSize="small" />
                )}
              </IconButton>
              <Checkbox
                size="small"
                checked={visibleCount === items.length}
                indeterminate={visibleCount > 0 && visibleCount < items.length}
                onClick={(event) => event.stopPropagation()}
                onChange={() => toggleGroup(items)}
              />
              <Typography className={classes.groupName}>
                {groupId ? groups[groupId].name : 'Ungrouped'}
              </Typography>
              <Chip size="small" label={items.length} />
            </div>
            <Collapse in={!isCollapsed}>
              {items.map((device) => {
                const position = positions[device.id];
                const status = device.status || 'unknown';
                const ignition = position?.attributes?.ignition;
                return (
                  <div
                    key={device.id}
                    className={cx(classes.row, selectedId === device.id && classes.selected)}
                    onClick={() => dispatch(devicesActions.selectId(device.id))}
                  >
                    <Checkbox
                      size="small"
                      checked={!hidden.has(device.id)}
                      onClick={(event) => event.stopPropagation()}
                      onChange={() => toggleDevice(device.id)}
                    />
                    <Box sx={{ flexGrow: 1, minWidth: 0 }}>
                      <Typography className={classes.name} noWrap>
                        {device.name}
                      </Typography>
                      <Typography className={classes.sub} noWrap>
                        {status === 'online' || !device.lastUpdate
                          ? t(`deviceStatus${status.charAt(0).toUpperCase()}${status.slice(1)}`)
                          : dayjs(device.lastUpdate).fromNow()}
                      </Typography>
                    </Box>
                    {ignition !== undefined && (
                      <Tooltip title={`Ignition: ${ignition ? 'On' : 'Off'}`}>
                        <PowerSettingsNewIcon
                          sx={{ fontSize: 16, color: ignition ? '#22c55e' : '#9ca3af' }}
                        />
                      </Tooltip>
                    )}
                    <Typography className={classes.speed}>
                      {position
                        ? `${Math.round(speedFromKnots(position.speed || 0, speedUnit))} ${speedUnitString(speedUnit, t)}`
                        : '—'}
                    </Typography>
                    <span
                      className={classes.dot}
                      style={{ backgroundColor: statusColors[status] || statusColors.unknown }}
                    />
                  </div>
                );
              })}
            </Collapse>
          </div>
        );
      })}
    </div>
  );
};

export default GroupedObjectList;
