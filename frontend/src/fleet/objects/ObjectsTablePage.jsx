import { useMemo, useState } from 'react';
import { useDispatch, useSelector } from 'react-redux';
import { useNavigate } from 'react-router-dom';
import {
  InputAdornment,
  Table,
  TableBody,
  TableCell,
  TableContainer,
  TableHead,
  TablePagination,
  TableRow,
  TableSortLabel,
  TextField,
  Typography,
} from '@mui/material';
import SearchIcon from '@mui/icons-material/Search';
import FleetPage from '../FleetPage';
import { useAsyncTask } from '../../reactHelper';
import fetchOrThrow from '../../common/util/fetchOrThrow';
import { usePermissionCheck } from '../../common/util/permissions';
import { devicesActions } from '../../store';
import { objectColumns, parseObjectsList, sensorColumn } from './objectColumns';

const compare = (a, b) => {
  if (typeof a === 'number' && typeof b === 'number') {
    return a - b;
  }
  return String(a ?? '').localeCompare(String(b ?? ''), undefined, {
    numeric: true,
    sensitivity: 'base',
  });
};

// Objects as a table, with the columns, sort and page size set in the client dialog.
const ObjectsTablePage = () => {
  const navigate = useNavigate();
  const dispatch = useDispatch();
  const can = usePermissionCheck();

  const devices = useSelector((state) => state.devices.items);
  const positions = useSelector((state) => state.session.positions);
  const groups = useSelector((state) => state.groups.items);
  const settingsValue = useSelector((state) => state.session.user.attributes?.objectsList);
  const settings = useMemo(() => parseObjectsList(settingsValue), [settingsValue]);

  const [sensors, setSensors] = useState([]);
  const [keyword, setKeyword] = useState('');
  const [sort, setSort] = useState({ key: settings.sort, direction: settings.direction });
  const [page, setPage] = useState(0);
  const [rowsPerPage, setRowsPerPage] = useState(settings.rows);

  useAsyncTask(async ({ signal }) => {
    const response = await fetchOrThrow('api/attributes/computed', { signal });
    setSensors(await response.json());
  }, []);

  const columns = useMemo(() => {
    const seen = new Set();
    const available = [
      ...objectColumns,
      ...sensors
        .filter(
          (sensor) => sensor.attribute && !seen.has(sensor.attribute) && seen.add(sensor.attribute),
        )
        .map(sensorColumn),
    ];
    return settings.columns
      .map((key) => available.find((column) => column.key === key))
      .filter((column) => column && (!column.field || can(column.field)));
  }, [sensors, settings.columns, can]);

  const rows = useMemo(() => {
    const search = keyword.trim().toLowerCase();
    const sortColumn =
      columns.find((column) => column.key === sort.key) ||
      objectColumns.find((column) => column.key === sort.key) ||
      objectColumns[2];
    return Object.values(devices)
      .filter(
        (device) =>
          !search ||
          device.name.toLowerCase().includes(search) ||
          device.uniqueId.toLowerCase().includes(search),
      )
      .map((device) => ({ device, position: positions[device.id] }))
      .sort((a, b) => {
        const result = compare(
          sortColumn.value(a.device, a.position, groups),
          sortColumn.value(b.device, b.position, groups),
        );
        return sort.direction === 'desc' ? -result : result;
      });
  }, [devices, positions, groups, keyword, sort, columns]);

  const toggleSort = (key) =>
    setSort((previous) => ({
      key,
      direction: previous.key === key && previous.direction === 'asc' ? 'desc' : 'asc',
    }));

  const visibleRows = rows.slice(page * rowsPerPage, page * rowsPerPage + rowsPerPage);

  return (
    <FleetPage
      title="Objects list"
      subtitle="Click an object to show it on the map"
      actions={
        <TextField
          size="small"
          placeholder="Search"
          value={keyword}
          onChange={(event) => {
            setKeyword(event.target.value);
            setPage(0);
          }}
          slotProps={{
            input: {
              startAdornment: (
                <InputAdornment position="start">
                  <SearchIcon fontSize="small" />
                </InputAdornment>
              ),
            },
          }}
        />
      }
    >
      <TableContainer>
        <Table size="small">
          <TableHead>
            <TableRow>
              {columns.map((column) => (
                <TableCell key={column.key} sx={{ whiteSpace: 'nowrap' }}>
                  <TableSortLabel
                    active={sort.key === column.key}
                    direction={sort.key === column.key ? sort.direction : 'asc'}
                    onClick={() => toggleSort(column.key)}
                  >
                    {column.unit ? `${column.label} (${column.unit})` : column.label}
                  </TableSortLabel>
                </TableCell>
              ))}
            </TableRow>
          </TableHead>
          <TableBody>
            {visibleRows.map(({ device, position }) => (
              <TableRow
                key={device.id}
                hover
                sx={{ cursor: 'pointer' }}
                onClick={() => {
                  dispatch(devicesActions.selectId(device.id));
                  navigate('/');
                }}
              >
                {columns.map((column) => (
                  <TableCell key={column.key}>{column.value(device, position, groups)}</TableCell>
                ))}
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </TableContainer>
      {!rows.length && (
        <Typography color="text.secondary" align="center" sx={{ py: 4 }}>
          No objects found.
        </Typography>
      )}
      <TablePagination
        component="div"
        count={rows.length}
        page={Math.min(page, Math.max(0, Math.ceil(rows.length / rowsPerPage) - 1))}
        onPageChange={(_, value) => setPage(value)}
        rowsPerPage={rowsPerPage}
        onRowsPerPageChange={(event) => {
          setRowsPerPage(Number(event.target.value));
          setPage(0);
        }}
        rowsPerPageOptions={[10, 20, 50, 100]}
      />
    </FleetPage>
  );
};

export default ObjectsTablePage;
