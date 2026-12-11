import { useState } from 'react';
import { Box, ButtonBase, Checkbox, InputAdornment, TextField, Typography } from '@mui/material';
import SearchIcon from '@mui/icons-material/Search';
import ExpandMoreIcon from '@mui/icons-material/ExpandMore';
import { permissionSections, setAction } from './permissionRows';

const columns = [
  { action: 'v', label: 'View' },
  { action: 'e', label: 'Edit' },
  { action: 'r', label: 'Remove' },
];

const cellSx = { width: 72, display: 'flex', justifyContent: 'center' };

// Permission matrix as in the GPSWOX client form. `granted(row, action)` is false for actions the
// current manager does not have, so they can not be passed on.
const ClientPermissionsTab = ({ matrix, setMatrix, granted, readonlyRole }) => {
  const [keyword, setKeyword] = useState('');
  const [collapsed, setCollapsed] = useState(() => new Set());
  const search = keyword.trim().toLowerCase();

  const toggleSection = (id) =>
    setCollapsed((previous) => {
      const next = new Set(previous);
      if (next.has(id)) {
        next.delete(id);
      } else {
        next.add(id);
      }
      return next;
    });

  return (
    <Box>
      <Box sx={{ display: 'flex', justifyContent: 'flex-end', mb: 1.5 }}>
        <TextField
          size="small"
          placeholder="Search"
          value={keyword}
          onChange={(event) => setKeyword(event.target.value)}
          sx={{
            width: 220,
            '& .MuiOutlinedInput-root': {
              borderRadius: 5,
              backgroundColor: '#f1f4f8',
              fontSize: '0.8125rem',
            },
            '& .MuiOutlinedInput-notchedOutline': { borderColor: '#dde3e8' },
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
      </Box>
      <Box sx={{ border: '1px solid #dde3e8', borderRadius: 2, overflow: 'hidden' }}>
        <Box
          sx={{
            display: 'flex',
            alignItems: 'center',
            px: 1.5,
            py: 1,
            borderBottom: '1px solid #dde3e8',
            backgroundColor: '#f8fafd',
          }}
        >
          <Typography sx={{ flexGrow: 1, fontSize: '0.8125rem', fontWeight: 600 }}>
            Permission
          </Typography>
          {columns.map((column) => (
            <Typography
              key={column.action}
              sx={{ ...cellSx, fontSize: '0.8125rem', fontWeight: 600 }}
            >
              {column.label}
            </Typography>
          ))}
        </Box>
        {permissionSections.map((section) => {
          const rows = section.rows.filter(
            (row) => !search || row.label.toLowerCase().includes(search),
          );
          if (!rows.length) {
            return null;
          }
          const open = !collapsed.has(section.id) || !!search;
          return (
            <Box key={section.id}>
              <ButtonBase
                onClick={() => toggleSection(section.id)}
                sx={{
                  width: '100%',
                  justifyContent: 'flex-start',
                  gap: 0.5,
                  px: 1.5,
                  py: 1,
                  color: 'primary.main',
                  fontSize: '0.8125rem',
                  fontWeight: 600,
                  borderBottom: '1px solid #eef1f5',
                }}
              >
                <ExpandMoreIcon
                  sx={{
                    fontSize: 18,
                    transform: open ? 'none' : 'rotate(-90deg)',
                    transition: '0.15s',
                  }}
                />
                {section.label}
              </ButtonBase>
              {open &&
                rows.map((row) => (
                  <Box
                    key={row.key}
                    sx={{
                      display: 'flex',
                      alignItems: 'center',
                      px: 1.5,
                      minHeight: 42,
                      borderBottom: '1px solid #eef1f5',
                      '&:hover': { backgroundColor: '#f8fafd' },
                    }}
                  >
                    <Typography sx={{ flexGrow: 1, fontSize: '0.8125rem' }}>{row.label}</Typography>
                    {columns.map(({ action }) => {
                      const available = row.actions.includes(action);
                      const locked = (row.locked || '').includes(action);
                      const blocked =
                        !granted(row, action) ||
                        (readonlyRole && action !== 'v' && !row.key.startsWith('device.'));
                      const checked =
                        available && !blocked && (matrix[row.key] || '').includes(action);
                      return (
                        <Box key={action} sx={cellSx}>
                          <Checkbox
                            size="small"
                            checked={checked || (available && locked && !blocked)}
                            disabled={!available || locked || blocked}
                            onChange={(event) =>
                              setMatrix((previous) =>
                                setAction(previous, row, action, event.target.checked),
                              )
                            }
                            slotProps={{ input: { 'aria-label': `${row.label} ${action}` } }}
                          />
                        </Box>
                      );
                    })}
                  </Box>
                ))}
            </Box>
          );
        })}
      </Box>
      {readonlyRole && (
        <Typography sx={{ fontSize: '0.8125rem', color: 'text.secondary', mt: 1.5 }}>
          Demo accounts are read-only, so only the view column applies.
        </Typography>
      )}
    </Box>
  );
};

export default ClientPermissionsTab;
