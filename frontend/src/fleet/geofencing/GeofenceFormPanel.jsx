import { useState } from 'react';
import { Box, Button, IconButton, Tooltip, Typography } from '@mui/material';
import ArrowBackIosNewIcon from '@mui/icons-material/ArrowBackIosNew';
import PolylineIcon from '@mui/icons-material/Polyline';
import AddIcon from '@mui/icons-material/Add';
import CheckCircleIcon from '@mui/icons-material/CheckCircle';
import GestureIcon from '@mui/icons-material/Gesture';
import RestartAltIcon from '@mui/icons-material/RestartAlt';
import {
  AutocompleteInput,
  Field,
  SelectInput,
  TextInput,
  useFieldStyles,
} from '../objects/dialog/fields';
import { circleArea, defaultColor, parseCircle, validColor } from './geofenceUtil';

const shapeHints = {
  polygon: 'Click on the map to add points. Click the first point or double-click to finish.',
  route: 'Click on the map to add points along the road. Double-click to finish.',
  circle: 'Click on the map to set the center, then click again to set the radius.',
};

export const isFormValid = (form) => !!form.name.trim() && !!form.area && validColor(form.color);

const ColorSwatch = ({ color, onChange, disabled }) => (
  <Box
    sx={{
      position: 'relative',
      width: 22,
      height: 22,
      mr: 1,
      flexShrink: 0,
      borderRadius: '50%',
      border: '1px solid rgba(0, 0, 0, 0.15)',
      backgroundColor: validColor(color) ? color : defaultColor,
    }}
  >
    <input
      type="color"
      value={validColor(color) ? color.toLowerCase() : defaultColor.toLowerCase()}
      onChange={(event) => onChange(event.target.value.toUpperCase())}
      disabled={disabled}
      aria-label="Pick background color"
      style={{
        position: 'absolute',
        inset: 0,
        width: '100%',
        height: '100%',
        opacity: 0,
        padding: 0,
        border: 0,
        cursor: 'pointer',
      }}
    />
  </Box>
);

// Geofence editor shown in the map panel, with the same fields as the GPSWOX geofence form.
const GeofenceFormPanel = ({
  form,
  setField,
  devices,
  groups,
  linkedDevices,
  speedUnitLabel,
  saving,
  onBack,
  onSave,
  onRedraw,
  onTypeChange,
  onAddGroup,
}) => {
  const { classes } = useFieldStyles();
  const [radiusText, setRadiusText] = useState(null);

  const circle = form.type === 'circle' && form.area ? parseCircle(form.area) : null;

  const typeOptions = [
    { value: 'polygon', label: 'Polygon' },
    { value: 'circle', label: 'Circle' },
    ...(form.type === 'route' ? [{ value: 'route', label: 'Route' }] : []),
  ];

  const linkedNames = linkedDevices.map((device) => device.name).join(', ');
  const deviceOptions = [
    { value: '', label: 'All objects' },
    ...(form.legacyLinks
      ? [{ value: 'keep', label: `Linked objects (${linkedDevices.length})` }]
      : []),
    ...devices.map((device) => ({ value: device.id, label: device.name })),
  ];

  let deviceHelper = 'Geofence events and speed limits apply to all your objects.';
  if (form.deviceId === 'keep') {
    deviceHelper = linkedNames
      ? `Keeps the existing links: ${linkedNames}.`
      : 'Keeps the existing links. No object is linked directly.';
  } else if (form.deviceId !== '') {
    deviceHelper = 'Geofence events and speed limits apply only to this object.';
  }

  const changeRadius = (value) => {
    setRadiusText(value);
    const radius = Number(value);
    if (circle && radius >= 1) {
      setField('area', circleArea({ ...circle, radius }));
    }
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
        <PolylineIcon sx={{ color: 'primary.main', fontSize: 20 }} />
        <Box sx={{ minWidth: 0 }}>
          <Typography sx={{ fontWeight: 700, fontSize: '1.05rem', lineHeight: 1.2 }}>
            Geofencing
          </Typography>
          <Typography sx={{ fontSize: '0.75rem', color: 'text.secondary' }} noWrap>
            {form.id ? 'Edit geofence' : 'New geofence'}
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
          <SelectInput
            label="Type"
            value={form.type}
            onChange={onTypeChange}
            options={typeOptions}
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
              {form.area && form.type === 'circle' && 'Circle is set. Change the radius below.'}
              {form.area &&
                form.type !== 'circle' &&
                'Shape is set. Drag the points on the map to adjust it.'}
              {!form.area && shapeHints[form.type]}
            </Typography>
            {form.area && (
              <Tooltip title="Clear the shape and draw it again">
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
          {circle && (
            <TextInput
              label="Radius (m)"
              type="number"
              value={radiusText ?? String(Math.round(circle.radius))}
              onChange={changeRadius}
              htmlInput={{ min: 1, step: 1, onBlur: () => setRadiusText(null) }}
            />
          )}
          {form.type === 'route' && (
            <TextInput
              label="Corridor width (m)"
              type="number"
              value={form.polylineDistance}
              onChange={(value) => setField('polylineDistance', value)}
              placeholder="Insert distance from the route..."
              helper="Objects within this distance of the line are inside the route."
              htmlInput={{ min: 1, step: 1 }}
            />
          )}
          <AutocompleteInput
            label="Device"
            value={form.deviceId}
            onChange={(value) => setField('deviceId', value)}
            options={deviceOptions}
            placeholder="Select device..."
            helper={deviceHelper}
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
            label={`Speed limit (${speedUnitLabel})`}
            type="number"
            value={form.speedLimit}
            onChange={(value) => setField('speedLimit', value)}
            placeholder="Insert speed limit..."
            clearable
            htmlInput={{ min: 0, step: 1 }}
          />
          <TextInput
            label="Background color"
            value={form.color}
            onChange={(value) => setField('color', value === '' ? defaultColor : value)}
            placeholder={defaultColor}
            clearable
            error={!validColor(form.color)}
            startAdornment={
              <ColorSwatch color={form.color} onChange={(value) => setField('color', value)} />
            }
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

export default GeofenceFormPanel;
