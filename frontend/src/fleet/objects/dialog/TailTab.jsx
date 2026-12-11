import { Box } from '@mui/material';
import { TextInput, useFieldStyles } from './fields';

const defaultTailColor = '#33CC33';

const validColor = (value) => /^#([0-9a-f]{3}){1,2}$/i.test(value || '');

const TailTab = ({ attributes, setAttribute }) => {
  const { classes } = useFieldStyles();
  const color = attributes['web.reportColor'] ?? '';

  return (
    <div className={classes.stack}>
      <TextInput
        label="Tail color"
        value={color}
        onChange={(value) => setAttribute('web.reportColor', value)}
        placeholder={defaultTailColor}
        clearable
        error={color !== '' && !validColor(color)}
        startAdornment={
          <Box
            sx={{
              position: 'relative',
              width: 22,
              height: 22,
              mr: 1,
              flexShrink: 0,
              borderRadius: '50%',
              border: '1px solid rgba(0, 0, 0, 0.15)',
              backgroundColor: validColor(color) ? color : defaultTailColor,
            }}
          >
            <input
              type="color"
              value={validColor(color) && color.length === 7 ? color : defaultTailColor}
              onChange={(event) =>
                setAttribute('web.reportColor', event.target.value.toUpperCase())
              }
              aria-label="Pick tail color"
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
        }
        helper="Also used for this object's routes in reports."
      />
      <TextInput
        label="Tail length (0-10 last points):"
        type="number"
        value={attributes.tailLength}
        onChange={(value) => {
          const number = parseInt(value, 10);
          setAttribute(
            'tailLength',
            Number.isNaN(number) ? '' : String(Math.min(10, Math.max(0, number))),
          );
        }}
        placeholder="10"
        clearable
        htmlInput={{ min: 0, max: 10, step: 1 }}
        helper="Tails show on the map when Live tails is on in the map toolbar. 0 hides the tail."
      />
    </div>
  );
};

export default TailTab;
