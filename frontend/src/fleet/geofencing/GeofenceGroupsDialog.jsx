import { useState } from 'react';
import {
  Box,
  Button,
  Dialog,
  DialogActions,
  DialogContent,
  DialogTitle,
  IconButton,
  TextField,
  Tooltip,
  Typography,
} from '@mui/material';
import CloseIcon from '@mui/icons-material/Close';
import DeleteIcon from '@mui/icons-material/Delete';
import FolderOutlinedIcon from '@mui/icons-material/FolderOutlined';
import SaveIcon from '@mui/icons-material/Save';
import AddIcon from '@mui/icons-material/Add';
import { useCatch } from '../../reactHelper';
import fetchOrThrow from '../../common/util/fetchOrThrow';

const jsonHeaders = { 'Content-Type': 'application/json' };

// Group types of the item groups: "geofence" for the Geofencing page, "route" for the Routes page.
export const createGeofenceGroup = async (name, type = 'geofence') => {
  const response = await fetchOrThrow('api/itemgroups', {
    method: 'POST',
    headers: jsonHeaders,
    body: JSON.stringify({ name: name.trim(), type, attributes: {} }),
  });
  return response.json();
};

const plural = (count, word) => `${count} ${word}${count === 1 ? '' : 's'}`;

const inputSx = {
  '& .MuiOutlinedInput-root': { borderRadius: 2, fontSize: '0.875rem' },
  '& .MuiOutlinedInput-notchedOutline': { borderColor: '#dde3e8' },
};

// Small dialog opened from the "+" next to the group field of the geofence or route form.
export const NewGroupDialog = ({ open, onClose, onCreated, type = 'geofence' }) => {
  const [name, setName] = useState('');
  const [busy, setBusy] = useState(false);

  const create = useCatch(async () => {
    setBusy(true);
    try {
      const group = await createGeofenceGroup(name, type);
      setName('');
      onCreated(group);
    } finally {
      setBusy(false);
    }
  });

  return (
    <Dialog open={open} onClose={onClose} maxWidth="xs" fullWidth>
      <DialogTitle sx={{ fontWeight: 700, fontSize: '1rem' }}>New group</DialogTitle>
      <DialogContent>
        <TextField
          autoFocus
          fullWidth
          size="small"
          placeholder="Group name"
          value={name}
          onChange={(event) => setName(event.target.value)}
          onKeyDown={(event) => {
            if (event.key === 'Enter' && name.trim() && !busy) create();
          }}
          sx={{ ...inputSx, mt: 0.5 }}
        />
      </DialogContent>
      <DialogActions sx={{ px: 3, pb: 2 }}>
        <Button variant="outlined" onClick={onClose} sx={{ textTransform: 'none' }}>
          Cancel
        </Button>
        <Button
          variant="contained"
          onClick={create}
          disabled={!name.trim() || busy}
          sx={{ textTransform: 'none' }}
        >
          Save
        </Button>
      </DialogActions>
    </Dialog>
  );
};

