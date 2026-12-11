import { useMemo, useState } from 'react';
import {
  Box,
  Button,
  Checkbox,
  Collapse,
  IconButton,
  InputAdornment,
  ListItemIcon,
  Menu,
  MenuItem,
  TextField,
  Tooltip,
  Typography,
} from '@mui/material';
import ArrowBackIosNewIcon from '@mui/icons-material/ArrowBackIosNew';
import PolylineIcon from '@mui/icons-material/Polyline';
import MoreVertIcon from '@mui/icons-material/MoreVert';
import SearchIcon from '@mui/icons-material/Search';
import ViewListIcon from '@mui/icons-material/ViewList';
import AddIcon from '@mui/icons-material/Add';
import ExpandMoreIcon from '@mui/icons-material/ExpandMore';
import EditIcon from '@mui/icons-material/Edit';
import DeleteIcon from '@mui/icons-material/Delete';
import FolderOutlinedIcon from '@mui/icons-material/FolderOutlined';
import VisibilityOutlinedIcon from '@mui/icons-material/VisibilityOutlined';
import VisibilityOffOutlinedIcon from '@mui/icons-material/VisibilityOffOutlined';
import UploadFileIcon from '@mui/icons-material/UploadFile';
import DownloadIcon from '@mui/icons-material/Download';
import { defaultColor, geofenceType, typeLabels } from './geofenceUtil';

const defaultTexts = {
  title: 'Geofencing',
  add: 'Add geofence',
  hidden: 'Geofences are hidden on the map.',
};

const defaultSecondary = (item) => typeLabels[geofenceType(item.area)];

