import { useState } from 'react';
import { Box, Button, Checkbox, Typography } from '@mui/material';
import TuneIcon from '@mui/icons-material/Tune';
import { useCatch } from '../../../reactHelper';
import fetchOrThrow from '../../../common/util/fetchOrThrow';
import { AutocompleteInput, useFieldStyles } from './fields';

// Sensors are Traccar computed attributes linked to the object.
const SensorsTab = ({ item, sensors, selected, setSelected, devices, admin, onOpenSensors }) => {
  const { classes } = useFieldStyles();
  const [source, setSource] = useState('');

  const copyFrom = useCatch(async (deviceId) => {
    setSource(deviceId);
    if (!deviceId) {
      return;
    }
    const response = await fetchOrThrow(`api/attributes/computed?deviceId=${deviceId}`);
    const items = await response.json();
    setSelected((previous) => new Set([...previous, ...items.map((sensor) => sensor.id)]));
  });

  const toggle = (sensorId, checked) => {
    setSelected((previous) => {
      const next = new Set(previous);
      if (checked) {
        next.add(sensorId);
      } else {
        next.delete(sensorId);
      }
      return next;
    });
  };

  const visible = admin ? sensors : sensors.filter((sensor) => selected.has(sensor.id));

  return (
    <div className={classes.stack}>
      {admin && (
        <AutocompleteInput
          label="Sensor group"
          value={source}
          onChange={copyFrom}
          options={Object.values(devices)
            .filter((device) => device.id !== item.id)
            .map((device) => ({ value: device.id, label: `Copy sensors from ${device.name}` }))}
          placeholder="Select sensor group..."
          helper="Choose an object to add all of its sensors to this one."
        />
      )}
      <Box sx={{ border: '1px solid #dde3e8', borderRadius: 2, p: 1 }}>
        {visible.map((sensor) => (
          <Box
            key={sensor.id}
            component="label"
            sx={{ display: 'flex', alignItems: 'center', gap: 1, py: 0.25 }}
          >
            <Checkbox
              size="small"
              checked={selected.has(sensor.id)}
              disabled={!admin}
              onChange={(event) => toggle(sensor.id, event.target.checked)}
            />
            <Box sx={{ minWidth: 0 }}>
              <Typography sx={{ fontSize: '0.875rem', fontWeight: 500 }} noWrap>
                {sensor.description || sensor.attribute}
              </Typography>
              <Typography sx={{ fontSize: '0.75rem', color: 'text.secondary' }} noWrap>
                {sensor.attribute} = {sensor.expression}
              </Typography>
            </Box>
          </Box>
        ))}
        {!visible.length && (
          <Typography sx={{ fontSize: '0.875rem', color: 'text.secondary', p: 1 }}>
            No sensors yet.
          </Typography>
        )}
      </Box>
      {!admin && (
        <span className={classes.note}>Only administrators can add or remove sensors.</span>
      )}
      {admin &&
        (item.id ? (
          <Box>
            <Button variant="outlined" startIcon={<TuneIcon />} onClick={onOpenSensors}>
              Create and edit sensors
            </Button>
          </Box>
        ) : (
          <span className={classes.note}>Save the object first to create new sensors for it.</span>
        ))}
    </div>
  );
};

export default SensorsTab;
