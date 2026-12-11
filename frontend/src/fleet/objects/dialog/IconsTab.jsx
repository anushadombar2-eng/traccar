import { useState } from 'react';
import { Box, ButtonBase, Tooltip } from '@mui/material';
import FileInput from '../../../common/components/FileInput';
import deviceCategories from '../../../common/util/deviceCategories';
import { mapIconKey, mapIcons } from '../../../map/core/preloadImages';
import { iconColors, iconTypes, motionStates } from '../../../common/util/objectIcons';
import { useCatch } from '../../../reactHelper';
import fetchOrThrow from '../../../common/util/fetchOrThrow';
import { Field, SelectInput, useFieldStyles } from './fields';

const categoryLabel = (category) => category.charAt(0).toUpperCase() + category.slice(1);

const ColorOption = ({ name }) => (
  <Box sx={{ display: 'flex', alignItems: 'center', gap: 1 }}>
    <Box
      sx={{
        width: 12,
        height: 12,
        borderRadius: '50%',
        backgroundColor: iconColors[name].value,
        border: '1px solid rgba(0,0,0,0.12)',
      }}
    />
    {iconColors[name].label}
  </Box>
);

// Tinted copy of the map glyph, same artwork as the markers.
const IconPreview = ({ category, color, size = 30 }) => (
  <Box
    sx={{
      width: size,
      height: size,
      backgroundColor: color,
      mask: `url("${mapIcons[mapIconKey(category)]}") center / contain no-repeat`,
      WebkitMask: `url("${mapIcons[mapIconKey(category)]}") center / contain no-repeat`,
    }}
  />
);

const IconsTab = ({ item, setItem, setAttribute }) => {
  const { classes } = useFieldStyles();
  const [uploading, setUploading] = useState(false);

  const attributes = item.attributes || {};
  const iconType = attributes.iconType || 'icon';
  const movingColor = iconColors[attributes.iconColorMoving || 'green']?.value;

  const handleUpload = useCatch(async (file) => {
    if (file) {
      setUploading(true);
      try {
        const response = await fetchOrThrow(`api/devices/${item.id}/icon`, {
          method: 'POST',
          body: file,
        });
        const filename = await response.text();
        setAttribute('deviceIcon', filename);
      } finally {
        setUploading(false);
      }
    } else {
      setAttribute('deviceIcon', undefined);
    }
  });

  return (
    <div className={classes.stack}>
      <SelectInput
        label="Icon type"
        value={iconType}
        onChange={(value) => setAttribute('iconType', value || 'icon')}
        options={iconTypes.map((option) => ({ value: option.id, label: option.label }))}
        helper={
          iconType === 'arrow'
            ? 'A colored arrow that points in the driving direction.'
            : 'The object icon, colored by status.'
        }
      />
      <div className={classes.grid}>
        {motionStates.map((state) => (
          <SelectInput
            key={state.id}
            label={state.label}
            value={attributes[state.attribute] || state.defaultColor}
            onChange={(value) => {
              setAttribute(state.attribute, value || state.defaultColor);
              if (!attributes.iconType) {
                setAttribute('iconType', 'icon'); // status colors apply to custom icon types
              }
            }}
            options={Object.keys(iconColors).map((name) => ({ value: name, label: name }))}
            renderOption={(option) => <ColorOption name={option.value} />}
          />
        ))}
      </div>
      {iconType !== 'arrow' && (
        <Field label="Device icon">
          <Box
            sx={{
              border: '1px solid #dde3e8',
              borderRadius: 2,
              p: 1,
              display: 'grid',
              gridTemplateColumns: 'repeat(auto-fill, minmax(64px, 1fr))',
              gap: 0.5,
            }}
          >
            {deviceCategories.map((category) => {
              const selected = (item.category || 'default') === category;
              return (
                <Tooltip key={category} title={categoryLabel(category)} enterDelay={300}>
                  <ButtonBase
                    onClick={() => setItem((previous) => ({ ...previous, category }))}
                    sx={{
                      height: 56,
                      borderRadius: 2,
                      border: '1px solid',
                      borderColor: selected ? 'primary.main' : 'transparent',
                      backgroundColor: selected ? '#eef4ff' : 'transparent',
                      '&:hover': { backgroundColor: '#f1f4f8' },
                    }}
                    aria-label={categoryLabel(category)}
                  >
                    <IconPreview category={category} color={movingColor} />
                  </ButtonBase>
                </Tooltip>
              );
            })}
          </Box>
        </Field>
      )}
      {item.id ? (
        <Field
          label="Custom icon image"
          helper="Optional PNG, JPG or WEBP image. It replaces the icon on the map."
        >
          <FileInput
            placeholder="Choose image..."
            value={attributes.deviceIcon}
            disabled={uploading}
            onChange={handleUpload}
            slotProps={{ htmlInput: { accept: 'image/png,image/jpeg,image/gif,image/webp' } }}
          />
        </Field>
      ) : (
        <span className={classes.note}>
          You can upload a custom icon image after the object is saved.
        </span>
      )}
    </div>
  );
};

export default IconsTab;
