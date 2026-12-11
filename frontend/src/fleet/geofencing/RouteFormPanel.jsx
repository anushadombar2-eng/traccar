import { Box, Button, IconButton, Tooltip, Typography } from '@mui/material';
import ArrowBackIosNewIcon from '@mui/icons-material/ArrowBackIosNew';
import RouteIcon from '@mui/icons-material/Route';
import AddIcon from '@mui/icons-material/Add';
import CheckCircleIcon from '@mui/icons-material/CheckCircle';
import GestureIcon from '@mui/icons-material/Gesture';
import RestartAltIcon from '@mui/icons-material/RestartAlt';
import { Field, SelectInput, TextInput, useFieldStyles } from '../objects/dialog/fields';
import { ColorSwatch, isFormValid } from './GeofenceFormPanel';
import { defaultRouteColor, validColor } from './geofenceUtil';

// Route editor shown in the map panel, with the fields of the GPSWOX route form: name, color and
// group. The corridor width sets how far from the line an object still counts as on the route.
const RouteFormPanel = ({
  form,
  setField,
  groups,
  lengthLabel,
  saving,
  onBack,
  onSave,
  onRedraw,
  onAddGroup,
}) => {
  const { classes } = useFieldStyles();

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
        <RouteIcon sx={{ color: 'primary.main', fontSize: 20 }} />
        <Box sx={{ minWidth: 0 }}>
          <Typography sx={{ fontWeight: 700, fontSize: '1.05rem', lineHeight: 1.2 }}>
            Routes
          </Typography>
          <Typography sx={{ fontSize: '0.75rem', color: 'text.secondary' }} noWrap>
            {form.id ? 'Edit route' : 'New route'}
          </Typography>
        </Box>
      </Box>
      <Box sx={{ overflowY: 'auto', p: 1.5, flexGrow: 1, minHeight: 0 }}>
        <div className={classes.stack}>
          <TextInput
            label="Name"
            required
            value={form.name}
            onChange={(value) => setField('name', value)}
            placeholder="Insert name..."
            htmlInput={{ maxLength: 128 }}
          />
          <Box
            sx={{
              display: 'flex',
              alignItems: 'flex-start',
              gap: 1,
              p: 1.25,
              borderRadius: 2,
              border: '1px solid',
              borderColor: form.area ? '#c8e6c9' : '#d6e4f5',
              backgroundColor: form.area ? '#f3faf3' : '#f5f9ff',
            }}
          >
            {form.area ? (
              <CheckCircleIcon sx={{ fontSize: 18, color: '#2e7d32', mt: 0.25 }} />
            ) : (
              <GestureIcon sx={{ fontSize: 18, color: 'primary.main', mt: 0.25 }} />
            )}
            <Typography sx={{ fontSize: '0.8125rem', flexGrow: 1, lineHeight: 1.45 }}>
              {form.area
                ? `Line is set${lengthLabel ? ` (${lengthLabel})` : ''}. Drag the points on the map to adjust it.`
                : 'Click on the map to add points along the road. Double-click the last point to finish.'}
            </Typography>
            {form.area && (
              <Tooltip title="Clear the line and draw it again">
                <Button
                  size="small"
                  startIcon={<RestartAltIcon />}
                  onClick={onRedraw}
                  sx={{ textTransform: 'none', flexShrink: 0, py: 0 }}
                >
                  Redraw
                </Button>
              </Tooltip>
            )}
          </Box>
          <TextInput
            label="Color"
            value={form.color}
            onChange={(value) => setField('color', value === '' ? defaultRouteColor : value)}
            placeholder={defaultRouteColor}
            clearable
            error={!validColor(form.color)}
            startAdornment={
              <ColorSwatch
                color={form.color}
                fallback={defaultRouteColor}
                onChange={(value) => setField('color', value)}
              />
            }
          />
          <Field label="Group">
            <Box sx={{ display: 'flex', gap: 1 }}>
              <Box sx={{ flexGrow: 1, minWidth: 0 }}>
                <SelectInput
                  value={form.groupId}
                  onChange={(value) => setField('groupId', value)}
                  options={groups.map((group) => ({ value: group.id, label: group.name }))}
                  placeholder="Select group..."
                  clearable
                />
              </Box>
              <Tooltip title="New group">
                <IconButton
                  onClick={onAddGroup}
                  sx={{
                    borderRadius: 2,
                    width: 52,
                    backgroundColor: 'primary.main',
                    color: '#fff',
                    '&:hover': { backgroundColor: 'primary.dark' },
                  }}
                  aria-label="New group"
                >
                  <AddIcon />
                </IconButton>
              </Tooltip>
            </Box>
          </Field>
          <TextInput
            label="Corridor width (m)"
            type="number"
            value={form.polylineDistance}
            onChange={(value) => setField('polylineDistance', value)}
            placeholder="25"
            clearable
            helper="Objects within this distance of the line are on the route. Leaving the corridor creates a geofence exit event. Default 25 m."
            htmlInput={{ min: 1, step: 1 }}
          />
        </div>
      </Box>
      <Box
        sx={{
          display: 'flex',
          justifyContent: 'flex-end',
          gap: 1,
          p: 1.5,
          borderTop: '1px solid #eef1f5',
        }}
      >
        <Button
          variant="outlined"
          onClick={onBack}
          sx={{ textTransform: 'none', borderRadius: 2, minWidth: 80 }}
        >
          Cancel
        </Button>
        <Button
          variant="contained"
          onClick={onSave}
          disabled={!isFormValid(form) || saving}
          sx={{ textTransform: 'none', borderRadius: 2, minWidth: 80 }}
        >
          Save
        </Button>
      </Box>
    </>
  );
};

export default RouteFormPanel;
