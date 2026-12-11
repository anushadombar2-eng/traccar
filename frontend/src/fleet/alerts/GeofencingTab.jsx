import { useSelector } from 'react-redux';
import { Box } from '@mui/material';
import { CheckField, Field, useFieldStyles } from '../objects/dialog/fields';
import CheckList from './CheckList';

// Routes are line geofences: inside a route means within its corridor.
const sections = [
  { id: 0, label: 'Geofences' },
  { id: 1, label: 'Routes' },
];

// Limits the alert to objects inside (zone in) or outside (zone out) the selected geofences.
const GeofencingTab = ({ zone, setZone }) => {
  const { classes } = useFieldStyles();
  const geofences = useSelector((state) => state.geofences.items);

  const items = Object.values(geofences)
    .map((item) => ({
      id: String(item.id),
      label: item.name,
      groupId: item.area?.startsWith('LINESTRING') ? 1 : 0,
    }))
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
          groups={sections}
          selected={zone.zoneIds}
          onChange={(zoneIds) => setZone({ ...zone, zoneIds })}
          emptyText="No geofences or routes yet. Draw them on the Geofencing or Routes page."
        />
      </Field>
    </div>
  );
};

export default GeofencingTab;
