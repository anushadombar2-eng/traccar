import { useMemo, useState } from 'react';
import {
  Box,
  Checkbox,
  Collapse,
  Divider,
  IconButton,
  InputAdornment,
  Link,
  TextField,
  Typography,
} from '@mui/material';
import SearchIcon from '@mui/icons-material/Search';
import ExpandMoreIcon from '@mui/icons-material/ExpandMore';

// Searchable checkbox list with Select all / Deselect all, optionally grouped, as in the GPSWOX
// alert dialog. `selected` is a Set of item ids.
const CheckList = ({
  items,
  selected,
  onChange,
  groups,
  emptyText = 'No data found.',
  columns = 2,
  maxHeight = 300,
}) => {
  const [keyword, setKeyword] = useState('');
  const [collapsed, setCollapsed] = useState(() => new Set());

  const filtered = useMemo(() => {
    const search = keyword.trim().toLowerCase();
    return items.filter((item) => !search || item.label.toLowerCase().includes(search));
  }, [items, keyword]);

  const update = (ids, checked) => {
    const next = new Set(selected);
    ids.forEach((id) => (checked ? next.add(id) : next.delete(id)));
    onChange(next);
  };

  const sections = groups
    ? groups
        .map((group) => ({
          ...group,
          items: filtered.filter((item) => (item.groupId || 0) === group.id),
        }))
        .filter((group) => group.items.length)
    : [{ id: 'all', items: filtered }];

  const renderItems = (list) => (
    <Box
      sx={{
        display: 'grid',
        gridTemplateColumns: { xs: '1fr', sm: `repeat(${columns}, minmax(0, 1fr))` },
        columnGap: 2,
        px: 1,
        py: 0.5,
      }}
    >
      {list.map((item) => (
        <Box
          key={item.id}
          component="label"
          sx={{ display: 'flex', alignItems: 'center', minWidth: 0, cursor: 'pointer' }}
        >
          <Checkbox
            size="small"
            checked={selected.has(item.id)}
            onChange={(event) => update([item.id], event.target.checked)}
          />
          <Box sx={{ minWidth: 0 }}>
            <Typography sx={{ fontSize: '0.875rem', fontWeight: 500 }} noWrap>
              {item.label}
            </Typography>
            {item.secondary && (
              <Typography sx={{ fontSize: '0.75rem', color: 'text.secondary' }} noWrap>
                {item.secondary}
              </Typography>
            )}
          </Box>
        </Box>
      ))}
    </Box>
  );

  return (
    <Box sx={{ border: '1px solid #dde3e8', borderRadius: 2 }}>
      <Box
        sx={{
          display: 'flex',
          alignItems: 'center',
          gap: 2,
          flexWrap: 'wrap',
          p: 1,
          borderBottom: '1px solid #eef1f5',
        }}
      >
        <TextField
          size="small"
          placeholder="Search"
          value={keyword}
          onChange={(event) => setKeyword(event.target.value)}
          sx={{
            flex: '1 1 200px',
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
            onClick={() =>
              update(
                filtered.map((item) => item.id),
                true,
              )
            }
          >
            Select all
          </Link>
          <Divider orientation="vertical" flexItem />
          <Link
            component="button"
            type="button"
            underline="hover"
            sx={{ fontSize: '0.875rem', fontWeight: 600 }}
            onClick={() =>
              update(
                filtered.map((item) => item.id),
                false,
              )
            }
          >
            Deselect all
          </Link>
        </Box>
      </Box>
      <Box sx={{ maxHeight, overflowY: 'auto', p: groups ? 1 : 0 }}>
        {sections.map((section) =>
          groups ? (
            <Box
              key={section.id}
              sx={{ border: '1px solid #eef1f5', borderRadius: 2, mb: 1, overflow: 'hidden' }}
            >
              <Box
                sx={{
                  display: 'flex',
                  alignItems: 'center',
                  px: 0.5,
                  backgroundColor: '#f8fafd',
                }}
              >
                <IconButton
                  size="small"
                  onClick={() => {
                    const next = new Set(collapsed);
                    if (next.has(section.id)) {
                      next.delete(section.id);
                    } else {
                      next.add(section.id);
                    }
                    setCollapsed(next);
                  }}
                  aria-label="Expand"
                >
                  <ExpandMoreIcon
                    fontSize="small"
                    sx={{
                      transform: collapsed.has(section.id) ? 'rotate(-90deg)' : 'none',
                      transition: 'transform 0.2s',
                    }}
                  />
                </IconButton>
                <Checkbox
                  size="small"
                  checked={section.items.every((item) => selected.has(item.id))}
                  indeterminate={
                    section.items.some((item) => selected.has(item.id)) &&
                    !section.items.every((item) => selected.has(item.id))
                  }
                  onChange={(event) =>
                    update(
                      section.items.map((item) => item.id),
                      event.target.checked,
                    )
                  }
                />
                <Typography sx={{ fontSize: '0.875rem', fontWeight: 700 }}>
                  {section.label}
                </Typography>
                <Typography sx={{ fontSize: '0.75rem', color: 'text.secondary', ml: 1 }}>
                  {section.items.length}
                </Typography>
              </Box>
              <Collapse in={!collapsed.has(section.id)}>{renderItems(section.items)}</Collapse>
            </Box>
          ) : (
            <Box key={section.id}>{renderItems(section.items)}</Box>
          ),
        )}
        {!filtered.length && (
          <Typography sx={{ fontSize: '0.875rem', color: 'text.secondary', p: 1.5 }}>
            {emptyText}
          </Typography>
        )}
      </Box>
    </Box>
  );
};

export default CheckList;
