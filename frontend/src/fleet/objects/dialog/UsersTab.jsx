import { useMemo, useState } from 'react';
import {
  Box,
  Checkbox,
  Divider,
  InputAdornment,
  Link,
  Pagination,
  TextField,
  Typography,
} from '@mui/material';
import SearchIcon from '@mui/icons-material/Search';

const pageSize = 10;

const UsersTab = ({ users, selected, setSelected, currentUserId, admin }) => {
  const [keyword, setKeyword] = useState('');
  const [page, setPage] = useState(1);

  const filtered = useMemo(() => {
    const search = keyword.trim().toLowerCase();
    return users.filter(
      (user) =>
        !search ||
        user.email?.toLowerCase().includes(search) ||
        user.name?.toLowerCase().includes(search),
    );
  }, [users, keyword]);

  const pages = Math.max(1, Math.ceil(filtered.length / pageSize));
  const visible = filtered.slice((page - 1) * pageSize, page * pageSize);

  // Managers always keep access to the objects they work with.
  const locked = (userId) => !admin && userId === currentUserId;

  const toggle = (userId, checked) => {
    setSelected((previous) => {
      const next = new Set(previous);
      if (checked) {
        next.add(userId);
      } else {
        next.delete(userId);
      }
      return next;
    });
  };

  const setAll = (checked) => {
    setSelected((previous) => {
      const next = new Set(previous);
      filtered.forEach((user) => {
        if (checked) {
          next.add(user.id);
        } else if (!locked(user.id)) {
          next.delete(user.id);
        }
      });
      return next;
    });
  };

  return (
    <Box sx={{ border: '1px solid #dde3e8', borderRadius: 2, p: 1.5 }}>
      <Box sx={{ display: 'flex', alignItems: 'center', gap: 2, flexWrap: 'wrap', mb: 1 }}>
        <TextField
          size="small"
          placeholder="Search"
          value={keyword}
          onChange={(event) => {
            setKeyword(event.target.value);
            setPage(1);
          }}
          sx={{
            flex: '1 1 220px',
            maxWidth: 280,
            '& .MuiOutlinedInput-root': { borderRadius: 5, backgroundColor: '#f1f4f8' },
            '& .MuiOutlinedInput-notchedOutline': { border: 'none' },
          }}
          slotProps={{
            input: {
              startAdornment: (
                <InputAdornment position="start">
                  <SearchIcon sx={{ fontSize: 18 }} />
                </InputAdornment>
              ),
            },
          }}
        />
        <Box sx={{ display: 'flex', alignItems: 'center', gap: 1.5 }}>
          <Link
            component="button"
            type="button"
            underline="hover"
            sx={{ fontSize: '0.875rem', fontWeight: 600 }}
            onClick={() => setAll(true)}
          >
            Select all
          </Link>
          <Divider orientation="vertical" flexItem />
          <Link
            component="button"
            type="button"
            underline="hover"
            sx={{ fontSize: '0.875rem', fontWeight: 600 }}
            onClick={() => setAll(false)}
          >
            Deselect all
          </Link>
        </Box>
      </Box>
      {visible.map((user) => (
        <Box
          key={user.id}
          component="label"
          sx={{
            display: 'flex',
            alignItems: 'center',
            gap: 1,
            py: 0.25,
            cursor: locked(user.id) ? 'default' : 'pointer',
          }}
        >
          <Checkbox
            size="small"
            checked={selected.has(user.id)}
            disabled={locked(user.id)}
            onChange={(event) => toggle(user.id, event.target.checked)}
          />
          <Typography sx={{ fontSize: '0.875rem', fontWeight: 500 }}>{user.email}</Typography>
          {user.name && user.name !== user.email && (
            <Typography sx={{ fontSize: '0.8125rem', color: 'text.secondary' }}>
              {user.name}
            </Typography>
          )}
          {user.id === currentUserId && (
            <Typography sx={{ fontSize: '0.75rem', color: 'text.secondary' }}>(you)</Typography>
          )}
        </Box>
      ))}
      {!visible.length && (
        <Typography sx={{ fontSize: '0.875rem', color: 'text.secondary', py: 2, px: 1 }}>
          No users found.
        </Typography>
      )}
      {pages > 1 && (
        <Box sx={{ display: 'flex', justifyContent: 'flex-end', mt: 1 }}>
          <Pagination
            size="small"
            count={pages}
            page={page}
            onChange={(_, value) => setPage(value)}
          />
        </Box>
      )}
    </Box>
  );
};

export default UsersTab;
