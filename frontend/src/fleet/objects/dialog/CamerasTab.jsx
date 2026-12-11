import { Box, Button } from '@mui/material';
import VideocamIcon from '@mui/icons-material/Videocam';
import { SelectInput, TextInput, useFieldStyles } from './fields';

const dashcamModels = [
  {
    value: 'jt1078',
    label: 'JT/T 1078 dash cam or MDVR (JT808 protocol, e.g. Jimi JC400/JC450, Howen, Streamax)',
  },
];

const CamerasTab = ({ item, attributes, setAttribute, onOpenVideo }) => {
  const { classes } = useFieldStyles();

  return (
    <div className={classes.stack}>
      <SelectInput
        label="Dash cam model"
        value={attributes.dashcamModel || ''}
        onChange={(value) => setAttribute('dashcamModel', value || undefined)}
        options={dashcamModels}
        placeholder="Select dash cam model..."
        clearable
        helper="Objects with a dash cam get live video on the Cameras page."
      />
      {attributes.dashcamModel && (
        <TextInput
          label="Camera channels"
          type="number"
          value={attributes.cameraChannels}
          onChange={(value) => setAttribute('cameraChannels', value)}
          placeholder="1"
          clearable
          htmlInput={{ min: 1, max: 16, step: 1 }}
        />
      )}
      {item.id && attributes.dashcamModel && (
        <Box>
          <Button variant="outlined" startIcon={<VideocamIcon />} onClick={onOpenVideo}>
            Open live video
          </Button>
        </Box>
      )}
    </div>
  );
};

export default CamerasTab;