// Lists the geofence (or route) groups with rename, delete and add.
const GeofenceGroupsDialog = ({
  open,
  groups,
  geofences,
  readonly,
  onClose,
  onChanged,
  onUpdate,
  type = 'geofence',
  title = 'Geofence groups',
  itemLabel = 'geofence',
}) => {
  const [names, setNames] = useState(() => ({}));
  const [newName, setNewName] = useState('');
  const [busy, setBusy] = useState(false);

  const run = async (action) => {
    setBusy(true);
    try {
      await action();
    } finally {
      setBusy(false);
      onChanged();
    }
  };

  const add = useCatch(() =>
    run(async () => {
      await createGeofenceGroup(newName, type);
      setNewName('');
    }),
  );

  const rename = useCatch((group) =>
    run(async () => {
      await fetchOrThrow(`api/itemgroups/${group.id}`, {
        method: 'PUT',
        headers: jsonHeaders,
        body: JSON.stringify({ ...group, name: names[group.id].trim() }),
      });
      setNames((previous) => {
        const next = { ...previous };
        delete next[group.id];
        return next;
      });
    }),
  );

  const remove = useCatch(async (group) => {
    const members = geofences.filter((item) => Number(item.attributes?.groupId) === group.id);
    const question = members.length
      ? `Delete group "${group.name}"? Its ${plural(members.length, itemLabel)} will become ungrouped.`
      : `Delete group "${group.name}"?`;
    if (!window.confirm(question)) return;
    await run(async () => {
      await fetchOrThrow(`api/itemgroups/${group.id}`, { method: 'DELETE' });
      for (const member of members) {
        const attributes = { ...member.attributes };
        delete attributes.groupId;
        await onUpdate({ ...member, attributes });
      }
    });
  });

  return (
    <Dialog open={open} onClose={onClose} maxWidth="sm" fullWidth>
      <DialogTitle sx={{ display: 'flex', alignItems: 'center', gap: 1, fontWeight: 700 }}>
        <FolderOutlinedIcon color="primary" />
        <Box component="span" sx={{ flexGrow: 1, fontSize: '1rem' }}>
          {title}
        </Box>
        <IconButton size="small" onClick={onClose} aria-label="Close">
          <CloseIcon fontSize="small" />
        </IconButton>
      </DialogTitle>
      <DialogContent dividers>
        {groups.map((group) => {
          const count = geofences.filter(
            (item) => Number(item.attributes?.groupId) === group.id,
          ).length;
          const edited = names[group.id];
          const changed = edited !== undefined && edited.trim() && edited.trim() !== group.name;
          return (
            <Box key={group.id} sx={{ display: 'flex', alignItems: 'center', gap: 1, mb: 1 }}>
              <TextField
                size="small"
                fullWidth
                value={edited ?? group.name}
                onChange={(event) =>
                  setNames((previous) => ({ ...previous, [group.id]: event.target.value }))
                }
                onKeyDown={(event) => {
                  if (event.key === 'Enter' && changed && !busy) rename(group);
                }}
                disabled={readonly}
                sx={inputSx}
              />
              <Typography
                sx={{
                  fontSize: '0.75rem',
                  color: 'text.secondary',
                  whiteSpace: 'nowrap',
                  minWidth: 72,
                }}
              >
                {plural(count, itemLabel)}
              </Typography>
              {!readonly && (
                <>
                  <Tooltip title="Save name">
                    <span>
                      <IconButton
                        size="small"
                        color="primary"
                        disabled={!changed || busy}
                        onClick={() => rename(group)}
                      >
                        <SaveIcon fontSize="small" />
                      </IconButton>
                    </span>
                  </Tooltip>
                  <Tooltip title="Delete group">
                    <span>
                      <IconButton
                        size="small"
                        color="error"
                        disabled={busy}
                        onClick={() => remove(group)}
                      >
                        <DeleteIcon fontSize="small" />
                      </IconButton>
                    </span>
                  </Tooltip>
                </>
              )}
            </Box>
          );
        })}
        {!groups.length && (
          <Typography sx={{ color: 'text.secondary', fontSize: '0.875rem', py: 1 }}>
            {`No groups yet. Groups keep long ${itemLabel} lists in folders.`}
          </Typography>
        )}
        {!readonly && (
          <Box sx={{ display: 'flex', alignItems: 'center', gap: 1, mt: 2 }}>
            <TextField
              size="small"
              fullWidth
              placeholder="New group name"
              value={newName}
              onChange={(event) => setNewName(event.target.value)}
              onKeyDown={(event) => {
                if (event.key === 'Enter' && newName.trim() && !busy) add();
              }}
              sx={inputSx}
            />
            <Button
              variant="contained"
              startIcon={<AddIcon />}
              onClick={add}
              disabled={!newName.trim() || busy}
              sx={{ textTransform: 'none', whiteSpace: 'nowrap' }}
            >
              Add group
            </Button>
          </Box>
        )}
      </DialogContent>
    </Dialog>
  );
};

export default GeofenceGroupsDialog;
