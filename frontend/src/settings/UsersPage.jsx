import { useCallback, useReducer, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import {
  Button,
  Table,
  TableRow,
  TableCell,
  TableHead,
  TableBody,
  Switch,
  TableFooter,
  FormControlLabel,
  TableContainer,
} from '@mui/material';
import LoginIcon from '@mui/icons-material/Login';
import LinkIcon from '@mui/icons-material/Link';
import AddIcon from '@mui/icons-material/Add';
import { useCatch, useAsyncTask, useScrollToLoad, pageSize } from '../reactHelper';
import { formatBoolean, formatTime } from '../common/util/formatter';
import { useTranslation } from '../common/components/LocalizationProvider';
import FleetPage from '../fleet/FleetPage';
import CollectionActions from './components/CollectionActions';
import TableShimmer from '../common/components/TableShimmer';
import { useManager } from '../common/util/permissions';
import SearchHeader from './components/SearchHeader';
import useSettingsStyles from './common/useSettingsStyles';
import fetchOrThrow from '../common/util/fetchOrThrow';
import UserDevicesValue from './components/UserDevicesValue';
import ClientDialog from '../fleet/clients/ClientDialog';

const UsersPage = () => {
  const { classes } = useSettingsStyles();
  const navigate = useNavigate();
  const t = useTranslation();

  const manager = useManager();

  const [reloadKey, reload] = useReducer((k) => k + 1, 0);
  const [items, setItems] = useState([]);
  const [searchKeyword, setSearchKeyword] = useState('');
  const [hasMore, setHasMore] = useState(true);
  const [temporary, setTemporary] = useState(false);
  // null: closed, 0: new client, id: edit client
  const [dialogUserId, setDialogUserId] = useState(null);

  const handleLogin = useCatch(async (userId) => {
    await fetchOrThrow(`api/session/${userId}`);
    window.location.replace(document.baseURI);
  });

  const actionLogin = {
    key: 'login',
    title: t('loginLogin'),
    icon: <LoginIcon fontSize="small" />,
    handler: handleLogin,
  };

  const actionConnections = {
    key: 'connections',
    title: t('sharedConnections'),
    icon: <LinkIcon fontSize="small" />,
    handler: (userId) => navigate(`/settings/user/${userId}/connections`),
  };

  const loadItems = useCallback(
    async (offset, signal) => {
      const query = new URLSearchParams({ excludeAttributes: true, limit: pageSize, offset });
      if (searchKeyword) {
        query.append('keyword', searchKeyword);
      }
      const response = await fetchOrThrow(`api/users?${query.toString()}`, { signal });
      const data = await response.json();
      setItems((previous) => (offset ? [...previous, ...data] : data));
      setHasMore(data.length >= pageSize);
    },
    [searchKeyword],
  );

  const sentinelRef = useScrollToLoad(() => loadItems(items.length));

  useAsyncTask(
    async ({ signal }) => {
      void reloadKey;
      setItems([]);
      await loadItems(0, signal);
    },
    [reloadKey, loadItems],
  );

  return (
    <FleetPage
      title="Clients"
      subtitle="Manage client accounts, access, and devices"
      actions={
        manager && (
          <Button variant="contained" startIcon={<AddIcon />} onClick={() => setDialogUserId(0)}>
            Add Client
          </Button>
        )
      }
    >
      <SearchHeader keyword={searchKeyword} setKeyword={setSearchKeyword} />
      <TableContainer>
        <Table className={classes.table}>
          <TableHead>
            <TableRow>
              <TableCell>{t('sharedName')}</TableCell>
              <TableCell>{t('userEmail')}</TableCell>
              <TableCell>{t('userAdmin')}</TableCell>
              <TableCell>{t('sharedDisabled')}</TableCell>
              <TableCell>{t('userExpirationTime')}</TableCell>
              <TableCell>Device limit</TableCell>
              <TableCell>{t('deviceTitle')}</TableCell>
              <TableCell className={classes.columnAction} />
            </TableRow>
          </TableHead>
          <TableBody>
            {items
              .filter((u) => temporary || !u.temporary)
              .map((item) => (
                <TableRow key={item.id}>
                  <TableCell>{item.name}</TableCell>
                  <TableCell>{item.email}</TableCell>
                  <TableCell>{formatBoolean(item.administrator, t)}</TableCell>
                  <TableCell>{formatBoolean(item.disabled, t)}</TableCell>
                  <TableCell>{formatTime(item.expirationTime, 'date')}</TableCell>
                  <TableCell>
                    {item.deviceLimit === -1 || item.deviceLimit == null
                      ? 'Unlimited'
                      : item.deviceLimit}
                  </TableCell>
                  <TableCell>
                    <UserDevicesValue userId={item.id} />
                  </TableCell>
                  <TableCell className={classes.columnAction} padding="none">
                    <CollectionActions
                      itemId={item.id}
                      onEdit={(userId) => setDialogUserId(userId)}
                      endpoint="users"
                      onReload={reload}
                      customActions={
                        manager ? [actionLogin, actionConnections] : [actionConnections]
                      }
                    />
                  </TableCell>
                </TableRow>
              ))}
            {hasMore && (
              <TableShimmer ref={items.length > 0 ? sentinelRef : null} columns={8} endAction />
            )}
          </TableBody>
          <TableFooter>
            <TableRow>
              <TableCell colSpan={8} align="right">
                <FormControlLabel
                  control={
                    <Switch
                      value={temporary}
                      onChange={(e) => setTemporary(e.target.checked)}
                      size="small"
                    />
                  }
                  label={t('userTemporary')}
                  labelPlacement="start"
                />
              </TableCell>
            </TableRow>
          </TableFooter>
        </Table>
      </TableContainer>
      {dialogUserId !== null && (
        <ClientDialog
          key={dialogUserId}
          userId={dialogUserId || null}
          onClose={() => setDialogUserId(null)}
          onSaved={reload}
        />
      )}
    </FleetPage>
  );
};

export default UsersPage;