// Map panel list of geofences or routes, grouped like the GPSWOX lists. `readonly` hides the edit
// actions, `canRemove` the delete action.
const GeofenceListPanel = ({
  geofences,
  groups,
  readonly,
  canRemove = !readonly,
  texts = defaultTexts,
  icon = <PolylineIcon sx={{ color: 'primary.main', fontSize: 20 }} />,
  secondary = defaultSecondary,
  itemColor = defaultColor,
  layerHidden,
  selectedId,
  onShowAll,
  onBack,
  onAdd,
  onEdit,
  onDelete,
  onVisibility,
  onFocus,
  onGroups,
  onTable,
  onImport,
  onExport,
}) => {
  const [keyword, setKeyword] = useState('');
  const [menuAnchor, setMenuAnchor] = useState(null);
  const [collapsed, setCollapsed] = useState(() => new Set());

  const filtered = useMemo(() => {
    const search = keyword.trim().toLowerCase();
    return geofences
      .filter((item) => !search || item.name.toLowerCase().includes(search))
      .sort((a, b) => a.name.localeCompare(b.name));
  }, [geofences, keyword]);

  const sections = [
    ...groups.map((group) => ({ id: group.id, name: group.name })),
    { id: 0, name: 'Ungrouped' },
  ]
    .map((section) => ({
      ...section,
      items: filtered.filter((item) =>
        section.id
          ? Number(item.attributes?.groupId) === section.id
          : !groups.some((group) => group.id === Number(item.attributes?.groupId)),
      ),
    }))
    .filter((section) => section.items.length);

  const allHidden = geofences.length > 0 && geofences.every((item) => item.attributes?.hide);
  const bannerVisible = layerHidden || allHidden;

  const toggleCollapsed = (id) => {
    const next = new Set(collapsed);
    if (next.has(id)) next.delete(id);
    else next.add(id);
    setCollapsed(next);
  };

  const menuAction = (action) => {
    setMenuAnchor(null);
    action();
  };

  return (
    <>
      <Box
        sx={{
          display: 'flex',
          alignItems: 'center',
          gap: 1,
          p: 1.5,
          borderBottom: '1px solid #eef1f5',
        }}
      >
        <IconButton
          size="small"
          onClick={onBack}
          sx={{ border: '1px solid #dde3e8', borderRadius: 2 }}
          aria-label="Back"
        >
          <ArrowBackIosNewIcon sx={{ fontSize: 16 }} />
        </IconButton>
        {icon}
        <Typography sx={{ fontWeight: 700, fontSize: '1.05rem', flexGrow: 1 }}>
          {texts.title}
        </Typography>
        <IconButton
          size="small"
          onClick={(event) => setMenuAnchor(event.currentTarget)}
          sx={{ border: '1px solid #dde3e8', borderRadius: 2 }}
          aria-label="More"
        >
          <MoreVertIcon fontSize="small" />
        </IconButton>
        <Menu anchorEl={menuAnchor} open={!!menuAnchor} onClose={() => setMenuAnchor(null)}>
          <MenuItem onClick={() => menuAction(onGroups)}>
            <ListItemIcon>
              <FolderOutlinedIcon fontSize="small" />
            </ListItemIcon>
            Groups
          </MenuItem>
          <MenuItem onClick={() => menuAction(onTable)}>
            <ListItemIcon>
              <ViewListIcon fontSize="small" />
            </ListItemIcon>
            Table view
          </MenuItem>
          {!readonly && (
            <MenuItem onClick={() => menuAction(onImport)}>
              <ListItemIcon>
                <UploadFileIcon fontSize="small" />
              </ListItemIcon>
              Import (KML, GeoJSON, GPX)
            </MenuItem>
          )}
          <MenuItem onClick={() => menuAction(onExport)} disabled={!geofences.length}>
            <ListItemIcon>
              <DownloadIcon fontSize="small" />
            </ListItemIcon>
            Export KML
          </MenuItem>
        </Menu>
      </Box>
      <Box sx={{ display: 'flex', alignItems: 'center', gap: 1, p: 1.5, pb: 1 }}>
        <TextField
          size="small"
          placeholder="Search"
          value={keyword}
          onChange={(event) => setKeyword(event.target.value)}
          sx={{
            flexGrow: 1,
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
        <Tooltip title="Table view">
          <IconButton
            onClick={onTable}
            sx={{
              border: '1px solid',
              borderColor: 'primary.main',
              borderRadius: 2,
              color: 'primary.main',
            }}
          >
            <ViewListIcon fontSize="small" />
          </IconButton>
        </Tooltip>
        {!readonly && (
          <Tooltip title={texts.add}>
            <IconButton
              onClick={onAdd}
              aria-label={texts.add}
              sx={{
                borderRadius: 2,
                backgroundColor: 'primary.main',
                color: '#fff',
                '&:hover': { backgroundColor: 'primary.dark' },
              }}
            >
              <AddIcon fontSize="small" />
            </IconButton>
          </Tooltip>
        )}
      </Box>
      <Box sx={{ px: 1.5, pb: 1 }}>
        <Tooltip title="Groups">
          <IconButton size="small" onClick={onGroups} sx={{ color: 'primary.main' }}>
            <FolderOutlinedIcon fontSize="small" />
          </IconButton>
        </Tooltip>
      </Box>
      {bannerVisible && (
        <Box
          sx={{
            mx: 1.5,
            mb: 1,
            px: 1.5,
            py: 1,
            borderRadius: 2,
            border: '1px solid #fde7c2',
            backgroundColor: '#fffaf0',
            display: 'flex',
            alignItems: 'center',
            gap: 1,
          }}
        >
          <VisibilityOffOutlinedIcon sx={{ fontSize: 18, color: '#d97706' }} />
          <Typography sx={{ fontSize: '0.8125rem', fontWeight: 600, flexGrow: 1 }}>
            {texts.hidden}
          </Typography>
          <Button
            size="small"
            variant="outlined"
            startIcon={<VisibilityOutlinedIcon />}
            onClick={onShowAll}
            sx={{ textTransform: 'none', borderRadius: 2 }}
            disabled={readonly && !layerHidden}
          >
            Show
          </Button>
        </Box>
      )}
      <Box sx={{ overflowY: 'auto', px: 1.5, pb: 1.5, flexGrow: 1, minHeight: 0 }}>
        {sections.map((section) => {
          const visible = section.items.filter((item) => !item.attributes?.hide);
          return (
            <Box key={section.id} sx={{ border: '1px solid #eef1f5', borderRadius: 2, mb: 1 }}>
              <Box
                sx={{ display: 'flex', alignItems: 'center', px: 0.5, backgroundColor: '#f8fafd' }}
              >
                <IconButton
                  size="small"
                  onClick={() => toggleCollapsed(section.id)}
                  aria-label="Expand"
                >
                  <ExpandMoreIcon
                    fontSize="small"
                    sx={{ transform: collapsed.has(section.id) ? 'rotate(-90deg)' : 'none' }}
                  />
                </IconButton>
                <Checkbox
                  size="small"
                  checked={visible.length === section.items.length}
                  indeterminate={visible.length > 0 && visible.length < section.items.length}
                  onChange={(event) => onVisibility(section.items, event.target.checked)}
                  disabled={readonly}
                />
                <Typography sx={{ fontSize: '0.875rem', fontWeight: 700, flexGrow: 1 }}>
                  {section.name}
                </Typography>
                <Typography sx={{ fontSize: '0.75rem', color: 'text.secondary', mr: 1 }}>
                  {section.items.length}
                </Typography>
              </Box>
              <Collapse in={!collapsed.has(section.id)}>
                {section.items.map((item) => (
                  <Box
                    key={item.id}
                    sx={{
                      display: 'flex',
                      alignItems: 'center',
                      pl: 4.5,
                      pr: 0.5,
                      backgroundColor: item.id === selectedId ? '#eef6ff' : 'transparent',
                      '&:hover': {
                        backgroundColor: item.id === selectedId ? '#eef6ff' : '#f8fafd',
                      },
                      '&:hover .actions': { opacity: 1 },
                    }}
                  >
                    <Checkbox
                      size="small"
                      checked={!item.attributes?.hide}
                      onChange={(event) => onVisibility([item], event.target.checked)}
                      disabled={readonly}
                    />
                    <Box
                      sx={{
                        width: 12,
                        height: 12,
                        borderRadius: 0.5,
                        mr: 1,
                        flexShrink: 0,
                        backgroundColor: item.attributes?.color || itemColor,
                      }}
                    />
                    <Box
                      sx={{ minWidth: 0, flexGrow: 1, cursor: 'pointer', py: 0.75 }}
                      onClick={() => onFocus(item)}
                    >
                      <Typography sx={{ fontSize: '0.875rem', fontWeight: 500 }} noWrap>
                        {item.name}
                      </Typography>
                      <Typography sx={{ fontSize: '0.75rem', color: 'text.secondary' }}>
                        {secondary(item)}
                      </Typography>
                    </Box>
                    {(!readonly || canRemove) && (
                      <Box
                        className="actions"
                        sx={{ display: 'flex', opacity: { xs: 1, md: 0.35 } }}
                      >
                        {!readonly && (
                          <IconButton size="small" onClick={() => onEdit(item)} aria-label="Edit">
                            <EditIcon sx={{ fontSize: 18 }} />
                          </IconButton>
                        )}
                        {canRemove && (
                          <IconButton
                            size="small"
                            onClick={() => onDelete(item)}
                            aria-label="Delete"
                          >
                            <DeleteIcon sx={{ fontSize: 18 }} />
                          </IconButton>
                        )}
                      </Box>
                    )}
                  </Box>
                ))}
              </Collapse>
            </Box>
          );
        })}
        {!filtered.length && (
          <Box sx={{ textAlign: 'center', py: 4, color: 'text.secondary' }}>
            <SearchIcon sx={{ fontSize: 40, opacity: 0.4 }} />
            <Typography sx={{ fontSize: '0.875rem' }}>No data found.</Typography>
          </Box>
        )}
      </Box>
    </>
  );
};

export default GeofenceListPanel;
