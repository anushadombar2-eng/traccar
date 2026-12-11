import { useSelector } from 'react-redux';
import { Box } from '@mui/material';
import { CheckField, Field, useFieldStyles } from '../objects/dialog/fields';
import CheckList from './CheckList';

// Limits the alert to objects inside (zone in) or outside (zone out) the selected geofences.
const GeofencingTab = ({ zone, setZone }) => {
  const { classes } = useFieldStyles();
  const geofences = useSelector((state) => state.geofences.items);

  const items = Object.values(geofences)
    .map((item) => ({ id: String(item.id), label: item.name }))
    .sort((a, b) => a.label.localeCompare(b.label));

  return (
    <div className={classes.stack}>
      <Box sx={{ display: 'flex', gap: 3, flexWrap: 'wrap' }}>
        <CheckField
          label="Zone in"
          checked={zone.zoneIn}
          onChange={(checked) => setZone({ ...zone, zoneIn: checked, zoneOut: false })}
        />
        <CheckField
          label="Zone out"
          checked={zone.zoneOut}
          onChange={(checked) => setZone({ ...zone, zoneOut: checked, zoneIn: false })}
        />
      </Box>
      <Field
        label="Zones"
        helper={
          zone.zoneIn
            ? 'Alerts only while the object is inside one of the checked zones.'
            : zone.zoneOut
              ? 'Alerts only while the object is outside all checked zones.'
              : 'Choose Zone in or Zone out to limit the alert to these zones.'
        }
      >
        <CheckList
          items={items}
          selected={zone.zoneIds}
          onChange={(zoneIds) => setZone({ ...zone, zoneIds })}
          emptyText="No geofences yet. Draw them on the Geofencing page."
        />
      </Field>
    </div>
  );
};

export default GeofencingTab;
